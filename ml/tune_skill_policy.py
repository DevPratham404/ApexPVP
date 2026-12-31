#!/usr/bin/env python3
"""
Pipeline B: lightweight contextual-bandit / self-play reward tuning.

Reads skill episodes logged by Java `SkillEpisodeRecorder`
(plugins/AxolotlPvP/training_data/skill_episodes.csv), groups by
(kit, state bucket, chosen skill), and writes a small bonus bias file
`<out-dir>/<kit>_skill_bias.json` that SkillSelector adds to logits:

    bonus = clip(alpha * (mean_reward(skill,bucket) - mean_reward(bucket)) / scale)

Example:
  ml/.venv/bin/python ml/tune_skill_policy.py \
      --episodes ~/Development/servers/axel-test-server/plugins/AxolotlPvP/training_data/skill_episodes.csv \
      --out-dir ~/Development/servers/axel-test-server/plugins/AxolotlPvP/models
"""

from __future__ import annotations

import argparse
import csv
import json
import math
from collections import defaultdict
from pathlib import Path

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
assert len(SKILLS) == 27


def parse_args() -> argparse.Namespace:
    p = argparse.ArgumentParser(description="Tune SkillSelector bias from episodes")
    p.add_argument("--episodes", required=True)
    p.add_argument("--out-dir", default="models")
    p.add_argument("--kit", default=None, help="Only process one kit id")
    p.add_argument("--alpha", type=float, default=0.5)
    p.add_argument("--clip", type=float, default=1.0)
    p.add_argument("--min-samples", type=int, default=3)
    return p.parse_args()


def main() -> None:
    args = parse_args()
    path = Path(args.episodes).expanduser().resolve()
    if not path.is_file():
        raise SystemExit(f"Episode file not found: {path}")
    out_dir = Path(args.out_dir).expanduser().resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    # kit -> bucket -> skill -> [sum_reward, count]
    stats = defaultdict(lambda: defaultdict(lambda: defaultdict(lambda: [0.0, 0])))
    kit_rewards = defaultdict(list)
    rows = 0
    with path.open(newline="", encoding="utf-8") as fh:
        for row in csv.DictReader(fh):
            try:
                kit = row["kit"].strip().lower()
                bucket = row["bucket"].strip()
                skill = row["chosen_skill"].strip()
                reward = float(row["reward"])
            except (KeyError, ValueError, AttributeError):
                continue
            if args.kit and kit != args.kit.lower():
                continue
            if not math.isfinite(reward) or skill not in SKILLS:
                continue
            entry = stats[kit][bucket][skill]
            entry[0] += reward
            entry[1] += 1
            kit_rewards[kit].append(reward)
            rows += 1

    if rows == 0:
        raise SystemExit("No usable episode rows found")

    for kit, buckets in sorted(stats.items()):
        out_buckets = {}
        print(f"kit={kit}: {len(kit_rewards[kit])} episodes, "
              f"mean reward={sum(kit_rewards[kit]) / len(kit_rewards[kit]):.3f}")
        for bucket, skills in sorted(buckets.items()):
            all_rewards = []
            for skill, (total, count) in skills.items():
                all_rewards.extend([total / count] * count)
            baseline = sum(all_rewards) / max(1, len(all_rewards))
            variance = sum((r - baseline) ** 2 for r in all_rewards) / max(1, len(all_rewards))
            scale = max(1.0, math.sqrt(variance))
            bonuses = {}
            for skill, (total, count) in sorted(skills.items()):
                if count < args.min_samples:
                    continue
                mean = total / count
                bonus = max(-args.clip, min(args.clip,
                                            args.alpha * (mean - baseline) / scale))
                bonuses[skill] = round(bonus, 4)
            if bonuses:
                out_buckets[bucket] = bonuses
                print(f"  {bucket}: " + ", ".join(
                    f"{s}={b:+.3f}(n={skills[s][1]})" for s, b in bonuses.items()))
        payload = {
            "kit": kit,
            "source": str(path),
            "episodes": len(kit_rewards[kit]),
            "alpha": args.alpha,
            "clip": args.clip,
            "buckets": out_buckets,
        }
        out_path = out_dir / f"{kit}_skill_bias.json"
        out_path.write_text(json.dumps(payload, indent=2), encoding="utf-8")
        print(f"  wrote {out_path}")


if __name__ == "__main__":
    main()
