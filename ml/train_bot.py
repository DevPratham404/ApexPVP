#!/usr/bin/env python3
"""
Behavior-cloning trainer for the AxolotlPvP combat bot.

Reads the fixed 86-column per-tick CSV written by
`com.axolotlpvp.training.RecorderSchema` and trains a small multi-task MLP that
predicts the human player's next-tick actions (aim delta, movement keys,
binary action flags and discrete action classes).

Outputs (all under `ml/models/`):
  <kit>_<tier>.pt          best validation checkpoint
  <kit>_<tier>.onnx        best checkpoint exported with a dynamic batch axis
  <kit>_<tier>.meta.json   exact preprocessing / output contract for the Java bot

Example:
  python ml/train_bot.py --kit mace --tier tier3 --data-dir ~/Desktop/merged_data
"""

from __future__ import annotations

import argparse
import json
import math
import time
import warnings
from pathlib import Path

import numpy as np
import pandas as pd
import torch
import torch.nn as nn
import torch.nn.functional as F
from torch.utils.data import DataLoader, TensorDataset

# ---------------------------------------------------------------------------
# Schema contract — MUST stay in sync with
# axolotl-core/src/main/java/com/axolotlpvp/training/RecorderSchema.java
# ---------------------------------------------------------------------------

# Identity / match metadata (kept only for match-level grouping; never model input)
METADATA_COLUMNS = [
    "match_id", "tick", "kit_id", "rank", "elo", "player_role", "opponent_role",
]

# Observation columns (58). Categorical / flag columns are kept raw; only the
# continuous columns below are z-score normalised.
OBSERVATION_COLUMNS = [
    "dx", "dy", "dz",
    "dvx", "dvy", "dvz",
    "targetYawDelta", "targetPitchDelta",
    "selfFallDist", "enemyFallDist",
    "selfVx", "selfVy", "selfVz",
    "selfYaw", "selfPitch",
    "selfHp", "enemyHp",
    "selfGround", "enemyGround",
    "selfRiptiding", "enemyRiptiding",
    "selfGliding", "enemyGliding",
    "attackCooldown",
    "selfUsingItem", "enemyUsingItem",
    "selfNoDamageTicks", "enemyNoDamageTicks",
    "selfFood", "selfSaturation",
    "selfArmorPoints", "selfToughness",
    "selfBlocking", "enemyBlocking",
    "selfActiveItemUsedTime", "selfActiveItemRemainingTime",
    "selfPearlCooldown", "selfGappleCooldown", "selfMainItemCooldown",
    "selfEffectMask", "enemyEffectMask",
    "selfSprinting", "enemySprinting",
    "selfOnFire", "enemyOnFire",
    "selfMainItem", "enemyMainItem",
    "selfOffhandItem", "enemyOffhandItem",
    "nearHazardType", "nearHazardDx", "nearHazardDy", "nearHazardDz",
    "lookingAtAnchorOrObsidian", "selfInCobwebOrLiquid",
    "enemyVisible", "selfFeetBlock", "enemyFeetBlock",
]

# Continuous observation columns -> (x - mean) / std
OBS_CONTINUOUS = [
    "dx", "dy", "dz",
    "dvx", "dvy", "dvz",
    "targetYawDelta", "targetPitchDelta",
    "selfFallDist", "enemyFallDist",
    "selfVx", "selfVy", "selfVz",
    "selfYaw", "selfPitch",
    "selfHp", "enemyHp",
    "attackCooldown",
    "selfNoDamageTicks", "enemyNoDamageTicks",
    "selfFood", "selfSaturation",
    "selfArmorPoints", "selfToughness",
    "selfActiveItemUsedTime", "selfActiveItemRemainingTime",
    "selfPearlCooldown", "selfGappleCooldown", "selfMainItemCooldown",
    "nearHazardDx", "nearHazardDy", "nearHazardDz",
]

# Binary observation flags (kept raw as 0 / 1)
OBS_BINARY = [
    "selfGround", "enemyGround",
    "selfRiptiding", "enemyRiptiding",
    "selfGliding", "enemyGliding",
    "selfUsingItem", "enemyUsingItem",
    "selfBlocking", "enemyBlocking",
    "selfSprinting", "enemySprinting",
    "selfOnFire", "enemyOnFire",
    "lookingAtAnchorOrObsidian", "selfInCobwebOrLiquid",
    "enemyVisible",
]

# Categorical / bitmask observation columns (kept raw as integers)
OBS_CATEGORICAL = [
    "selfEffectMask", "enemyEffectMask",
    "selfMainItem", "enemyMainItem",
    "selfOffhandItem", "enemyOffhandItem",
    "nearHazardType",
    "selfFeetBlock", "enemyFeetBlock",
]

