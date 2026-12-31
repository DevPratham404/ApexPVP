package com.axolotlpvp.training.bot;

import com.axolotlpvp.bot.BotDifficulty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Scales one trained {@code _base} model into a ladder of bot skill tiers.
 *
 * <p>All tiers run the same ONNX weights; weaker tiers observe delayed
 * opponent state, add aim noise/sway, and soften/sample action logits with a
 * temperature so every tier can be tested immediately without retraining.</p>
 */
public enum BotTierProfile {
    LT5("LT5", "Low Tier 5", 8, 4.5f, 4.0f, 1.80f),
    LT4("LT4", "Low Tier 4", 6, 3.2f, 2.8f, 1.55f),
    LT3("LT3", "Low Tier 3", 4, 2.2f, 1.8f, 1.35f),
    LT2("LT2", "Low Tier 2", 2, 1.3f, 1.0f, 1.15f),
    LT1("LT1", "Low Tier 1", 1, 0.7f, 0.5f, 1.00f),
    HT1("HT1", "High Tier 1", 0, 0.25f, 0.15f, 0.85f),
    HT2("HT2", "High Tier 2", 0, 0.12f, 0.08f, 0.78f),
    HT3("HT3", "High Tier 3", 0, 0.05f, 0.04f, 0.72f),
    HT4("HT4", "High Tier 4", 0, 0.02f, 0.015f, 0.68f),
    HT5("HT5", "High Tier 5", 0, 0.0f, 0.0f, 0.65f);

    private final String id;
    private final String displayName;
    private final int reactionDelayTicks;
    private final float aimNoiseDegrees;
    private final float aimSwayDegrees;
    private final float actionTemperature;

    BotTierProfile(@NotNull String id,
                   @NotNull String displayName,
                   int reactionDelayTicks,
                   float aimNoiseDegrees,
                   float aimSwayDegrees,
                   float actionTemperature) {
        this.id = id;
        this.displayName = displayName;
        this.reactionDelayTicks = reactionDelayTicks;
        this.aimNoiseDegrees = aimNoiseDegrees;
        this.aimSwayDegrees = aimSwayDegrees;
        this.actionTemperature = actionTemperature;
    }

    @NotNull
    public String id() {
        return id;
    }

    @NotNull
    public String displayName() {
        return displayName;
    }

    public int reactionDelayTicks() {
        return reactionDelayTicks;
    }

    public float aimNoiseDegrees() {
        return aimNoiseDegrees;
    }

    public float aimSwayDegrees() {
        return aimSwayDegrees;
    }

    public float actionTemperature() {
        return actionTemperature;
    }

    // ------------------------------------------------------------------
    // Hybrid-controller skill scaling. Stronger tiers react faster, track
    // tighter, execute combos with shorter gaps and make fewer mistakes.
    // ------------------------------------------------------------------

    /** Maximum degrees the Java baseline may rotate yaw per tick. */
    public float maxYawStepDegrees() {
        return switch (this) {
            case LT5 -> 8.0f;
            case LT4 -> 10.0f;
            case LT3 -> 13.0f;
            case LT2 -> 16.0f;
            case LT1 -> 20.0f;
            case HT1 -> 26.0f;
            case HT2 -> 31.0f;
            case HT3 -> 36.0f;
            case HT4 -> 40.0f;
            case HT5 -> 44.0f;
        };
    }

    /** Maximum degrees the Java baseline may rotate pitch per tick. */
    public float maxPitchStepDegrees() {
        return switch (this) {
            case LT5 -> 6.0f;
            case LT4 -> 7.0f;
            case LT3 -> 9.0f;
            case LT2 -> 11.0f;
            case LT1 -> 14.0f;
            case HT1 -> 18.0f;
            case HT2 -> 21.0f;
            case HT3 -> 24.0f;
            case HT4 -> 27.0f;
            case HT5 -> 30.0f;
        };
    }

    /**
     * Minimum attack-cooldown strength required before a standard swing is
     * executed. Lower tiers wait a little longer (closer to 1.0) so their
     * attacks are slower and slightly looser than HT tiers.
     */
    public float minAttackCooldown() {
        return switch (this) {
            case LT5 -> 0.98f;
            case LT4 -> 0.97f;
            case LT3 -> 0.95f;
            case LT2 -> 0.93f;
            case LT1 -> 0.92f;
            default -> 0.90f;
        };
    }

    /** Per-tick chance to start a brief tracking mistake while aiming. */
    public float aimMistakeChance() {
        return switch (this) {
            case LT5 -> 0.020f;
            case LT4 -> 0.017f;
            case LT3 -> 0.013f;
            case LT2 -> 0.009f;
            case LT1 -> 0.006f;
            case HT1 -> 0.003f;
            case HT2 -> 0.0015f;
            case HT3 -> 0.0008f;
            case HT4 -> 0.0003f;
            case HT5 -> 0.0f;
        };
    }

