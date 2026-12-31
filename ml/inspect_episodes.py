#!/usr/bin/env python3
"""
Inspect skill-episode CSV data produced by Java ``SkillEpisodeRecorder``.

Example:
  python ml/inspect_episodes.py \
      --episodes ~/Development/servers/axel-test-server/plugins/AxolotlPvP/training_data/skill_episodes.csv \
      [--kit mace] [--tier HT1] [--by-bucket] [--tail 20]

Only the Python standard library is used, so the script can run under either
the system interpreter or ml/.venv/bin/python.
"""

from __future__ import annotations

import argparse
import csv
import math
import os
import statistics
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any, Iterable, Sequence

EXPECTED_COLUMNS = [
    "kit", "tier", "bucket", "state_features", "chosen_skill", "valid_mask",
    "reward", "damage_dealt", "damage_taken", "shield_break_bonus",
    "mace_smash_bonus", "heal_bonus", "waste_penalty", "ticks",
]
NUMERIC_COLUMNS = [
    "reward", "damage_dealt", "damage_taken", "shield_break_bonus",
    "mace_smash_bonus", "heal_bonus", "waste_penalty", "ticks",
]
SKILLS = [
    # Original 9.
    "WIND_LAUNCH_SMASH", "WIND_BURST_CHAIN", "STUN_SLAM", "PEARL_CATCH",
    "LUNGE_SWAP", "CREATE_SPACE", "CRYSTAL_COMBO", "RETREAT_HEAL",
    "MELEE_NEUTRAL",
    # Extended 18.
    "SPEAR_MACE", "ELYTRA_MACE", "PEARL_MACE", "SAFE_PEARL_ESCAPE",
    "SHIELD_BREAKER", "HIT_SELECT_SPACING", "ANTI_STUN_DROP",
    "PEARL_FLASH_COMBO", "HIT_CRYSTAL", "DTAP_CRYSTAL", "ANCHOR_COMBO",
    "CART_COMBO", "INSTA_CART", "CROSSBOW_CART", "WEB_TRAP_LAVA",
    "WEB_EXPLOSIVE_TRAP", "BOW_CROSSBOW_PRESSURE", "RIPTIDE_DIVE",
]
KNOWN_SKILLS = set(SKILLS)
MIN_RELIABLE_SAMPLES = 20
DOMINANCE_THRESHOLD = 0.70


@dataclass
class Episode:
    kit: str
    tier: str
    bucket: str
    state_features: str
    skill: str
    reward: float
    damage_dealt: float
    damage_taken: float
    shield_break_bonus: float
    mace_smash_bonus: float
    heal_bonus: float
    waste_penalty: float
    ticks: int
    raw: list[str]
    line_no: int


@dataclass
class ParseResult:
    episodes: list[Episode]
    total_data_rows: int
    malformed_rows: int
    non_finite_rows: int
    blank_rows: int
    unknown_skills: Counter[str]
    has_header: bool
    timestamp_span: tuple[str, str] | None = None