# Action / label columns (20). There is no `result` column in the per-tick
# schema; the match result lives in the matches.csv sidecar.
ACTION_COLUMNS = [
    "outDeltaYaw", "outDeltaPitch",
    "forward", "strafe",
    "jump", "sprint", "sneak",
    "attack", "useItemOrPlace", "hotbarSlot",
    "hit", "crit", "damageDealt", "damageTaken",
    "useTargetDx", "useTargetDy", "useTargetDz",
    "useTargetFace", "useTargetBlockType", "useActionType",
]

SEGMENT_COLUMN = "segment"

# Full on-disk header (86 columns) — used to reject drifted CSV headers.
ALL_COLUMNS = METADATA_COLUMNS + OBSERVATION_COLUMNS + ACTION_COLUMNS + [SEGMENT_COLUMN]

# Action heads, ordered exactly as they appear in the concatenated model output.
# The five named aim/target deltas plus the two continuous damage outcomes
# (damageDealt/damageTaken) are all predicted with SmoothL1Loss.
CONTINUOUS_ACTIONS = [
    "outDeltaYaw", "outDeltaPitch",
    "useTargetDx", "useTargetDy", "useTargetDz",
    "damageDealt", "damageTaken",
]

BINARY_ACTIONS = [
    "jump", "sprint", "sneak", "attack", "useItemOrPlace", "hit", "crit",
]

# Discrete heads: schema column -> ordered list of valid label values.
# Class index = value - values[0] (every list is contiguous).
DISCRETE_SPECS: dict[str, list[int]] = {
    "forward": [-1, 0, 1],
    "strafe": [-1, 0, 1],
    "hotbarSlot": list(range(0, 9)),
    "useTargetFace": list(range(0, 9)),
    "useTargetBlockType": list(range(0, 8)),
    "useActionType": list(range(0, 6)),
}
DISCRETE_ACTIONS = list(DISCRETE_SPECS.keys())

# Sanity-check the schema tables at import time so drift fails loudly.
assert len(ALL_COLUMNS) == 86, len(ALL_COLUMNS)
assert len(set(ALL_COLUMNS)) == len(ALL_COLUMNS)
assert len(OBSERVATION_COLUMNS) == 58
assert len(ACTION_COLUMNS) == 20
assert set(OBS_CONTINUOUS).isdisjoint(OBS_BINARY)
assert set(OBS_CONTINUOUS).isdisjoint(OBS_CATEGORICAL)
assert set(OBS_BINARY).isdisjoint(OBS_CATEGORICAL)
assert set(OBS_CONTINUOUS) | set(OBS_BINARY) | set(OBS_CATEGORICAL) == set(OBSERVATION_COLUMNS)
assert set(CONTINUOUS_ACTIONS) | set(BINARY_ACTIONS) | set(DISCRETE_ACTIONS) == set(ACTION_COLUMNS)
assert len(CONTINUOUS_ACTIONS) + len(BINARY_ACTIONS) + len(DISCRETE_ACTIONS) == len(ACTION_COLUMNS)


# ---------------------------------------------------------------------------
# Output layout (flat vector exported as ONNX output "output")
# ---------------------------------------------------------------------------

def build_output_layout() -> dict:
    """Return the exact concatenated output layout with offsets."""
    start = 0
    cont_end = start + len(CONTINUOUS_ACTIONS)
    cont = {"start": start, "end": cont_end, "columns": list(CONTINUOUS_ACTIONS)}
    start = cont_end

    bin_end = start + len(BINARY_ACTIONS)
    binary = {
        "start": start,
        "end": bin_end,
        "columns": list(BINARY_ACTIONS),
        "activation": "sigmoid",
    }
    start = bin_end

    discrete = []
    for name, values in DISCRETE_SPECS.items():
        end = start + len(values)
        discrete.append({
            "name": name,
            "start": start,
            "end": end,
            "classes": len(values),
            "values": list(values),
            "activation": "softmax",
        })
        start = end

    output_map: list[str] = list(CONTINUOUS_ACTIONS) + list(BINARY_ACTIONS)
    for head in discrete:
        output_map.extend(f"{head['name']}[{v}]" for v in head["values"])

    assert len(output_map) == start
    return {
        "total_dim": start,
        "continuous": cont,
        "binary": binary,
        "discrete": discrete,
        "output_map": output_map,
    }


OUTPUT_LAYOUT = build_output_layout()
OUTPUT_DIM = OUTPUT_LAYOUT["total_dim"]

CONT_START = OUTPUT_LAYOUT["continuous"]["start"]
CONT_END = OUTPUT_LAYOUT["continuous"]["end"]
BIN_START = OUTPUT_LAYOUT["binary"]["start"]
BIN_END = OUTPUT_LAYOUT["binary"]["end"]
DISCRETE_LAYOUT = OUTPUT_LAYOUT["discrete"]