    /** Yaw offset (degrees) applied during an aim mistake. */
    public float aimMistakeDegrees() {
        return switch (this) {
            case LT5 -> 70.0f;
            case LT4 -> 60.0f;
            case LT3 -> 48.0f;
            case LT2 -> 35.0f;
            case LT1 -> 25.0f;
            case HT1 -> 10.0f;
            default -> 0.0f;
        };
    }

    /** Chance to commit to a Wind Charge launch when the opportunity arises. */
    public float windChargeChance() {
        return switch (this) {
            case LT5 -> 0.10f;
            case LT4 -> 0.16f;
            case LT3 -> 0.24f;
            case LT2 -> 0.34f;
            case LT1 -> 0.46f;
            case HT1 -> 0.62f;
            case HT2 -> 0.74f;
            case HT3 -> 0.84f;
            case HT4 -> 0.93f;
            case HT5 -> 1.0f;
        };
    }

    /** Ticks between Wind Charge launch attempts. */
    public int windChargeCooldownTicks() {
        return switch (this) {
            case LT5 -> 100;
            case LT4 -> 90;
            case LT3 -> 80;
            case LT2 -> 70;
            case LT1 -> 60;
            case HT1 -> 45;
            case HT2 -> 40;
            case HT3 -> 35;
            case HT4 -> 30;
            case HT5 -> 25;
        };
    }

    /** Downward pitch used for a Wind Charge launch (always within 75-85 degrees). */
    public float windChargePitchDegrees() {
        return switch (this) {
            case LT5 -> 75.0f;
            case LT4 -> 76.0f;
            case LT3 -> 77.0f;
            case LT2 -> 78.0f;
            case LT1 -> 79.0f;
            case HT1 -> 80.0f;
            case HT2 -> 81.0f;
            case HT3 -> 82.0f;
            case HT4 -> 83.0f;
            case HT5 -> 84.0f;
        };
    }

    /** Ticks between deliberate combo hotbar swaps (obsidian/crystal/hit). */
    public int comboSwapGapTicks() {
        return switch (this) {
            case LT5 -> 10;
            case LT4 -> 9;
            case LT3 -> 8;
            case LT2 -> 7;
            case LT1 -> 6;
            case HT1 -> 3;
            case HT2 -> 3;
            case HT3 -> 2;
            case HT4 -> 2;
            case HT5 -> 2;
        };
    }

    /** Probability that an attempted crystal/anchor placement is on target. */
    public float crystalAccuracy() {
        return switch (this) {
            case LT5 -> 0.45f;
            case LT4 -> 0.55f;
            case LT3 -> 0.65f;
            case LT2 -> 0.74f;
            case LT1 -> 0.82f;
            case HT1 -> 0.90f;
            case HT2 -> 0.94f;
            case HT3 -> 0.97f;
            case HT4 -> 0.99f;
            case HT5 -> 1.0f;
        };
    }

    /** Ticks a spear charge must be held before release. */
    public int spearChargeTicks() {
        return switch (this) {
            case LT5 -> 18;
            case LT4 -> 16;
            case LT3 -> 14;
            case LT2 -> 12;
            case LT1 -> 10;
            case HT1 -> 8;
            case HT2 -> 7;
            case HT3 -> 6;
            case HT4 -> 5;
            case HT5 -> 4;
        };
    }

    /** Ticks between spear/trident charge attempts after a release. */
    public int spearCooldownTicks() {
        return switch (this) {
            case LT5 -> 42;
            case LT4 -> 38;
            case LT3 -> 34;
            case LT2 -> 30;
            case LT1 -> 26;
            case HT1 -> 22;
            case HT2 -> 20;
            case HT3 -> 18;
            case HT4 -> 16;
            case HT5 -> 14;
        };
    }

    /** Maximum health at/below which the survival module starts healing. */
    public float healThreshold() {
        return switch (this) {
            case LT5 -> 8.0f;
            case LT4 -> 9.0f;
            case LT3 -> 10.0f;
            case LT2 -> 11.0f;
            case LT1 -> 11.5f;
            case HT1 -> 12.0f;
            case HT2 -> 12.5f;
            case HT3 -> 13.0f;
            case HT4 -> 13.5f;
            case HT5 -> 14.0f;
        };
    }

    /** HT2+ bots briefly drop shield when the opponent swaps to an axe in melee. */
    public boolean antiStunShieldDrop() {
        return ordinal() >= HT2.ordinal();
    }

    /** Probability that a tier commits to an advanced setup/trigger. */
    public float advancedSkillChance() {
        return switch (this) {
            case LT5 -> 0.35f;
            case LT4 -> 0.45f;
            case LT3 -> 0.55f;
            case LT2 -> 0.65f;
            case LT1 -> 0.75f;
            case HT1 -> 0.88f;
            case HT2 -> 0.92f;
            case HT3 -> 0.955f;
            case HT4 -> 0.98f;
            case HT5 -> 1.0f;
        };
    }