def parse_args(argv: Sequence[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Inspect skill_episodes.csv reward/sample quality.",
    )
    parser.add_argument("--episodes", required=True,
                        help="Path to skill_episodes.csv")
    parser.add_argument("--kit", default=None,
                        help="Optional case-insensitive kit filter")
    parser.add_argument("--tier", default=None,
                        help="Optional case-insensitive tier filter")
    parser.add_argument("--by-bucket", action="store_true",
                        help="Show per-bucket and per-context-slice breakdowns")
    parser.add_argument("--tail", type=int, default=0, metavar="N",
                        help="Print the last N raw episode rows")
    return parser.parse_args(argv)


def _default_parse_result(has_header: bool = False) -> ParseResult:
    return ParseResult([], 0, 0, 0, 0, Counter(), has_header)


def parse_episodes(path: Path) -> ParseResult:
    if not path.is_file():
        return _default_parse_result()

    result = _default_parse_result()
    header_map: dict[str, int] | None = None
    timestamps: list[str] = []

    try:
        handle = path.open("r", encoding="utf-8-sig", errors="replace", newline="")
    except OSError:
        return result

    with handle:
        reader = csv.reader(handle)
        try:
            for row in reader:
                if not row or all(not (cell or "").strip() for cell in row):
                    result.blank_rows += 1
                    continue
                if header_map is None and result.total_data_rows == 0:
                    lowered = [(cell or "").strip().lower() for cell in row]
                    if lowered and lowered[0] == "kit" and "chosen_skill" in lowered:
                        header_map = {name: i for i, name in enumerate(lowered)}
                        result.has_header = True
                        continue
                result.total_data_rows += 1

                columns = _row_to_columns(row, header_map)
                if columns is None:
                    result.malformed_rows += 1
                    continue
                episode, reason = _parse_row(columns, row, result.total_data_rows)
                if episode is None:
                    if reason == "nonfinite":
                        result.non_finite_rows += 1
                    else:
                        result.malformed_rows += 1
                    continue
                if episode.skill not in KNOWN_SKILLS:
                    result.unknown_skills[episode.skill] += 1
                result.episodes.append(episode)
                ts_index = header_map.get("timestamp") if header_map else None
                if ts_index is not None and ts_index < len(row):
                    ts = (row[ts_index] or "").strip()
                    if ts:
                        timestamps.append(ts)
        except (csv.Error, OSError):
            pass

    if timestamps:
        result.timestamp_span = (min(timestamps), max(timestamps))
    return result


def _row_to_columns(row: list[str], header_map: dict[str, int] | None) -> list[str] | None:
    if header_map is not None:
        needed = max(header_map.values()) + 1
        if len(row) < needed:
            return None
        # Require exact expected width when the header is canonical; extra
        # trailing commas are tracked as malformed.
        canonical = header_map.get("kit") == 0 and len(header_map) == len(EXPECTED_COLUMNS)
        if canonical and len(row) != len(EXPECTED_COLUMNS):
            return None
        return [(row[header_map[name]] if name in header_map else "") for name in EXPECTED_COLUMNS]
    if len(row) != len(EXPECTED_COLUMNS):
        return None
    return [cell.strip() for cell in row]


def _parse_row(columns: list[str], raw: list[str],
               line_no: int) -> tuple[Episode | None, str]:
    kit, tier, bucket = columns[0].strip(), columns[1].strip(), columns[2].strip()
    state_features = columns[3].strip()
    skill = columns[4].strip()
    if not kit or not tier or not skill:
        return None, "malformed"
    numeric: dict[str, float] = {}
    for name, value in zip(NUMERIC_COLUMNS, columns[6:]):
        text = (value or "").strip()
        lowered = text.lower()
        if lowered in {"", "nan", "inf", "-inf", "+inf", "infinity", "-infinity",
                       "+infinity", "na", "null"}:
            return None, "nonfinite"
        try:
            number = float(text)
        except ValueError:
            return None, "malformed"
        if not math.isfinite(number):
            return None, "nonfinite"
        numeric[name] = number
    return Episode(
        kit=kit,
        tier=tier,
        bucket=bucket,
        state_features=state_features,
        skill=skill,
        reward=numeric["reward"],
        damage_dealt=numeric["damage_dealt"],
        damage_taken=numeric["damage_taken"],
        shield_break_bonus=numeric["shield_break_bonus"],
        mace_smash_bonus=numeric["mace_smash_bonus"],
        heal_bonus=numeric["heal_bonus"],
        waste_penalty=numeric["waste_penalty"],
        ticks=max(0, int(numeric["ticks"])),
        raw=[cell.strip() for cell in raw],
        line_no=line_no,
    ), "ok"


def parse_state_features(text: str) -> dict[str, str]:
    features: dict[str, str] = {}
    for part in (text or "").split(";"):
        if ":" not in part:
            continue
        key, value = part.split(":", 1)
        features[key.strip()] = value.strip()
    return features


def _feature_float(features: dict[str, str], key: str) -> float | None:
    try:
        value = float(features[key])
    except (KeyError, TypeError, ValueError):
        return None
    return value if math.isfinite(value) else None


def derive_bucket(episode: Episode) -> tuple[str, str, str] | None:
    """Mirrors SkillConditions.bucketFor(obs) from state_features.

    ``bucketFor`` uses horizontal range sqrt(dx^2+dz^2), ``enemyGround`` at
    obs[18] for the grounded/airborne label and ``enemyBlocking`` at obs[33].
    """
    features = parse_state_features(episode.state_features)
    dx = _feature_float(features, "dx")
    dz = _feature_float(features, "dz")
    enemy_ground = _feature_float(features, "enemyGround")
    enemy_blocking = _feature_float(features, "enemyBlocking")
    if dx is None or dz is None or enemy_ground is None or enemy_blocking is None:
        return None
    horizontal_dist = math.hypot(dx, dz)
    distance_band = "close" if horizontal_dist < 4.0 else (
        "mid" if horizontal_dist <= 7.0 else "far")
    air = "grounded" if enemy_ground > 0.5 else "airborne"
    blocking = "blocking" if enemy_blocking > 0.5 else "clear"
    return distance_band, air, blocking


def bucket_parts(bucket: str) -> tuple[str, str, str] | None:
    parts = (bucket or "").strip().lower().split("_")
    if len(parts) != 3:
        return None
    distance_band, air, blocking = parts
    if distance_band not in {"close", "mid", "far"}:
        return None
    if air not in {"grounded", "airborne"}:
        return None
    if blocking not in {"blocking", "clear"}:
        return None
    return distance_band, air, blocking


def _fmt_float(value: float, digits: int = 3) -> str:
    if not math.isfinite(value):
        return "n/a"
    return f"{value:.{digits}f}"


def _fmt_pct(value: float) -> str:
    return f"{value:.1f}%"


def print_table(headers: Sequence[str], rows: Iterable[Sequence[Any]],
                aligns: Sequence[str] | None = None) -> None:
    rows_list = [["" if cell is None else str(cell) for cell in row] for row in rows]
    widths = [len(header) for header in headers]
    for row in rows_list:
        for i, cell in enumerate(row):
            widths[i] = max(widths[i], len(cell))
    if aligns is None:
        aligns = ["<"] * len(headers)
    header_line = "  ".join(
        f"{headers[i]:{aligns[i]}{widths[i]}}" for i in range(len(headers)))
    print(header_line)
    print("  ".join("-" * width for width in widths))
    for row in rows_list:
        print("  ".join(f"{row[i]:{aligns[i]}{widths[i]}}" for i in range(len(headers))))


def _stats_for(episodes: Sequence[Episode]) -> dict[str, Any]:
    rewards = [episode.reward for episode in episodes]
    count = len(rewards)
    if count == 0:
        return {
            "count": 0, "mean": 0.0, "median": 0.0, "std": 0.0,
            "min": 0.0, "max": 0.0, "positive_pct": 0.0,
            "zero_pct": 0.0, "negative_pct": 0.0,
            "avg_waste": 0.0, "avg_dealt": 0.0, "avg_taken": 0.0,
        }
    positive = sum(1 for reward in rewards if reward > 0.0)
    negative = sum(1 for reward in rewards if reward < 0.0)
    zero = count - positive - negative
    return {
        "count": count,
        "mean": statistics.fmean(rewards),
        "median": statistics.median(rewards),
        "std": statistics.pstdev(rewards, statistics.fmean(rewards)) if count > 1 else 0.0,
        "min": min(rewards),
        "max": max(rewards),
        "positive_pct": positive * 100.0 / count,
        "zero_pct": zero * 100.0 / count,
        "negative_pct": negative * 100.0 / count,
        "avg_waste": statistics.fmean(ep.waste_penalty for ep in episodes),
        "avg_dealt": statistics.fmean(ep.damage_dealt for ep in episodes),
        "avg_taken": statistics.fmean(ep.damage_taken for ep in episodes),
    }


def filter_episodes(episodes: Sequence[Episode], kit: str | None,
                    tier: str | None) -> list[Episode]:
    filtered = list(episodes)
    if kit:
        target = kit.strip().lower()
        filtered = [ep for ep in filtered if ep.kit.lower() == target]
    if tier:
        target = tier.strip().lower()
        filtered = [ep for ep in filtered if ep.tier.lower() == target]
    return filtered


def print_overall(path: Path, parsed: ParseResult, episodes: Sequence[Episode],
                  kit: str | None, tier: str | None) -> None:
    print("=== Overall ===")
    try:
        file_size = path.stat().st_size
        mtime = datetime.fromtimestamp(path.stat().st_mtime).isoformat(timespec="seconds")
    except OSError:
        file_size = 0
        mtime = "unknown"
    print(f"File:            {path}")
    print(f"File size:       {file_size} bytes ({file_size / 1024.0:.1f} KB)")
    print(f"Last modified:   {mtime}")
    if parsed.timestamp_span:
        print(f"Session span:    {parsed.timestamp_span[0]} .. {parsed.timestamp_span[1]}")
    else:
        print("Session span:    no timestamp column (file mtime shown above)")
    filters = []
    if kit:
        filters.append(f"kit={kit}")
    if tier:
        filters.append(f"tier={tier}")
    print(f"Filters:         {', '.join(filters) if filters else 'none'}")
    print(f"Data rows read:  {parsed.total_data_rows}")
    print(f"Malformed rows:  {parsed.malformed_rows}")
    print(f"Non-finite rows: {parsed.non_finite_rows}")
    print(f"Blank lines:     {parsed.blank_rows}")
    print(f"Valid rows:      {len(episodes)}"
          + (f" (of {len(parsed.episodes)} before filters)" if filters else ""))

    if not episodes:
        print("No valid episode rows to summarize.")
        return

    kits = Counter(ep.kit for ep in episodes)
    tiers = Counter(ep.tier for ep in episodes)
    print(f"Unique kits:     {len(kits)} ({', '.join(f'{k}={v}' for k, v in kits.most_common())})")
    print(f"Unique tiers:    {len(tiers)} ({', '.join(f'{k}={v}' for k, v in tiers.most_common())})")
    overall = _stats_for(episodes)
    print(f"Reward mean/med/std: {_fmt_float(overall['mean'])} / "
          f"{_fmt_float(overall['median'])} / {_fmt_float(overall['std'])}")
    print(f"Reward min/max:      {_fmt_float(overall['min'])} / {_fmt_float(overall['max'])}")
    print(f"Reward +/0/-:        {_fmt_pct(overall['positive_pct'])} / "
          f"{_fmt_pct(overall['zero_pct'])} / {_fmt_pct(overall['negative_pct'])}")
    print(f"Avg damage dealt/taken: {_fmt_float(overall['avg_dealt'], 2)} / "
          f"{_fmt_float(overall['avg_taken'], 2)} | avg waste penalty: "
          f"{_fmt_float(overall['avg_waste'])}")


def print_skill_table(episodes: Sequence[Episode]) -> None:
    print("\n=== Per-skill summary ===")
    if not episodes:
        print("No rows.")
        return
    groups: dict[str, list[Episode]] = defaultdict(list)
    for episode in episodes:
        groups[episode.skill].append(episode)
    total = len(episodes)
    rows = []
    summaries = []
    for skill, group in groups.items():
        stats = _stats_for(group)
        summaries.append((skill, stats))
    summaries.sort(key=lambda item: (-item[1]["count"], item[0]))
    for skill, stats in summaries:
        rows.append([
            skill,
            stats["count"],
            f"{stats['count'] * 100.0 / total:.1f}%",
            _fmt_float(stats["mean"]),
            _fmt_float(stats["median"]),
            _fmt_float(stats["std"]),
            _fmt_float(stats["min"]),
            _fmt_float(stats["max"]),
            _fmt_pct(stats["positive_pct"]),
            _fmt_float(stats["avg_waste"]),
        ])
    print_table(
        ["skill", "count", "share", "mean", "median", "std", "min", "max",
         "positive%", "avgWaste"],
        rows,
        aligns=["<", ">", ">", ">", ">", ">", ">", ">", ">", ">"],
    )


def print_bucket_breakdown(episodes: Sequence[Episode]) -> None:
    print("\n=== By bucket ===")
    if not episodes:
        print("No rows.")
        return
    total = len(episodes)
    groups: dict[str, list[Episode]] = defaultdict(list)
    for episode in episodes:
        groups[episode.bucket or "(blank)"].append(episode)
    rows = []
    for bucket, group in sorted(groups.items(), key=lambda item: (-len(item[1]), item[0])):
        stats = _stats_for(group)
        skill_counts = Counter(ep.skill for ep in group)
        dominant_skill, dominant_count = skill_counts.most_common(1)[0]
        rows.append([
            bucket,
            stats["count"],
            f"{stats['count'] * 100.0 / total:.1f}%",
            _fmt_float(stats["mean"]),
            _fmt_pct(stats["positive_pct"]),
            len(skill_counts),
            f"{dominant_skill} ({dominant_count * 100.0 / stats['count']:.0f}%)",
            _fmt_float(stats["avg_dealt"], 2),
            _fmt_float(stats["avg_taken"], 2),
            _fmt_float(stats["avg_waste"]),
        ])
    print_table(
        ["bucket", "count", "share", "avgReward", "positive%", "skills",
         "topSkill (share)", "avgDealt", "avgTaken", "avgWaste"],
        rows,
        aligns=["<", ">", ">", ">", ">", ">", "<", ">", ">", ">"],
    )

    # Context slices derived from state_features (fallback: bucket label).
    slices: dict[str, dict[str, list[Episode]]] = {
        "range": defaultdict(list),
        "enemy_air": defaultdict(list),
        "blocking": defaultdict(list),
        "self_vs_enemy_ground": defaultdict(list),
    }
    fallback_count = 0
    for episode in episodes:
        parts = derive_bucket(episode) or bucket_parts(episode.bucket)
        if parts is None:
            fallback_count += 1
            continue
        distance_band, air, blocking = parts
        slices["range"][distance_band].append(episode)
        slices["enemy_air"][air].append(episode)
        slices["blocking"][blocking].append(episode)
        features = parse_state_features(episode.state_features)
        self_ground = _feature_float(features, "selfGround")
        enemy_ground = _feature_float(features, "enemyGround")
        if self_ground is not None and enemy_ground is not None:
            p_self = "grounded" if self_ground > 0.5 else "airborne"
            p_enemy = "grounded" if enemy_ground > 0.5 else "airborne"
            slices["self_vs_enemy_ground"][f"{p_self}/{p_enemy}"].append(episode)

    for title, key in (("Distance band (horizontal)", "range"),
                       ("Enemy grounded/airborne (bucket label)", "enemy_air"),
                       ("Enemy blocking/clear", "blocking"),
                       ("Self/enemy ground", "self_vs_enemy_ground")):
        groups_slice = slices[key]
        if not groups_slice:
            continue
        print(f"\n-- {title} --")
        slice_rows = []
        for label, group in sorted(groups_slice.items(),
                                   key=lambda item: (-len(item[1]), item[0])):
            stats = _stats_for(group)
            distinct_skills = len({ep.skill for ep in group})
            slice_rows.append([
                label,
                stats["count"],
                f"{stats['count'] * 100.0 / total:.1f}%",
                _fmt_float(stats["mean"]),
                _fmt_pct(stats["positive_pct"]),
                distinct_skills,
                _fmt_float(stats["avg_dealt"], 2),
                _fmt_float(stats["avg_taken"], 2),
            ])
        print_table(
            ["slice", "count", "share", "avgReward", "positive%", "skills",
             "avgDealt", "avgTaken"],
            slice_rows,
            aligns=["<", ">", ">", ">", ">", ">", ">", ">"],
        )
    if fallback_count:
        print(f"\nWarning: {fallback_count} rows had neither parseable state_features "
              f"nor a valid bucket label.")


def print_tail(episodes: Sequence[Episode], count: int) -> None:
    print(f"\n=== Last {count} episodes ===")
    if count <= 0:
        return
    if not episodes:
        print("No rows.")
        return
    selected = episodes[-count:]
    for episode in selected:
        print(
            f"#{episode.line_no} | {episode.kit} | {episode.tier} | {episode.bucket} | "
            f"{episode.skill} | reward={episode.reward:.4f} | "
            f"dealt={episode.damage_dealt:.3f} | taken={episode.damage_taken:.3f} | "
            f"shield={episode.shield_break_bonus:.3f} | mace={episode.mace_smash_bonus:.3f} | "
            f"heal={episode.heal_bonus:.3f} | waste={episode.waste_penalty:.3f} | ticks={episode.ticks}"
        )
        print(f"    features: {episode.state_features}")


def print_suspicious(parsed: ParseResult, episodes: Sequence[Episode]) -> None:
    print("\n=== Suspicious reward / data flags ===")
    flags: list[str] = []
    if not parsed.has_header and parsed.total_data_rows > 0:
        flags.append("Missing CSV header row (parsed using canonical column order).")
    if parsed.malformed_rows:
        flags.append(f"{parsed.malformed_rows} malformed data rows skipped.")
    if parsed.non_finite_rows:
        flags.append(f"{parsed.non_finite_rows} rows contained NaN/Inf/non-finite values.")
    if parsed.unknown_skills:
        detail = ", ".join(f"{name}={count}" for name, count in parsed.unknown_skills.most_common())
        flags.append(f"Unknown skill labels present: {detail}.")
    if not episodes:
        flags.append("No valid rows after filtering.")
        for flag in flags:
            print(f"- {flag}")
        return

    total = len(episodes)
    skill_groups: dict[str, list[Episode]] = defaultdict(list)
    for episode in episodes:
        skill_groups[episode.skill].append(episode)

    missing = [skill for skill in SKILLS if skill not in skill_groups]
    if missing:
        flags.append(f"Missing expected skills ({len(missing)}): {', '.join(missing)}.")
    for skill, group in sorted(skill_groups.items()):
        if skill not in KNOWN_SKILLS:
            continue
        share = len(group) * 100.0 / total
        if share > DOMINANCE_THRESHOLD * 100.0:
            flags.append(f"Dominance: {skill} is {share:.1f}% of rows (>70%), low skill diversity.")
        if len(group) < MIN_RELIABLE_SAMPLES:
            flags.append(f"Low sample: {skill} has {len(group)} rows (<{MIN_RELIABLE_SAMPLES}).")
        stats = _stats_for(group)
        if len(group) >= 5 and stats["std"] < 1e-9:
            flags.append(f"Zero variance: {skill} rewards are constant at "
                         f"{stats['min']:.3f} across {len(group)} rows.")
        if stats["avg_waste"] > 0.5:
            flags.append(f"High waste penalty: {skill} average waste_penalty="
                         f"{stats['avg_waste']:.3f}.")
        waste_heavy = sum(1 for ep in group if ep.waste_penalty >= 1.0)
        if len(group) >= 5 and waste_heavy * 100.0 / len(group) > 35.0:
            flags.append(f"Frequent waste penalty: {skill} has waste_penalty>=1.0 on "
                         f"{waste_heavy}/{len(group)} rows.")
        extreme_negative = sum(1 for ep in group if ep.reward < -5.0)
        if len(group) >= 5 and extreme_negative * 100.0 / len(group) > 25.0:
            flags.append(f"Extreme negatives: {skill} has reward<-5 on "
                         f"{extreme_negative}/{len(group)} rows.")

    negative_waste = sum(1 for ep in episodes if ep.waste_penalty < -1e-9)
    if negative_waste:
        flags.append(f"{negative_waste} rows have negative waste_penalty "
                     f"(expected >= 0, check reward signs).")

    mismatched_reward = 0
    for episode in episodes:
        expected = (1.5 * episode.damage_dealt
                    - 1.2 * episode.damage_taken
                    + episode.shield_break_bonus
                    + episode.mace_smash_bonus
                    + episode.heal_bonus
                    - episode.waste_penalty)
        if abs(expected - episode.reward) > 1e-3:
            mismatched_reward += 1
    if mismatched_reward:
        flags.append(f"Reward formula mismatch: {mismatched_reward}/{total} rows differ from "
                     f"1.5*dealt - 1.2*taken + shieldBreak + maceSmash + healBonus - wastePenalty.")

    overall = _stats_for(episodes)
    if overall["zero_pct"] > 60.0:
        flags.append(f"High zero-reward share: {overall['zero_pct']:.1f}% of rewards are 0.0.")
    if overall["negative_pct"] > 60.0:
        flags.append(f"High negative-reward share: {overall['negative_pct']:.1f}% of rewards are < 0.")
    if overall["std"] < 1e-9 and total >= 5:
        flags.append(f"Overall zero variance: all {total} rewards are {overall['min']:.3f}.")

    bucket_mismatch = 0
    invalid_bucket = 0
    for episode in episodes:
        derived = derive_bucket(episode)
        parts = bucket_parts(episode.bucket)
        if parts is None:
            invalid_bucket += 1
        elif derived is not None and derived != parts:
            bucket_mismatch += 1
        if derived is None:
            # state_features lacking required keys is worth surfacing once.
            pass
    if invalid_bucket:
        flags.append(f"{invalid_bucket} rows have an unrecognized bucket label.")
    if bucket_mismatch:
        flags.append(f"Bucket/state mismatch: {bucket_mismatch} rows' bucket label differs from "
                     f"state_features (horizontal dx/dz, enemyGround, enemyBlocking).")

    zero_damage = sum(1 for ep in episodes
                      if ep.damage_dealt == 0.0 and ep.damage_taken == 0.0)
    if total >= 5 and zero_damage * 100.0 / total > 50.0:
        flags.append(f"Passive episodes: {zero_damage}/{total} rows have zero damage "
                     f"dealt and taken (bots may not be fighting).")

    if not flags:
        print("No suspicious patterns detected.")
        return
    for flag in flags:
        print(f"- {flag}")


def main(argv: Sequence[str] | None = None) -> int:
    args = parse_args(argv)
    path = Path(os.path.expanduser(args.episodes))
    if not path.is_file():
        print(f"ERROR: episode file not found: {path}", file=sys.stderr)
        return 2

    parsed = parse_episodes(path)
    episodes = filter_episodes(parsed.episodes, args.kit, args.tier)

    print_overall(path, parsed, episodes, args.kit, args.tier)
    if episodes:
        print_skill_table(episodes)
        if args.by_bucket:
            print_bucket_breakdown(episodes)
    print_suspicious(parsed, episodes)
    if args.tail > 0:
        print_tail(episodes, args.tail)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