# Loss weights (all groups averaged / normalised before weighting).
LOSS_WEIGHT_CONTINUOUS = 1.0
LOSS_WEIGHT_BINARY = 1.0
LOSS_WEIGHT_DISCRETE = 1.0

SEED = 42
VAL_FRACTION = 0.15

# Script-relative output folder: ml/models
SCRIPT_DIR = Path(__file__).resolve().parent
MODELS_DIR = SCRIPT_DIR / "models"


# ---------------------------------------------------------------------------
# Data loading / cleaning
# ---------------------------------------------------------------------------

def resolve_rank_files(kit_dir: Path, ranks_arg: str | None) -> list[Path]:
    """Resolve the list of CSV files to load for a kit."""
    if ranks_arg:
        files: list[Path] = []
        for raw_rank in ranks_arg.split(","):
            rank = raw_rank.strip()
            if not rank:
                continue
            if rank.endswith(".csv") or rank.endswith(".csv.gz"):
                candidates = [kit_dir / rank]
            else:
                candidates = [kit_dir / f"{rank}.csv", kit_dir / f"{rank}.csv.gz"]
            found = next((p for p in candidates if p.is_file()), None)
            if found is None:
                raise FileNotFoundError(
                    f"Rank file for '{rank}' not found in {kit_dir} "
                    f"(tried {', '.join(p.name for p in candidates)})"
                )
            files.append(found)
        if not files:
            raise ValueError("--ranks was provided but contained no rank names")
        return files

    files = [
        p for p in sorted(kit_dir.iterdir())
        if p.is_file() and (p.name.endswith(".csv") or p.name.endswith(".csv.gz"))
    ]
    if not files:
        raise FileNotFoundError(f"No .csv or .csv.gz files found in {kit_dir}")
    return files


def validate_header(path: Path) -> None:
    """Ensure the CSV header matches the RecorderSchema column contract exactly."""
    header = pd.read_csv(path, nrows=0)
    cols = list(header.columns)
    if cols == ALL_COLUMNS:
        return
    missing = [c for c in ALL_COLUMNS if c not in cols]
    extra = [c for c in cols if c not in ALL_COLUMNS]
    detail = []
    if missing:
        detail.append(f"missing={missing}")
    if extra:
        detail.append(f"extra={extra}")
    if not detail:
        detail.append("same names but different order")
    raise ValueError(f"Schema header mismatch in {path}: {'; '.join(detail)}")


def valid_label_mask(df: pd.DataFrame) -> np.ndarray:
    """Rows whose action labels are within the expected binary / class ranges."""
    mask = np.ones(len(df), dtype=bool)
    for col in BINARY_ACTIONS:
        mask &= df[col].isin([0, 1]).to_numpy()
    for col, values in DISCRETE_SPECS.items():
        mask &= df[col].isin(values).to_numpy()
    return mask


def load_data(files: list[Path]) -> pd.DataFrame:
    """Read, clean and concatenate all rank CSVs for a kit.

    Drops malformed lines, non-numeric / NaN / infinite values, missing match
    ids and labels outside the valid ranges. Returns only the columns needed
    for training.
    """
    needed_cols = ["match_id"] + OBSERVATION_COLUMNS + ACTION_COLUMNS
    needed_set = set(needed_cols)
    value_cols = OBSERVATION_COLUMNS + ACTION_COLUMNS
    frames: list[pd.DataFrame] = []
    total_raw = total_kept = 0

    for path in files:
        validate_header(path)

        # Malformed rows (wrong field count) are skipped by pandas; short rows
        # become NaN and are dropped below.
        raw = pd.read_csv(
            path,
            usecols=lambda c: c in needed_set,
            on_bad_lines="skip",
            low_memory=False,
        )
        if not needed_set.issubset(raw.columns):
            absent = sorted(needed_set - set(raw.columns))
            raise ValueError(f"Missing required columns in {path}: {absent}")

        raw = raw[needed_cols].copy()
        raw["match_id"] = raw["match_id"].astype(str).str.strip()
        raw.loc[raw["match_id"].isin(["", "nan", "None"]), "match_id"] = np.nan

        # Coerce everything numeric; corrupted strings become NaN.
        for col in value_cols:
            raw[col] = pd.to_numeric(raw[col], errors="coerce").astype(np.float32)
        raw[value_cols] = raw[value_cols].replace([np.inf, -np.inf], np.nan)

        rows_before = len(raw)
        raw = raw.dropna(subset=needed_cols)
        rows_finite = len(raw)

        raw = raw[valid_label_mask(raw)].copy()
        rows_kept = len(raw)
        total_raw += rows_before
        total_kept += rows_kept

        print(
            f"  {path.name}: {rows_before:,} rows read, "
            f"{rows_before - rows_finite:,} dropped (malformed/NaN/inf), "
            f"{rows_finite - rows_kept:,} dropped (invalid labels), "
            f"{rows_kept:,} kept",
            flush=True,
        )
        if rows_kept:
            frames.append(raw)

    if not frames:
        raise ValueError("No valid rows left after cleaning")

    df = pd.concat(frames, ignore_index=True)
    print(
        f"Loaded {total_kept:,} valid rows out of {total_raw:,} "
        f"({total_raw - total_kept:,} filtered out).",
        flush=True,
    )
    return df