    /** Probability that a shield-raising bot notices an Axe swap and drops shield. */
    public float antiStunDropChance() {
        return switch (this) {
            case LT5 -> 0.25f;
            case LT4 -> 0.35f;
            case LT3 -> 0.45f;
            case LT2 -> 0.55f;
            case LT1 -> 0.65f;
            case HT1 -> 0.86f;
            case HT2 -> 0.92f;
            case HT3 -> 0.96f;
            case HT4 -> 0.99f;
            case HT5 -> 1.0f;
        };
    }

    /** Ticks the shield is kept dropped during an anti-stun counter (4-8). */
    public int antiStunDropTicks() {
        return switch (this) {
            case LT5, LT4 -> 8;
            case LT3, LT2 -> 7;
            case LT1 -> 6;
            case HT1, HT2 -> 5;
            case HT3, HT4, HT5 -> 4;
        };
    }

    /** Use ticks to pre-charge a crossbow (kept loaded for the cart shot). */
    public int crossbowLoadTicks() {
        return switch (this) {
            case LT5 -> 34;
            case LT4 -> 32;
            case LT3 -> 30;
            case LT2 -> 28;
            case LT1 -> 26;
            case HT1 -> 22;
            case HT2 -> 21;
            case HT3 -> 20;
            case HT4 -> 19;
            case HT5 -> 18;
        };
    }

    /** Ticks to fully draw a bow before release. */
    public int bowDrawTicks() {
        return switch (this) {
            case LT5 -> 26;
            case LT4 -> 24;
            case LT3 -> 22;
            case LT2 -> 20;
            case LT1 -> 18;
            case HT1 -> 14;
            case HT2 -> 13;
            case HT3 -> 12;
            case HT4 -> 11;
            case HT5 -> 10;
        };
    }

    /** Target-velocity prediction ticks used for ranged lead. */
    public double rangedLeadTicks(double dist) {
        double base = Math.max(0.0, dist) * 0.55;
        double factor = switch (this) {
            case LT5 -> 1.35;
            case LT4 -> 1.28;
            case LT3 -> 1.20;
            case LT2 -> 1.12;
            case LT1 -> 1.06;
            case HT1 -> 1.0;
            case HT2 -> 0.98;
            case HT3 -> 0.96;
            case HT4 -> 0.94;
            case HT5 -> 0.92;
        };
        return base * factor;
    }

    /** Minimum ticks between fallback sprint-jumps for mace kits with no charges. */
    public int fallbackJumpIntervalTicks() {
        return switch (this) {
            case LT5 -> 42;
            case LT4 -> 38;
            case LT3 -> 34;
            case LT2 -> 30;
            case LT1 -> 26;
            case HT1 -> 22;
            case HT2 -> 20;
            case HT3 -> 18;
            case HT4 -> 16;
            case HT5 -> 14;
        };
    }

    /**
     * Resolves a tier name ({@code LT5..HT1}) or a legacy {@link BotDifficulty}
     * name. Returns {@code null} when the input is not a tier/difficulty.
     */
    @Nullable
    public static BotTierProfile fromStringNullable(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        for (BotTierProfile tier : values()) {
            if (tier.id.equalsIgnoreCase(normalized) || tier.name().equalsIgnoreCase(normalized)
                    || tier.displayName.equalsIgnoreCase(raw.trim())) {
                return tier;
            }
        }
        return switch (normalized) {
            case "EASY" -> LT5;
            case "MEDIUM", "NORMAL" -> LT3;
            case "HARD" -> LT1;
            case "HACKER", "IMPOSSIBLE" -> HT1;
            default -> null;
        };
    }

    @NotNull
    public static BotTierProfile fromString(@Nullable String raw) {
        BotTierProfile tier = fromStringNullable(raw);
        return tier != null ? tier : LT3;
    }

    @NotNull
    public static BotTierProfile fromDifficulty(@NotNull BotDifficulty difficulty) {
        return switch (difficulty) {
            case EASY -> LT5;
            case MEDIUM -> LT3;
            case HARD -> LT1;
            case HACKER -> HT1;
        };
    }

    /** Legacy controller difficulty used when a kit has no ONNX model. */
    @NotNull
    public BotDifficulty legacyDifficulty() {
        return switch (this) {
            case LT5, LT4 -> BotDifficulty.EASY;
            case LT3, LT2 -> BotDifficulty.MEDIUM;
            case LT1 -> BotDifficulty.HARD;
            case HT1, HT2, HT3, HT4, HT5 -> BotDifficulty.HACKER;
        };
    }
}
