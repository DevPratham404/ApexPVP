#!/usr/bin/env python3
"""
Pipeline A: auto-labeled Behavior Cloning skill selector.

Scans existing RecorderSchema CSVs in <data-dir>/<kit>/*.csv, labels each tick
with the macro CombatSkill the human was executing using a 15-30 tick
lookahead window, trains a lightweight MLP with class-weighted cross entropy,
early stopping (patience 6), Dropout(0.25) and weight_decay=1e-3 on a
match-level 85/15 split, then exports:

  <out-dir>/<kit>_skill_selector.onnx
  <out-dir>/<kit>_skill_selector.meta.json

Example:
  ml/.venv/bin/python ml/train_skill_selector.py --kit mace --data-dir ~/Desktop/merged_data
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

SCRIPT_DIR = Path(__file__).resolve().parent
DEFAULT_MODELS_DIR = SCRIPT_DIR / "models"

# Must stay in sync with axolotl-core RecorderSchema / ObservationExtractor.
METADATA_COLUMNS = [
    "match_id", "tick", "kit_id", "rank", "elo", "player_role", "opponent_role",
]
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
OBS_CONTINUOUS = {
    "dx", "dy", "dz", "dvx", "dvy", "dvz",
    "targetYawDelta", "targetPitchDelta",
    "selfFallDist", "enemyFallDist",
    "selfVx", "selfVy", "selfVz",
    "selfYaw", "selfPitch", "selfHp", "enemyHp",
    "attackCooldown", "selfNoDamageTicks", "enemyNoDamageTicks",
    "selfFood", "selfSaturation", "selfArmorPoints", "selfToughness",
    "selfActiveItemUsedTime", "selfActiveItemRemainingTime",
    "selfPearlCooldown", "selfGappleCooldown", "selfMainItemCooldown",
    "nearHazardDx", "nearHazardDy", "nearHazardDz",
}
ACTION_COLUMNS = [
    "outDeltaYaw", "outDeltaPitch",
    "forward", "strafe", "jump", "sprint", "sneak",
    "attack", "useItemOrPlace", "hotbarSlot",
    "hit", "crit", "damageDealt", "damageTaken",
    "useTargetDx", "useTargetDy", "useTargetDz",
    "useTargetFace", "useTargetBlockType", "useActionType",
]
ALL_COLUMNS = METADATA_COLUMNS + OBSERVATION_COLUMNS + ACTION_COLUMNS + ["segment"]
assert len(OBSERVATION_COLUMNS) == 58
assert len(ALL_COLUMNS) == 86

# CombatSkillId order (index = class id) — must match Java enum ordering.
SKILLS = [
    # Original 9.
    "WIND_LAUNCH_SMASH",
    "WIND_BURST_CHAIN",
    "STUN_SLAM",
    "PEARL_CATCH",
    "LUNGE_SWAP",
    "CREATE_SPACE",
    "CRYSTAL_COMBO",
    "RETREAT_HEAL",
    "MELEE_NEUTRAL",
    # Mace / aerial / mobility.
    "SPEAR_MACE",
    "ELYTRA_MACE",
    "PEARL_MACE",
    "SAFE_PEARL_ESCAPE",
    # Shield / melee / spacing.
    "SHIELD_BREAKER",
    "HIT_SELECT_SPACING",
    "ANTI_STUN_DROP",
    # Crystal / pearl-flash / anchor.
    "PEARL_FLASH_COMBO",
    "HIT_CRYSTAL",
    "DTAP_CRYSTAL",
    "ANCHOR_COMBO",
    # Cart / trap / utility.
    "CART_COMBO",
    "INSTA_CART",
    "CROSSBOW_CART",
    "WEB_TRAP_LAVA",
    "WEB_EXPLOSIVE_TRAP",
    # Ranged / trident.
    "BOW_CROSSBOW_PRESSURE",
    "RIPTIDE_DIVE",
]
assert len(SKILLS) == 27 and len(set(SKILLS)) == 27
SKILL_INDEX = {name: i for i, name in enumerate(SKILLS)}
MELEE = SKILL_INDEX["MELEE_NEUTRAL"]

# RecorderSchema main-item categories.
ITEM_OTHER = 0
ITEM_SWORD = 1
ITEM_AXE = 2
ITEM_MACE = 3
ITEM_SPEAR = 4
ITEM_TRIDENT = 5
ITEM_END_CRYSTAL = 6
ITEM_OBSIDIAN_OR_ANCHOR = 7
ITEM_MINECART_OR_RAIL = 8
ITEM_WIND_CHARGE = 9
ITEM_PEARL = 10
ITEM_GAPPLE = 11
ITEM_POTION = 12
ITEM_BOW_CROSSBOW = 13
ITEM_UTILITY_BUCKET_WEB = 14
HAZARD_NONE = 0
HAZARD_END_CRYSTAL = 1
HAZARD_TNT_MINECART = 2
HAZARD_PROJECTILE = 3
HAZARD_BLOCK = 4
USE_NONE = 0
USE_BLOCK_PLACE = 1
USE_ITEM = 2
USE_PROJECTILE = 3
USE_CONSUME = 4
USE_ENTITY = 5
BLOCK_AIR = 0
BLOCK_SOLID = 1
BLOCK_OBSIDIAN = 2
BLOCK_RESPAWN_ANCHOR = 3
BLOCK_RAIL = 4
BLOCK_COBWEB = 5
BLOCK_LAVA = 6
BLOCK_WATER = 7


def future_max(values: np.ndarray, steps: int) -> np.ndarray:
    out = values.astype(np.float64, copy=True)
    n = len(out)
    for k in range(1, steps + 1):
        if k >= n:
            break
        shifted = np.full(n, -1e9, dtype=np.float64)
        shifted[:-k] = out[k:]
        out = np.maximum(out, shifted)
    return out


def past_max(values: np.ndarray, steps: int) -> np.ndarray:
    out = values.astype(np.float64, copy=True)
    n = len(out)
    for k in range(1, steps + 1):
        if k >= n:
            break
        shifted = np.full(n, -1e9, dtype=np.float64)
        shifted[k:] = out[:-k]
        out = np.maximum(out, shifted)
    return out


def future_any(mask: np.ndarray, steps: int) -> np.ndarray:
    out = mask.astype(bool, copy=True)
    n = len(out)
    for k in range(1, steps + 1):
        if k >= n:
            break
        shifted = np.zeros(n, dtype=bool)
        shifted[:-k] = out[k:]
        out |= shifted
    return out


def past_any(mask: np.ndarray, steps: int) -> np.ndarray:
    out = mask.astype(bool, copy=True)
    n = len(out)
    for k in range(1, steps + 1):
        if k >= n:
            break
        shifted = np.zeros(n, dtype=bool)
        shifted[k:] = out[:-k]
        out |= shifted
    return out


def future_at(values: np.ndarray, steps: int) -> np.ndarray:
    out = values.astype(np.float64, copy=True)
    n = len(out)
    if steps >= n:
        return out
    out[:-steps] = values[steps:]
    out[-steps:] = values[-1]
    return out


def label_match(group: pd.DataFrame, lookahead: int) -> np.ndarray:
    """Chronological sliding-window auto-labeler for one match."""
    g = group.sort_values("tick", kind="mergesort")
    n = len(g)
    col = {c: g[c].to_numpy() for c in (
        OBSERVATION_COLUMNS + ACTION_COLUMNS
    )}
    main = col["selfMainItem"].astype(np.int64)
    use = col["useItemOrPlace"].astype(np.float64) > 0.5
    self_using = col["selfUsingItem"].astype(np.float64) > 0.5
    attack = col["attack"].astype(np.float64) > 0.5
    forward = col["forward"].astype(np.float64)
    use_type = col["useActionType"].astype(np.float64)
    use_block = col["useTargetBlockType"].astype(np.float64)
    fall = col["selfFallDist"].astype(np.float64)
    self_vy = col["selfVy"].astype(np.float64)
    ground = col["selfGround"].astype(np.float64) > 0.5
    blocking = col["enemyBlocking"].astype(np.float64) > 0.5
    hp = col["selfHp"].astype(np.float64)
    hazard = col["nearHazardType"].astype(np.int64)
    dx = col["dx"].astype(np.float64)
    dz = col["dz"].astype(np.float64)
    dist = np.sqrt(dx * dx + dz * dz)
    self_blocking = col["selfBlocking"].astype(np.float64) > 0.5
    enemy_main = col["enemyMainItem"].astype(np.int64)
    self_gliding = col["selfGliding"].astype(np.float64) > 0.5
    self_riptiding = col["selfRiptiding"].astype(np.float64) > 0.5
    looking_base = col["lookingAtAnchorOrObsidian"].astype(np.float64) > 0.5
    enemy_feet_block = col["enemyFeetBlock"].astype(np.int64)
    self_feet_block = col["selfFeetBlock"].astype(np.int64)

    dx_lag = future_at(dist, min(3, lookahead - 1))

    # --- Raw event masks -------------------------------------------------
    launch_future = (future_max(self_vy, 10) > 0.15) | (future_max(fall, 10) > 0.5)
    wind_launch_event = (main == ITEM_WIND_CHARGE) & use & launch_future
    wind_launch_region = past_any(wind_launch_event, 2) | future_any(wind_launch_event, 8)

    mace_fall_attack = attack & (main == ITEM_MACE) & ((fall > 1.0) | ~ground)
    upward_launch = (past_max(self_vy, 16) > 0.15) | (future_max(self_vy, 16) > 0.15)
    wind_burst_event = mace_fall_attack & upward_launch
    wind_burst_region = past_any(wind_burst_event, 3) | future_any(wind_burst_event, 5)

    axe_fall_hit = attack & (main == ITEM_AXE) & (fall > 0.5)
    future_mace = future_any(main == ITEM_MACE, min(10, lookahead - 1))
    stun_event = axe_fall_hit & (future_mace | blocking)
    stun_region = past_any(stun_event, 3) | future_any(stun_event, 10)

    pearl_use = (main == ITEM_PEARL) & use
    pearl_event = ((hazard == HAZARD_PROJECTILE) & (
        pearl_use | past_any(pearl_use, 3) | future_any(pearl_use, 5)
    )) | (pearl_use & (hazard == HAZARD_PROJECTILE))
    pearl_region = past_any(pearl_event, 2) | future_any(pearl_event, 5)

    spear_use = ((main == ITEM_SPEAR) | (main == ITEM_TRIDENT)) & (use | self_using)
    swap_attack = attack & ((main == ITEM_MACE) | (main == ITEM_SWORD) | (main == ITEM_AXE))
    lunge_event = (spear_use & future_any(swap_attack, min(10, lookahead - 1))) | (
        past_any(spear_use, min(10, lookahead - 1)) & swap_attack
    )
    lunge_region = past_any(lunge_event, 3) | future_any(lunge_event, 5)

    crystal_item = np.isin(main, [ITEM_END_CRYSTAL, ITEM_OBSIDIAN_OR_ANCHOR, ITEM_MINECART_OR_RAIL])
    block_place = use & (np.isin(use_block, [BLOCK_OBSIDIAN, BLOCK_RESPAWN_ANCHOR, BLOCK_RAIL])
                         | crystal_item)
    detonation = (hazard == HAZARD_END_CRYSTAL) | (hazard == HAZARD_TNT_MINECART)
    crystal_event = block_place | (detonation & past_any(block_place, min(20, lookahead - 1)))
    crystal_region = past_any(crystal_event, min(20, lookahead - 1)) | future_any(
        crystal_event, min(15, lookahead - 1))

    consume = ((use_type == USE_CONSUME)
               | use & self_using
               | (np.isin(main, [ITEM_GAPPLE, ITEM_POTION]) & (self_using | use)))
    retreating = (forward < 0) | (hp <= 14.0) | (use & self_using)
    heal_event = consume & retreating
    heal_region = past_any(heal_event, 2) | future_any(heal_event, 10)

    create_space = (dist < 3.5) & ((forward < 0) | (dx_lag > dist + 0.15))

    # --- Priority assignment --------------------------------------------
    labels = np.full(n, MELEE, dtype=np.int64)
    labels[create_space] = SKILL_INDEX["CREATE_SPACE"]
    labels[lunge_region] = SKILL_INDEX["LUNGE_SWAP"]
    labels[crystal_region] = SKILL_INDEX["CRYSTAL_COMBO"]
    labels[heal_region] = SKILL_INDEX["RETREAT_HEAL"]
    labels[pearl_region] = SKILL_INDEX["PEARL_CATCH"]
    labels[wind_launch_region] = SKILL_INDEX["WIND_LAUNCH_SMASH"]
    labels[stun_region] = SKILL_INDEX["STUN_SLAM"]
    labels[wind_burst_region] = SKILL_INDEX["WIND_BURST_CHAIN"]

    # --- Extended 18 skill heuristics ------------------------------------
    melee_main = np.isin(main, [ITEM_SWORD, ITEM_AXE])
    launch = min(12, lookahead - 1)
    teleport_window = min(55, lookahead - 1)

    # SPEAR_MACE: spear/trident use followed by a Mace hit inside the lunge window.
    spear_mace_event = spear_use & future_any((main == ITEM_MACE) & attack, launch)
    spear_mace_region = past_any(spear_mace_event, 3) | future_any(spear_mace_event, 6)
    labels[spear_mace_region] = SKILL_INDEX["SPEAR_MACE"]

    # ELYTRA_MACE: gliding with a future falling Mace hit / boost use.
    elytra_event = self_gliding & (
        future_any((main == ITEM_MACE) & attack, min(18, lookahead - 1))
        | (self_feet_block == 0) & ~ground & (fall > 0.5)
    )
    elytra_region = past_any(elytra_event, 2) | future_any(elytra_event, 8)
    labels[elytra_region] = SKILL_INDEX["ELYTRA_MACE"]

    # PEARL_MACE: offensive pearl followed by an airborne/falling Mace attack.
    pearl_mace_event = pearl_use & future_any(
        (main == ITEM_MACE) & attack & ((fall > 1.0) | ~ground), teleport_window)
    pearl_mace_region = past_any(pearl_mace_event, 3) | future_any(pearl_mace_event, 8)
    labels[pearl_mace_region] = SKILL_INDEX["PEARL_MACE"]

    # SAFE_PEARL_ESCAPE: critical-HP pearl while the opponent is in melee range.
    escape_event = pearl_use & (hp <= 6.0) & (dist < 4.5)
    escape_region = past_any(escape_event, 2) | future_any(escape_event, 4)
    labels[escape_region] = SKILL_INDEX["SAFE_PEARL_ESCAPE"]

    # SHIELD_BREAKER: grounded Axe hit on a blocking opponent (not falling).
    shield_break_event = (main == ITEM_AXE) & attack & blocking & (fall <= 1.0) & ground
    shield_break_region = past_any(shield_break_event, 3) | future_any(shield_break_event, 5)
    labels[shield_break_region] = SKILL_INDEX["SHIELD_BREAKER"]

    # HIT_SELECT_SPACING: brief S-tap followed by a sprint W-tap hit.
    s_tap = (forward < -0.1) & (dist <= 4.0) & (dist >= 1.5) & melee_main & ~blocking
    hit_select_event = past_any(s_tap, 4) & attack & (forward > 0.1) & melee_main
    hit_select_region = past_any(hit_select_event, 3) | future_any(hit_select_event, 4)
    labels[hit_select_region] = SKILL_INDEX["HIT_SELECT_SPACING"]

    # ANTI_STUN_DROP: blocking vs enemy Axe in melee, shield dropped shortly after.
    axe_threat = self_blocking & (enemy_main == ITEM_AXE) & (dist <= 3.8)
    anti_stun_event = axe_threat & future_any(~self_blocking, min(8, lookahead - 1))
    anti_stun_region = past_any(anti_stun_event, 2) | future_any(anti_stun_event, 4)
    labels[anti_stun_region] = SKILL_INDEX["ANTI_STUN_DROP"]

    # PEARL_FLASH_COMBO: long-range pearl into hit + crystal/anchor follow-up.
    pearl_flash_event = pearl_use & (dist >= 5.0) & (dist <= 18.0) & future_any(
        attack & future_any(crystal_event, min(30, lookahead - 1)), teleport_window)
    pearl_flash_region = past_any(pearl_flash_event, 4) | future_any(pearl_flash_event, 8)
    labels[pearl_flash_region] = SKILL_INDEX["PEARL_FLASH_COMBO"]

    # HIT_CRYSTAL: melee knockback hit followed quickly by crystal placement.
    hit_crystal_event = attack & melee_main & (dist >= 2.0) & (dist <= 4.0) & future_any(
        crystal_item & use, min(10, lookahead - 1))
    hit_crystal_region = past_any(hit_crystal_event, 3) | future_any(hit_crystal_event, 6)
    labels[hit_crystal_region] = SKILL_INDEX["HIT_CRYSTAL"]

    # DTAP_CRYSTAL: two quick crystal placements/detonations on an existing base.
    crystal_use = use & (np.isin(main, [ITEM_END_CRYSTAL]) | (use_block == BLOCK_OBSIDIAN))
    crystal_use_future = future_any(crystal_use, min(14, lookahead - 1))
    dtap_event = crystal_use & looking_base & crystal_use_future & crystal_use_future
    dtap_region = past_any(dtap_event, 6) | future_any(dtap_event, 8)
    labels[dtap_region] = SKILL_INDEX["DTAP_CRYSTAL"]

    # ANCHOR_COMBO: anchor placement/charge cycle (looking at anchor or charging).
    anchor_use = use & (looking_base | (use_block == BLOCK_RESPAWN_ANCHOR)) & (
        (main == ITEM_OBSIDIAN_OR_ANCHOR) | (use_block == BLOCK_RESPAWN_ANCHOR)
        | (hazard == HAZARD_BLOCK)
    )
    anchor_region = past_any(anchor_use, 8) | future_any(anchor_use, 8)
    labels[anchor_region] = SKILL_INDEX["ANCHOR_COMBO"]

    # CART_COMBO / INSTA_CART / CROSSBOW_CART.
    rail_place = use & (use_block == BLOCK_RAIL)
    cart_event = rail_place & future_any(
        (main == ITEM_MINECART_OR_RAIL) | (hazard == HAZARD_TNT_MINECART),
        min(20, lookahead - 1))
    cart_region = past_any(cart_event, 4) | future_any(cart_event, 8)
    labels[cart_region] = SKILL_INDEX["CART_COMBO"]

    ignite_event = cart_event & (
        use & np.isin(main, [ITEM_OTHER, ITEM_UTILITY_BUCKET_WEB])
        | future_any(use & (use_type == USE_ITEM), 8)
        | ((dist >= 3.0) & (dist <= 6.0) & ground))
    insta_region = past_any(ignite_event, 3) | future_any(ignite_event, 6)
    labels[insta_region] = SKILL_INDEX["INSTA_CART"]

    crossbow_cart_event = cart_region & (
        (main == ITEM_BOW_CROSSBOW) | future_any(main == ITEM_BOW_CROSSBOW, 20))         & (dist >= 4.0) & (dist <= 7.5)
    crossbow_cart_region = past_any(crossbow_cart_event, 4) | future_any(crossbow_cart_event, 8)
    labels[crossbow_cart_region] = SKILL_INDEX["CROSSBOW_CART"]

    # WEB_TRAP_LAVA / WEB_EXPLOSIVE_TRAP.
    web_place = (use & np.isin(use_block, [BLOCK_COBWEB, BLOCK_LAVA])) | (
        (main == ITEM_UTILITY_BUCKET_WEB) & use) | np.isin(enemy_feet_block, [BLOCK_COBWEB, BLOCK_LAVA])
    web_region = past_any(web_place, 4) | future_any(web_place, 6)
    labels[web_region] = SKILL_INDEX["WEB_TRAP_LAVA"]

    web_explosive_event = (use & (use_block == BLOCK_COBWEB)) & future_any(
        crystal_event | cart_event, min(28, lookahead - 1))
    web_explosive_region = past_any(web_explosive_event, 4) | future_any(web_explosive_event, 8)
    labels[web_explosive_region] = SKILL_INDEX["WEB_EXPLOSIVE_TRAP"]

    # BOW_CROSSBOW_PRESSURE: drawing/using a bow or crossbow beyond 6 blocks.
    ranged_event = (main == ITEM_BOW_CROSSBOW) & (self_using | use) & (dist > 6.0)
    ranged_region = past_any(ranged_event, 4) | future_any(ranged_event, 6)
    labels[ranged_region] = SKILL_INDEX["BOW_CROSSBOW_PRESSURE"]

    # RIPTIDE_DIVE: riptiding or trident use followed by a melee/Mace hit.
    riptide_event = self_riptiding | (
        (main == ITEM_TRIDENT) & (self_using | use)
        & future_any(swap_attack, launch))
    riptide_region = past_any(riptide_event, 4) | future_any(riptide_event, 6)
    labels[riptide_region] = SKILL_INDEX["RIPTIDE_DIVE"]
    return labels


def load_kit_data(kit_dir: Path) -> pd.DataFrame:
    files = sorted(p for p in kit_dir.iterdir()
                   if p.is_file() and (p.name.endswith(".csv") or p.name.endswith(".csv.gz")))
    if not files:
        raise FileNotFoundError(f"No .csv/.csv.gz files in {kit_dir}")
    needed = ["match_id", "tick"] + OBSERVATION_COLUMNS + ACTION_COLUMNS
    needed_set = set(needed)
    frames = []
    for path in files:
        header = pd.read_csv(path, nrows=0)
        cols = list(header.columns)
        if cols != ALL_COLUMNS:
            missing = [c for c in ALL_COLUMNS if c not in cols]
            extra = [c for c in cols if c not in ALL_COLUMNS]
            raise ValueError(f"Schema header mismatch in {path}: missing={missing} extra={extra}"
                             + (" (order differs)" if not missing and not extra else ""))
        raw = pd.read_csv(path, usecols=lambda c: c in needed_set,
                          on_bad_lines="skip", low_memory=False)
        raw = raw[needed].copy()
        raw["match_id"] = raw["match_id"].astype(str).str.strip()
        raw.loc[raw["match_id"].isin(["", "nan", "None"]), "match_id"] = np.nan
        for c in needed:
            if c != "match_id":
                raw[c] = pd.to_numeric(raw[c], errors="coerce")
        raw = raw.replace([np.inf, -np.inf], np.nan).dropna(subset=needed)
        raw = raw[np.isfinite(raw["tick"])].copy()
        raw["tick"] = raw["tick"].astype(np.int64)
        raw["match_id"] = raw["match_id"].astype(str)
        print(f"  {path.name}: {len(raw):,} valid rows", flush=True)
        if len(raw):
            frames.append(raw)
    if not frames:
        raise ValueError("No valid rows")
    df = pd.concat(frames, ignore_index=True)
    print(f"Loaded {len(df):,} rows from {len(files)} file(s)", flush=True)
    return df


def auto_label(df: pd.DataFrame, lookahead: int) -> np.ndarray:
    labels = np.full(len(df), MELEE, dtype=np.int64)
    for match_id, group in df.groupby("match_id", sort=False):
        labels[group.index.to_numpy()] = label_match(group, lookahead)
    return labels


def print_distribution(counts: np.ndarray, prefix: str) -> None:
    total = max(1, int(counts.sum()))
    print(prefix, flush=True)
    for i, name in enumerate(SKILLS):
        count = int(counts[i])
        print(f"  {name:<20} {count:>8,}  ({100.0 * count / total:5.2f}%)", flush=True)


def compute_scaler(train_obs: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    mean = np.zeros(len(OBSERVATION_COLUMNS), dtype=np.float64)
    std = np.ones(len(OBSERVATION_COLUMNS), dtype=np.float64)
    for j, col in enumerate(OBSERVATION_COLUMNS):
        if col not in OBS_CONTINUOUS:
            continue
        values = train_obs[:, j].astype(np.float64)
        m = float(values.mean())
        s = float(values.std(ddof=0))
        if not math.isfinite(s) or s == 0.0:
            s = 1e-6
        mean[j] = m
        std[j] = s
    return mean, std


def normalize(obs: np.ndarray, mean: np.ndarray, std: np.ndarray) -> np.ndarray:
    return ((obs.astype(np.float64) - mean) / std).astype(np.float32)


class SkillPolicy(nn.Module):
    def __init__(self, input_dim: int, classes: int,
                 hidden: tuple[int, int] = (128, 64), dropout: float = 0.25):
        super().__init__()
        h1, h2 = hidden
        self.net = nn.Sequential(
            nn.Linear(input_dim, h1),
            nn.ReLU(),
            nn.Dropout(dropout),
            nn.Linear(h1, h2),
            nn.ReLU(),
            nn.Dropout(dropout),
            nn.Linear(h2, classes),
        )

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.net(x)


def select_device() -> torch.device:
    if torch.backends.mps.is_available() and torch.backends.mps.is_built():
        return torch.device("mps")
    if torch.cuda.is_available():
        return torch.device("cuda")
    return torch.device("cpu")


def run_epoch(model, loader, criterion, device, optimizer=None):
    training = optimizer is not None
    model.train(training)
    total_loss = 0.0
    correct = 0
    seen = 0
    ctx = torch.enable_grad() if training else torch.no_grad()
    with ctx:
        for xb, yb in loader:
            xb = xb.to(device)
            yb = yb.to(device)
            if training:
                optimizer.zero_grad(set_to_none=True)
            logits = model(xb)
            loss = criterion(logits, yb)
            if training:
                loss.backward()
                optimizer.step()
            bs = xb.size(0)
            seen += bs
            total_loss += float(loss.item()) * bs
            correct += int((logits.argmax(dim=1) == yb).sum().item())
    denom = max(1, seen)
    return total_loss / denom, correct / denom


def export_onnx(model: SkillPolicy, input_dim: int, onnx_path: Path) -> None:
    model_cpu = model.to("cpu").eval()
    dummy = torch.zeros(1, input_dim, dtype=torch.float32)
    kwargs = dict(input_names=["input"], output_names=["output"],
                  dynamic_axes={"input": {0: "batch"}, "output": {0: "batch"}},
                  opset_version=17)
    with warnings.catch_warnings():
        warnings.filterwarnings("ignore", category=DeprecationWarning)
        try:
            torch.onnx.export(model_cpu, dummy, str(onnx_path), dynamo=False, **kwargs)
        except TypeError:
            torch.onnx.export(model_cpu, dummy, str(onnx_path), **kwargs)


def verify_onnx(onnx_path: Path, model: SkillPolicy, input_dim: int,
                X_val: np.ndarray, y_val: np.ndarray) -> float:
    import onnxruntime as ort

    session = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
    inp = session.get_inputs()[0]
    out = session.get_outputs()[0]
    assert inp.name == "input" and out.name == "output", (inp.name, out.name)
    for batch in (1, 4):
        dummy = np.zeros((batch, input_dim), dtype=np.float32)
        result = session.run(["output"], {"input": dummy})[0]
        if result.shape != (batch, len(SKILLS)):
            raise AssertionError(f"bad ONNX output shape {result.shape}")
        if not np.isfinite(result).all():
            raise AssertionError("non-finite ONNX output")
    rng = np.random.default_rng(42)
    sample = rng.standard_normal((4, input_dim)).astype(np.float32)
    onnx_out = session.run(["output"], {"input": sample})[0]
    model.eval()
    with torch.no_grad():
        torch_out = model.cpu()(torch.from_numpy(sample)).numpy()
    diff = float(np.max(np.abs(onnx_out - torch_out)))
    if diff > 1e-3:
        raise AssertionError(f"ONNX/PyTorch mismatch {diff}")
    print(f"  ONNX/PyTorch max abs diff: {diff:.2e}", flush=True)

    # ONNX validation accuracy sanity check on a bounded slice to keep memory low.
    n = min(len(X_val), 50000)
    logits = []
    for start in range(0, n, 4096):
        batch = X_val[start:start + 4096]
        logits.append(session.run(["output"], {"input": batch})[0])
    pred = np.concatenate(logits, axis=0).argmax(axis=1)
    acc = float((pred == y_val[:n]).mean()) if n else 0.0
    print(f"  ONNX val accuracy ({n:,} rows): {acc:.4f}", flush=True)
    return acc


def parse_args() -> argparse.Namespace:
    p = argparse.ArgumentParser(description="Train auto-labeled CombatSkill selector")
    p.add_argument("--kit", required=True)
    p.add_argument("--data-dir", default="~/Desktop/merged_data")
    p.add_argument("--out-dir", default=str(DEFAULT_MODELS_DIR))
    p.add_argument("--epochs", type=int, default=80)
    p.add_argument("--patience", type=int, default=6)
    p.add_argument("--batch-size", type=int, default=2048)
    p.add_argument("--lr", type=float, default=1e-3)
    p.add_argument("--lookahead", type=int, default=24,
                   help="Sliding lookahead window in ticks (15-30)")
    p.add_argument("--seed", type=int, default=42)
    return p.parse_args()


def main() -> None:
    args = parse_args()
    if not (15 <= args.lookahead <= 30):
        raise SystemExit("--lookahead must be in 15..30")
    torch.manual_seed(args.seed)
    np.random.seed(args.seed)
    rng = np.random.default_rng(args.seed)

    data_dir = Path(args.data_dir).expanduser().resolve()
    kit_dir = data_dir / args.kit
    if not kit_dir.is_dir():
        raise SystemExit(f"Kit directory not found: {kit_dir}")
    out_dir = Path(args.out_dir).expanduser().resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    print("=" * 76)
    print(f"AxolotlPvP skill selector | kit={args.kit} lookahead={args.lookahead} ticks")
    print("=" * 76)
    df = load_kit_data(kit_dir)
    labels = auto_label(df, args.lookahead)
    df["__skill"] = labels
    print_distribution(np.bincount(labels, minlength=len(SKILLS)),
                       "Auto-labeled skill counts:")

    # Match-level 85/15 split (no tick leakage).
    matches = df["match_id"].unique()
    if len(matches) < 2:
        raise SystemExit(f"Need >=2 match_id values for match-level split, found {len(matches)}")
    shuffled = matches[rng.permutation(len(matches))]
    n_val = min(max(1, int(round(0.15 * len(shuffled)))), len(shuffled) - 1)
    val_matches = set(shuffled[:n_val].tolist())
    val_mask = df["match_id"].isin(val_matches).to_numpy()
    train_df = df.loc[~val_mask].reset_index(drop=True)
    val_df = df.loc[val_mask].reset_index(drop=True)
    print(f"Match split: {len(matches) - len(val_matches)} train / {len(val_matches)} val matches"
          f" -> {len(train_df):,} / {len(val_df):,} rows", flush=True)

    train_obs = train_df[OBSERVATION_COLUMNS].to_numpy(dtype=np.float64)
    val_obs = val_df[OBSERVATION_COLUMNS].to_numpy(dtype=np.float64)
    y_train = train_df["__skill"].to_numpy(dtype=np.int64)
    y_val = val_df["__skill"].to_numpy(dtype=np.int64)
    mean, std = compute_scaler(train_obs)
    X_train = normalize(train_obs, mean, std)
    X_val = normalize(val_obs, mean, std)

    train_counts = np.bincount(y_train, minlength=len(SKILLS)).astype(np.float64)
    class_weights = np.where(train_counts > 0, np.sqrt(len(y_train) / (len(SKILLS) * np.maximum(train_counts, 1.0))), 0.0)
    print("Class weights (sqrt-balanced): " + ", ".join(
        f"{name}={w:.3f}" for name, w in zip(SKILLS, class_weights)), flush=True)

    device = select_device()
    print(f"Device: {device}", flush=True)
    gen = torch.Generator()
    gen.manual_seed(args.seed)
    train_loader = DataLoader(
        TensorDataset(torch.from_numpy(X_train), torch.from_numpy(y_train)),
        batch_size=args.batch_size, shuffle=True, generator=gen,
        pin_memory=(device.type == "cuda"))
    val_loader = DataLoader(
        TensorDataset(torch.from_numpy(X_val), torch.from_numpy(y_val)),
        batch_size=args.batch_size, shuffle=False,
        pin_memory=(device.type == "cuda"))

    model = SkillPolicy(len(OBSERVATION_COLUMNS), len(SKILLS)).to(device)
    criterion = F.cross_entropy
    weight_tensor = torch.tensor(class_weights, dtype=torch.float32, device=device)
    optimizer = torch.optim.Adam(model.parameters(), lr=args.lr, weight_decay=1e-3)

    best_val = float("inf")
    best_epoch = 0
    best_state = None
    stale = 0
    for epoch in range(1, args.epochs + 1):
        t0 = time.perf_counter()
        train_loss, train_acc = run_epoch(
            model, train_loader,
            lambda logits, y: criterion(logits, y, weight=weight_tensor),
            device, optimizer)
        val_loss, val_acc = run_epoch(
            model, val_loader,
            lambda logits, y: criterion(logits, y, weight=weight_tensor),
            device, None)
        elapsed = time.perf_counter() - t0
        improved = val_loss < best_val - 1e-6
        if improved:
            best_val = val_loss
            best_epoch = epoch
            stale = 0
            best_state = {k: v.detach().cpu().clone() for k, v in model.state_dict().items()}
        else:
            stale += 1
        marker = " *best*" if improved else ""
        print(f"Epoch {epoch:03d}/{args.epochs} | train_loss={train_loss:.4f} "
              f"acc={train_acc:.4f} | val_loss={val_loss:.4f} acc={val_acc:.4f} | "
              f"{elapsed:.1f}s{marker}", flush=True)
        if stale >= args.patience:
            print(f"Early stopping at epoch {epoch} (patience {args.patience})", flush=True)
            break

    if best_state is None:
        raise RuntimeError("No best checkpoint")
    best_model = SkillPolicy(len(OBSERVATION_COLUMNS), len(SKILLS))
    best_model.load_state_dict(best_state)
    best_model.eval()
    with torch.no_grad():
        val_logits = best_model(torch.from_numpy(X_val)).numpy()
    pred = val_logits.argmax(axis=1)
    final_acc = float((pred == y_val).mean())
    print(f"\nBest epoch {best_epoch}, best val loss {best_val:.4f}, "
          f"val accuracy {final_acc:.4f} (unweighted CE)", flush=True)
    print("Per-class validation accuracy/recall:", flush=True)
    for i, name in enumerate(SKILLS):
        mask = y_val == i
        if mask.any():
            print(f"  {name:<20} n={int(mask.sum()):>7,} recall={(pred[mask] == i).mean():.4f}",
                  flush=True)

    base = f"{args.kit}_skill_selector"
    onnx_path = out_dir / f"{base}.onnx"
    meta_path = out_dir / f"{base}.meta.json"
    export_onnx(best_model, len(OBSERVATION_COLUMNS), onnx_path)
    onnx_acc = verify_onnx(onnx_path, best_model, len(OBSERVATION_COLUMNS), X_val, y_val)

    meta = {
        "kit": args.kit,
        "tier": "skill_selector",
        "schema_version": 1,
        "input_columns": list(OBSERVATION_COLUMNS),
        "scaler": {
            "method": "zscore",
            "continuous_only": True,
            "mean": [float(v) for v in mean],
            "std": [float(v) for v in std],
        },
        "output": {
            "total_dim": len(SKILLS),
            "classes": list(SKILLS),
            "activation": "softmax",
        },
        "architecture": {
            "type": "mlp",
            "hidden_sizes": [128, 64],
            "dropout": 0.25,
            "weight_decay": 1e-3,
            "patience": args.patience,
            "input_dim": len(OBSERVATION_COLUMNS),
            "output_dim": len(SKILLS),
        },
        "training": {
            "best_epoch": best_epoch,
            "best_val_loss": best_val,
            "val_accuracy": final_acc,
            "onnx_val_accuracy": onnx_acc,
            "class_weights": [float(v) for v in class_weights],
        },
        "auto_labels": {
            "lookahead_ticks": args.lookahead,
            "counts": {name: int(c) for name, c in zip(SKILLS, np.bincount(labels, minlength=len(SKILLS)))},
        },
        "data": {
            "data_dir": str(data_dir),
            "train_rows": int(len(train_df)),
            "val_rows": int(len(val_df)),
            "train_matches": len(matches) - len(val_matches),
            "val_matches": len(val_matches),
        },
    }
    meta_path.write_text(json.dumps(meta, indent=2), encoding="utf-8")
    print(f"\nWrote {onnx_path}\nWrote {meta_path}", flush=True)


if __name__ == "__main__":
    main()