def split_by_match(
    df: pd.DataFrame,
) -> tuple[pd.DataFrame, pd.DataFrame, set[str], set[str]]:
    """85/15 train/val split grouped by match_id (no tick leakage)."""
    matches = df["match_id"].unique()
    if len(matches) < 2:
        raise ValueError(
            f"Need at least 2 distinct match_id values for a match-level split; "
            f"found {len(matches)}. Record more matches or include more ranks."
        )
    rng = np.random.default_rng(SEED)
    shuffled = matches[rng.permutation(len(matches))]
    n_val = int(round(VAL_FRACTION * len(shuffled)))
    n_val = min(max(1, n_val), len(shuffled) - 1)
    val_matches = {str(m) for m in shuffled[:n_val]}
    train_matches = {str(m) for m in shuffled[n_val:]}

    val_mask = df["match_id"].isin(val_matches).to_numpy()
    train_df = df[~val_mask].reset_index(drop=True)
    val_df = df[val_mask].reset_index(drop=True)
    return train_df, val_df, train_matches, val_matches


def compute_scaler(train_df: pd.DataFrame) -> tuple[np.ndarray, np.ndarray]:
    """Mean/std for continuous observations; identity (0, 1) for all others."""
    n_obs = len(OBSERVATION_COLUMNS)
    mean = np.zeros(n_obs, dtype=np.float64)
    std = np.ones(n_obs, dtype=np.float64)
    continuous = set(OBS_CONTINUOUS)

    for j, col in enumerate(OBSERVATION_COLUMNS):
        if col not in continuous:
            continue
        values = train_df[col].to_numpy(dtype=np.float64)
        m = float(values.mean())
        s = float(values.std(ddof=0))
        if s == 0.0 or not math.isfinite(s):
            s = 1e-6
        mean[j] = m
        std[j] = s
    return mean, std


def build_features(df: pd.DataFrame, mean: np.ndarray, std: np.ndarray) -> np.ndarray:
    """Apply the exact (x - mean) / std transform; returns float32 [N, 58]."""
    obs = df[OBSERVATION_COLUMNS].to_numpy(dtype=np.float64, copy=True)
    obs = (obs - mean) / std
    return np.ascontiguousarray(obs, dtype=np.float32)


