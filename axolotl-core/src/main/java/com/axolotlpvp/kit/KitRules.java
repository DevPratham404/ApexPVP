package com.axolotlpvp.kit;

/**
 * Immutable ruleset modifying combat and mechanics for a specific Kit.
 *
 * <p>Core toggles are grouped first for readability. Newer world-interaction
 * toggles are appended at the end so the legacy constructors stay source-compatible.</p>
 */
public record KitRules(
    boolean allowBuild,
    boolean allowHunger,
    boolean comboMode,
    boolean sumoMode,
    boolean soupMode,
    boolean removeEmptyBottles,
    boolean disableCrafting,
    int enderPearlCooldown,
    int goldenAppleCooldown,
    boolean allowBlockBreak,
    boolean allowMobs,
    boolean naturalRegeneration,
    boolean fallDamage
) {
    public KitRules(boolean allowBuild, boolean allowHunger, boolean comboMode, boolean sumoMode) {
        this(allowBuild, allowHunger, comboMode, sumoMode, false, false, false, 0, 0,
                allowBuild, false, true, true);
    }

    public KitRules(boolean allowBuild,
                    boolean allowHunger,
                    boolean comboMode,
                    boolean sumoMode,
                    boolean soupMode,
                    boolean removeEmptyBottles,
                    boolean disableCrafting,
                    int enderPearlCooldown,
                    int goldenAppleCooldown) {
        this(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBuild, false, true, true);
    }

    public static KitRules defaults() {
        return new KitRules(false, true, false, false, false, false, false, 0, 0,
                false, false, true, true);
    }

    /**
     * Convenience factory used by the admin kit settings GUI.
     */
    public KitRules copy() {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode,
                removeEmptyBottles, disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withAllowBuild(boolean value) {
        return new KitRules(value, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withAllowBlockBreak(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                value, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withAllowHunger(boolean value) {
        return new KitRules(allowBuild, value, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withAllowMobs(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, value, naturalRegeneration, fallDamage);
    }

    public KitRules withNaturalRegeneration(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, value, fallDamage);
    }

    public KitRules withFallDamage(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, value);
    }

    public KitRules withComboMode(boolean value) {
        return new KitRules(allowBuild, allowHunger, value, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withSumoMode(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, value, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withSoupMode(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, value, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withRemoveEmptyBottles(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, value,
                disableCrafting, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withDisableCrafting(boolean value) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                value, enderPearlCooldown, goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withEnderPearlCooldown(int seconds) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, Math.max(0, seconds), goldenAppleCooldown,
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }

    public KitRules withGoldenAppleCooldown(int seconds) {
        return new KitRules(allowBuild, allowHunger, comboMode, sumoMode, soupMode, removeEmptyBottles,
                disableCrafting, enderPearlCooldown, Math.max(0, seconds),
                allowBlockBreak, allowMobs, naturalRegeneration, fallDamage);
    }
}
