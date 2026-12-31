package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.BotTierProfile;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Read/write view of one bot tick handed to {@link CombatSkill}s. It only
 * exposes the shared {@link HybridCombatRuntime} planning primitives so every
 * macro action keeps the same movement, hotbar, rotation and attack guards.
 */
public final class BotContext {

    private final HybridCombatRuntime runtime;

    public BotContext(@NotNull HybridCombatRuntime runtime) {
        this.runtime = runtime;
    }

    @NotNull
    public HybridCombatRuntime runtime() {
        return runtime;
    }

    @NotNull
    public Player bot() {
        return runtime.bot();
    }

    @NotNull
    public Player target() {
        return runtime.target();
    }

    @NotNull
    public BotTierProfile tier() {
        return runtime.tier();
    }

    public long tick() {
        return runtime.tick();
    }

    public double dist() {
        return runtime.distanceToTarget();
    }

    public float[] observation() {
        return runtime.currentObservation();
    }

    public boolean hasWindCharge() {
        return runtime.countMaterial(Material.WIND_CHARGE) > 0;
    }

    public boolean hasPearl() {
        return runtime.hasMaterial(Material.ENDER_PEARL);
    }

    public boolean hasMace() {
        return runtime.hasMaterial(Material.MACE);
    }

    public boolean hasAxe() {
        return runtime.hasMaterialMatching(type -> type.name().endsWith("_AXE"));
    }

    public boolean hasSword() {
        return runtime.hasMaterialMatching(type -> type.name().endsWith("_SWORD"));
    }

    public boolean hasMeleeWeapon() {
        return hasSword() || hasAxe();
    }

    public boolean hasShield() {
        return runtime.isHolding(Material.SHIELD) || hasMaterial(Material.SHIELD);
    }

    public boolean hasMaterial(@NotNull Material material) {
        return runtime.hasMaterial(material);
    }

    public boolean hasMaterialMatching(@NotNull java.util.function.Predicate<Material> predicate) {
        return runtime.hasMaterialMatching(predicate);
    }

    public boolean hasHealingItem() {
        return runtime.findMaterial(type -> type == Material.GOLDEN_APPLE
                || type == Material.ENCHANTED_GOLDEN_APPLE
                || type == Material.SPLASH_POTION
                || type == Material.POTION
                || type == Material.MUSHROOM_STEW
                || type == Material.RABBIT_STEW
                || type == Material.BEETROOT_SOUP) != null;
    }

    public boolean targetGrounded() {
        return runtime.isTargetGrounded();
    }

    public boolean targetBlocking() {
        return runtime.targetBlocking();
    }

    public boolean hasLineOfSight() {
        return runtime.hasLineOfSightToTarget();
    }

    @Nullable
    public Material spearOrTrident() {
        return runtime.findSpearOrTrident();
    }

    /** True when the bot is grounded in a Mace kit and must not spam grounded Mace hits. */
    public boolean maceMeleeSuppressed() {
        return SkillConditions.maceMeleeSuppressed(
                runtime.capabilities().mace(),
                bot().isOnGround(),
                dist(),
                hasWindCharge(),
                hasMeleeWeapon());
    }

    public boolean hasSpear() {
        return runtime.hasMaterialMatching(type -> type.name().endsWith("_SPEAR"));
    }

    public boolean hasTrident() {
        return runtime.hasMaterial(Material.TRIDENT);
    }

    public boolean hasSpearOrTridentAny() {
        return hasSpear() || hasTrident();
    }

    public boolean hasElytra() {
        Player bot = bot();
        if (bot.getInventory() != null && bot.getInventory().getChestplate() != null
                && bot.getInventory().getChestplate().getType() == Material.ELYTRA) {
            return true;
        }
        return runtime.hasMaterial(Material.ELYTRA);
    }

    public boolean hasEndCrystal() { return runtime.hasMaterial(Material.END_CRYSTAL); }
    public boolean hasObsidianLike() {
        return runtime.hasMaterial(Material.OBSIDIAN) || runtime.hasMaterial(Material.CRYING_OBSIDIAN);
    }
    public boolean hasRespawnAnchor() { return runtime.hasMaterial(Material.RESPAWN_ANCHOR); }
    public boolean hasGlowstone() { return runtime.hasMaterial(Material.GLOWSTONE); }
    public boolean hasRail() { return runtime.hasMaterialMatching(type -> type.name().endsWith("_RAIL") || type == Material.RAIL); }
    public boolean hasTntMinecart() { return runtime.hasMaterial(Material.TNT_MINECART); }
    public boolean hasCobweb() { return runtime.hasMaterial(Material.COBWEB); }
    public boolean hasWaterBucket() { return runtime.hasMaterial(Material.WATER_BUCKET); }
    public boolean hasLavaBucket() { return runtime.hasMaterial(Material.LAVA_BUCKET); }
    public boolean hasFireworkRocket() { return runtime.hasMaterial(Material.FIREWORK_ROCKET); }
    public boolean hasCrossbow() { return runtime.hasMaterial(Material.CROSSBOW); }
    public boolean hasBow() { return runtime.hasMaterial(Material.BOW); }
    public boolean hasArrow() {
        return runtime.hasMaterial(Material.ARROW) || runtime.hasMaterial(Material.SPECTRAL_ARROW)
                || runtime.hasMaterial(Material.TIPPED_ARROW);
    }
    public boolean hasFlintAndSteel() { return runtime.hasMaterial(Material.FLINT_AND_STEEL); }
    public boolean hasFireCharge() { return runtime.hasMaterial(Material.FIRE_CHARGE); }
    public boolean hasTotem() { return runtime.hasMaterial(Material.TOTEM_OF_UNDYING); }
    public boolean hasFillerBlock() {
        return runtime.hasMaterial(Material.COBBLESTONE) || runtime.hasMaterial(Material.STONE)
                || runtime.hasMaterial(Material.OBSIDIAN) || runtime.hasMaterial(Material.DIRT)
                || runtime.hasMaterial(Material.NETHERRACK);
    }
    public boolean botBlocking() { return bot().isBlocking(); }
    public boolean botInWaterOrRain() {
        Player bot = bot();
        try {
            if (bot.isInWater()) return true;
            if (bot.getWorld() != null && bot.getWorld().hasStorm()) return true;
        } catch (Throwable ignored) {
        }
        return observation() != null && observation().length > 54 && observation()[54] > 0.5f;
    }
    public Material targetMainHandType() { return runtime.targetMainHandType(); }
    public boolean targetHoldingAxe() {
        Material m = runtime.targetMainHandType();
        return m != null && m.name().endsWith("_AXE");
    }
    public double botHealth() { return runtime.bot().getHealth(); }
    public double botMaxHealth() { return HybridCombatRuntime.maxHealth(runtime.bot()); }

    /** Compact bucket used for the online contextual-bandit bias file. */
    @NotNull
    public String stateBucket() {
        return SkillConditions.bucketFor(observation());
    }
}