def build_targets(df: pd.DataFrame) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Return continuous, binary and discrete-index label arrays."""
    cont = np.ascontiguousarray(
        df[CONTINUOUS_ACTIONS].to_numpy(dtype=np.float32, copy=True)
    )
    binary = np.ascontiguousarray(
        df[BINARY_ACTIONS].to_numpy(dtype=np.float32, copy=True)
    )

    disc = np.empty((len(df), len(DISCRETE_ACTIONS)), dtype=np.int64)
    for k, (col, values) in enumerate(DISCRETE_SPECS.items()):
        raw = df[col].to_numpy(dtype=np.int64, copy=True)
        idx = raw - values[0]
        if idx.min() < 0 or idx.max() >= len(values):
            raise ValueError(f"Discrete label out of range for {col}")
        disc[:, k] = idx
    return cont, binary, disc


# ---------------------------------------------------------------------------
# Model
# ---------------------------------------------------------------------------

class BotPolicy(nn.Module):
    """MLP trunk + separate linear heads for continuous, binary and class actions."""

    def __init__(
        self,
        input_dim: int,
        continuous_dim: int,
        binary_dim: int,
        discrete_sizes: list[int],
        hidden_sizes: tuple[int, int] = (256, 128),
        dropout: float = 0.1,
    ) -> None:
        super().__init__()
        layers: list[nn.Module] = []
        prev = input_dim
        for hidden in hidden_sizes:
            layers.append(nn.Linear(prev, hidden))
            layers.append(nn.ReLU())
            layers.append(nn.Dropout(dropout))
            prev = hidden
        self.trunk = nn.Sequential(*layers)
        self.continuous_head = nn.Linear(prev, continuous_dim)
        self.binary_head = nn.Linear(prev, binary_dim)
        self.discrete_heads = nn.ModuleList(
            [nn.Linear(prev, size) for size in discrete_sizes]
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        h = self.trunk(x)
        parts = [self.continuous_head(h), self.binary_head(h)]
        parts.extend(head(h) for head in self.discrete_heads)
        return torch.cat(parts, dim=1)


def task_losses(
    output: torch.Tensor,
    cont_target: torch.Tensor,
    bin_target: torch.Tensor,
    disc_target: torch.Tensor,
) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
    """Compute the multi-task loss: SmoothL1 + BCE-with-logits + CrossEntropy."""
    loss_cont = F.smooth_l1_loss(output[:, CONT_START:CONT_END], cont_target)
    loss_bin = F.binary_cross_entropy_with_logits(
        output[:, BIN_START:BIN_END], bin_target
    )

    losses_disc = []
    for k, head in enumerate(DISCRETE_LAYOUT):
        logits = output[:, head["start"]:head["end"]]
        losses_disc.append(F.cross_entropy(logits, disc_target[:, k]))
    loss_disc = torch.stack(losses_disc).mean()

    total = (
        LOSS_WEIGHT_CONTINUOUS * loss_cont
        + LOSS_WEIGHT_BINARY * loss_bin
        + LOSS_WEIGHT_DISCRETE * loss_disc
    )
    return total, loss_cont, loss_bin, loss_disc


# ---------------------------------------------------------------------------
# Training / evaluation loops
# ---------------------------------------------------------------------------

def run_epoch(
    model: BotPolicy,
    loader: DataLoader,
    device: torch.device,
    optimizer: torch.optim.Optimizer | None,
) -> dict[str, float]:
    training = optimizer is not None
    model.train(training)
    totals = {"total": 0.0, "cont": 0.0, "bin": 0.0, "disc": 0.0}
    seen = 0

    grad_ctx = torch.enable_grad() if training else torch.no_grad()
    with grad_ctx:
        for xb, cb, bb, db in loader:
            xb = xb.to(device)
            cb = cb.to(device)
            bb = bb.to(device)
            db = db.to(device)

            if training:
                optimizer.zero_grad(set_to_none=True)

            output = model(xb)
            total, loss_cont, loss_bin, loss_disc = task_losses(output, cb, bb, db)

            if training:
                total.backward()
                optimizer.step()

            batch_size = xb.size(0)
            seen += batch_size
            totals["total"] += float(total.item()) * batch_size
            totals["cont"] += float(loss_cont.item()) * batch_size
            totals["bin"] += float(loss_bin.item()) * batch_size
            totals["disc"] += float(loss_disc.item()) * batch_size

    denom = max(1, seen)
    return {k: v / denom for k, v in totals.items()}


def select_device() -> torch.device:
    if torch.backends.mps.is_available() and torch.backends.mps.is_built():
        return torch.device("mps")
    if torch.cuda.is_available():
        return torch.device("cuda")
    return torch.device("cpu")


# ---------------------------------------------------------------------------
# Export helpers
# ---------------------------------------------------------------------------

def export_onnx(model: BotPolicy, input_dim: int, onnx_path: Path) -> None:
    """Export to ONNX with a dynamic batch axis (input -> output)."""
    model_cpu = model.to("cpu").eval()
    dummy = torch.zeros(1, input_dim, dtype=torch.float32)
    export_kwargs = dict(
        input_names=["input"],
        output_names=["output"],
        dynamic_axes={"input": {0: "batch"}, "output": {0: "batch"}},
        opset_version=17,
    )
    # Legacy TorchScript exporter is predictable with dynamic_axes; silence the
    # "new exporter is default" deprecation notice (onnxscript is not required).
    with warnings.catch_warnings():
        warnings.filterwarnings("ignore", category=DeprecationWarning)
        try:
            torch.onnx.export(
                model_cpu, dummy, str(onnx_path), dynamo=False, **export_kwargs
            )
        except TypeError:
            # Older torch versions do not know the `dynamo` argument.
            torch.onnx.export(model_cpu, dummy, str(onnx_path), **export_kwargs)


def verify_onnx(onnx_path: Path, model: BotPolicy, input_dim: int) -> None:
    """Run onnxruntime on dummy batches of (1, D) and (4, D); confirm shapes + finite."""
    import onnxruntime as ort

    session = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    input_name = session.get_inputs()[0].name
    output_name = session.get_outputs()[0].name
    assert input_name == "input", f"unexpected ONNX input name: {input_name}"
    assert output_name == "output", f"unexpected ONNX output name: {output_name}"

    for batch in (1, 4):
        dummy = np.zeros((batch, input_dim), dtype=np.float32)
        out = session.run(["output"], {"input": dummy})[0]
        if out.shape != (batch, OUTPUT_DIM):
            raise AssertionError(
                f"ONNX output shape mismatch for batch {batch}: "
                f"got {out.shape}, expected {(batch, OUTPUT_DIM)}"
            )
        if not np.isfinite(out).all():
            raise AssertionError(f"ONNX output contains NaN/Inf for batch {batch}")
        print(
            f"  ONNX check passed: input ({batch}, {input_dim}) -> "
            f"output {tuple(out.shape)}",
            flush=True,
        )

    # Cross-check that ONNX and PyTorch outputs agree on a deterministic batch.
    rng = np.random.default_rng(SEED)
    sample = rng.standard_normal((4, input_dim)).astype(np.float32)
    onnx_out = session.run(["output"], {"input": sample})[0]
    model.eval()
    with torch.no_grad():
        torch_out = model.to("cpu")(torch.from_numpy(sample)).numpy()
    max_diff = float(np.max(np.abs(onnx_out - torch_out)))
    if max_diff > 1e-3:
        raise AssertionError(f"ONNX/PyTorch output mismatch: max diff {max_diff}")
    print(f"  ONNX/PyTorch max abs diff: {max_diff:.2e}", flush=True)


def write_meta(
    path: Path,
    *,
    args: argparse.Namespace,
    files: list[Path],
    data_dir: Path,
    mean: np.ndarray,
    std: np.ndarray,
    train_df: pd.DataFrame,
    val_df: pd.DataFrame,
    train_matches: set[str],
    val_matches: set[str],
    best_epoch: int,
    best_val_loss: float,
    device: torch.device,
    checkpoint_path: Path,
    onnx_path: Path,
) -> dict:
    output_info = {
        "total_dim": OUTPUT_DIM,
        "continuous": OUTPUT_LAYOUT["continuous"],
        "binary": OUTPUT_LAYOUT["binary"],
        "discrete": OUTPUT_LAYOUT["discrete"],
        "output_map": OUTPUT_LAYOUT["output_map"],
    }
    meta = {
        "kit": args.kit,
        "tier": args.tier,
        "schema_version": 1,
        "schema_columns": 86,
        "input_columns": list(OBSERVATION_COLUMNS),
        "observation_groups": {
            "continuous": list(OBS_CONTINUOUS),
            "binary": list(OBS_BINARY),
            "categorical": list(OBS_CATEGORICAL),
        },
        "scaler": {
            "method": "zscore",
            "apply": "x_normalized = (x - mean) / std, in input_columns order",
            "continuous_only": True,
            "mean": [float(v) for v in mean],
            "std": [float(v) for v in std],
        },
        "output": output_info,
        "output_mapping": {
            "continuous": OUTPUT_LAYOUT["continuous"],
            "binary": OUTPUT_LAYOUT["binary"],
            "discrete": OUTPUT_LAYOUT["discrete"],
        },
        "enum_sizes": {name: len(values) for name, values in DISCRETE_SPECS.items()},
        "enum_values": {name: list(values) for name, values in DISCRETE_SPECS.items()},
        "architecture": {
            "type": "mlp",
            "hidden_sizes": [256, 128],
            "dropout": 0.1,
            "input_dim": len(OBSERVATION_COLUMNS),
            "output_dim": OUTPUT_DIM,
        },
        "training": {
            "epochs": args.epochs,
            "batch_size": args.batch_size,
            "lr": args.lr,
            "seed": SEED,
            "val_fraction": VAL_FRACTION,
            "best_epoch": best_epoch,
            "best_val_loss": best_val_loss,
            "device": device.type,
            "loss_weights": {
                "continuous": LOSS_WEIGHT_CONTINUOUS,
                "binary": LOSS_WEIGHT_BINARY,
                "discrete": LOSS_WEIGHT_DISCRETE,
            },
        },
        "data": {
            "data_dir": str(data_dir),
            "files": [f.name for f in files],
            "total_rows": int(len(train_df) + len(val_df)),
            "train_rows": int(len(train_df)),
            "val_rows": int(len(val_df)),
            "train_matches": len(train_matches),
            "val_matches": len(val_matches),
        },
        "artifacts": {
            "onnx": onnx_path.name,
            "checkpoint": checkpoint_path.name,
            "meta": path.name,
        },
    }
    path.write_text(json.dumps(meta, indent=2), encoding="utf-8")
    return meta


def human_size(num_bytes: int) -> str:
    size = float(num_bytes)
    for unit in ("B", "KB", "MB", "GB"):
        if size < 1024.0 or unit == "GB":
            return f"{size:.1f} {unit}" if unit != "B" else f"{int(size)} B"
        size /= 1024.0
    return f"{size:.1f} GB"


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Train the AxolotlPvP behavior-cloning bot from RecorderSchema CSVs."
    )
    parser.add_argument("--kit", required=True, help="Kit id, e.g. mace, crystal, custom, smp")
    parser.add_argument("--tier", required=True, help="Tier/model name, e.g. base, tier1..tier5")
    parser.add_argument(
        "--data-dir",
        default="training_data",
        help="Data root containing <kit>/*.csv (default: training_data; ~ is expanded)",
    )
    parser.add_argument(
        "--ranks",
        default=None,
        help="Comma-separated rank files, e.g. copper_1,copper_2,copper_3 "
             "(default: all .csv/.csv.gz in <data-dir>/<kit>/)",
    )
    parser.add_argument("--epochs", type=int, default=40)
    parser.add_argument("--batch-size", type=int, default=512)
    parser.add_argument("--lr", type=float, default=1e-3)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    if args.epochs < 1:
        raise SystemExit("--epochs must be >= 1")
    if args.batch_size < 1:
        raise SystemExit("--batch-size must be >= 1")

    data_dir = Path(args.data_dir).expanduser().resolve()
    kit_dir = data_dir / args.kit
    if not kit_dir.is_dir():
        raise SystemExit(f"Kit directory not found: {kit_dir}")

    files = resolve_rank_files(kit_dir, args.ranks)

    print("=" * 78)
    print(f"AxolotlPvP behavior-cloning trainer | kit={args.kit} tier={args.tier}")
    print(f"Data dir: {data_dir}")
    print(f"Kit dir : {kit_dir}")
    print(f"Files   : {', '.join(f.name for f in files)}")
    print("=" * 78)

    # Exact schema summary so the contract can be verified by eye.
    print(
        f"Schema: {len(OBSERVATION_COLUMNS)} observation columns, "
        f"{len(ACTION_COLUMNS)} action columns, "
        f"{len(ALL_COLUMNS)} total CSV columns"
    )
    print(f"Observation columns ({len(OBSERVATION_COLUMNS)}):")
    print("  " + ", ".join(OBSERVATION_COLUMNS))
    print(f"Action columns ({len(ACTION_COLUMNS)}):")
    print("  " + ", ".join(ACTION_COLUMNS))
    print(
        "Excluded metadata columns: "
        + ", ".join(METADATA_COLUMNS + [SEGMENT_COLUMN])
        + " (match result is in matches.csv)"
    )
    print(f"Model input dim: {len(OBSERVATION_COLUMNS)} | output dim: {OUTPUT_DIM}")
    print("Output mapping:")
    print(
        f"  continuous [{CONT_START}:{CONT_END}]: "
        + ", ".join(CONTINUOUS_ACTIONS)
    )
    print(
        f"  binary     [{BIN_START}:{BIN_END}] (sigmoid): "
        + ", ".join(BINARY_ACTIONS)
    )
    for head in DISCRETE_LAYOUT:
        print(
            f"  {head['name']} [{head['start']}:{head['end']}] "
            f"({head['classes']} classes, values={head['values'][0]}..{head['values'][-1]}): softmax"
        )

    print("\nLoading data...")
    df = load_data(files)

    train_df, val_df, train_matches, val_matches = split_by_match(df)
    print(
        f"Split by match_id: {len(train_matches)} train matches / "
        f"{len(train_df):,} rows, {len(val_matches)} val matches / "
        f"{len(val_df):,} rows"
    )

    mean, std = compute_scaler(train_df)
    n_zero_std_guarded = int(np.sum(np.isclose(std, 1e-6)))
    print(
        f"Scaler fitted on train split: {len(OBS_CONTINUOUS)} continuous columns "
        f"normalised (identity for {len(OBSERVATION_COLUMNS) - len(OBS_CONTINUOUS)} "
        f"categorical/flag columns); {n_zero_std_guarded} zero-std guard(s)."
    )

    # Build normalised float32 feature matrices and label arrays.
    X_train = build_features(train_df, mean, std)
    X_val = build_features(val_df, mean, std)
    cont_train, bin_train, disc_train = build_targets(train_df)
    cont_val, bin_val, disc_val = build_targets(val_df)

    train_ds = TensorDataset(
        torch.from_numpy(X_train),
        torch.from_numpy(cont_train),
        torch.from_numpy(bin_train),
        torch.from_numpy(disc_train),
    )
    val_ds = TensorDataset(
        torch.from_numpy(X_val),
        torch.from_numpy(cont_val),
        torch.from_numpy(bin_val),
        torch.from_numpy(disc_val),
    )

    device = select_device()
    print(f"Device: {device}")
    pin_memory = device.type == "cuda"
    generator = torch.Generator()
    generator.manual_seed(SEED)
    train_loader = DataLoader(
        train_ds, batch_size=args.batch_size, shuffle=True,
        num_workers=0, pin_memory=pin_memory, generator=generator,
    )
    val_loader = DataLoader(
        val_ds, batch_size=args.batch_size, shuffle=False,
        num_workers=0, pin_memory=pin_memory,
    )

    torch.manual_seed(SEED)
    if device.type == "cuda":
        torch.cuda.manual_seed_all(SEED)

    model = BotPolicy(
        input_dim=len(OBSERVATION_COLUMNS),
        continuous_dim=len(CONTINUOUS_ACTIONS),
        binary_dim=len(BINARY_ACTIONS),
        discrete_sizes=[len(v) for v in DISCRETE_SPECS.values()],
        hidden_sizes=(256, 128),
        dropout=0.1,
    ).to(device)
    optimizer = torch.optim.Adam(model.parameters(), lr=args.lr)

    MODELS_DIR.mkdir(parents=True, exist_ok=True)
    base_name = f"{args.kit}_{args.tier}"
    checkpoint_path = MODELS_DIR / f"{base_name}.pt"
    onnx_path = MODELS_DIR / f"{base_name}.onnx"
    meta_path = MODELS_DIR / f"{base_name}.meta.json"

    print(f"\nTraining on {device.type} for {args.epochs} epoch(s), "
          f"batch_size={args.batch_size}, lr={args.lr}...")
    best_val = float("inf")
    best_epoch = 0
    best_state: dict[str, torch.Tensor] | None = None

    for epoch in range(1, args.epochs + 1):
        started = time.perf_counter()
        train_metrics = run_epoch(model, train_loader, device, optimizer)
        val_metrics = run_epoch(model, val_loader, device, None)
        elapsed = time.perf_counter() - started

        improved = val_metrics["total"] < best_val
        if improved:
            best_val = val_metrics["total"]
            best_epoch = epoch
            best_state = {
                k: v.detach().cpu().clone() for k, v in model.state_dict().items()
            }
            torch.save(
                {
                    "model_state_dict": best_state,
                    "input_dim": len(OBSERVATION_COLUMNS),
                    "output_dim": OUTPUT_DIM,
                    "continuous_dim": len(CONTINUOUS_ACTIONS),
                    "binary_dim": len(BINARY_ACTIONS),
                    "discrete_sizes": [len(v) for v in DISCRETE_SPECS.values()],
                    "hidden_sizes": [256, 128],
                    "dropout": 0.1,
                    "epoch": epoch,
                    "val_loss": best_val,
                    "kit": args.kit,
                    "tier": args.tier,
                },
                checkpoint_path,
            )

        marker = " *new best, checkpoint saved*" if improved else ""
        print(
            f"Epoch {epoch:03d}/{args.epochs:03d} | "
            f"train={train_metrics['total']:.5f} "
            f"(cont={train_metrics['cont']:.5f} "
            f"bin={train_metrics['bin']:.5f} "
            f"disc={train_metrics['disc']:.5f}) | "
            f"val={val_metrics['total']:.5f} | "
            f"best={best_val:.5f} @ epoch {best_epoch} | "
            f"{elapsed:.2f}s{marker}",
            flush=True,
        )

    if best_state is None:
        raise RuntimeError("Training produced no checkpoint")

    print(
        f"\nBest validation loss {best_val:.5f} at epoch {best_epoch}. "
        "Exporting best checkpoint to ONNX..."
    )
    best_model = BotPolicy(
        input_dim=len(OBSERVATION_COLUMNS),
        continuous_dim=len(CONTINUOUS_ACTIONS),
        binary_dim=len(BINARY_ACTIONS),
        discrete_sizes=[len(v) for v in DISCRETE_SPECS.values()],
        hidden_sizes=(256, 128),
        dropout=0.1,
    )
    best_model.load_state_dict(best_state)
    best_model.eval()

    export_onnx(best_model, len(OBSERVATION_COLUMNS), onnx_path)
    verify_onnx(onnx_path, best_model, len(OBSERVATION_COLUMNS))

    write_meta(
        meta_path,
        args=args,
        files=files,
        data_dir=data_dir,
        mean=mean,
        std=std,
        train_df=train_df,
        val_df=val_df,
        train_matches=train_matches,
        val_matches=val_matches,
        best_epoch=best_epoch,
        best_val_loss=best_val,
        device=device,
        checkpoint_path=checkpoint_path,
        onnx_path=onnx_path,
    )

    print("\nArtifacts written:")
    for path in (checkpoint_path, onnx_path, meta_path):
        print(f"  {path}  ({human_size(path.stat().st_size)})")
    print("Done.")


if __name__ == "__main__":
    main()
