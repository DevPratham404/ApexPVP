package com.apexpvp.training.bot.skills;

import com.apexpvp.training.bot.BotTierProfile;
import com.apexpvp.training.bot.HybridCombatRuntime;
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

    /** Compact bucket used for the online contextual-bandit bias file. */
    @NotNull
    public String stateBucket() {
        return SkillConditions.bucketFor(observation());
    }
}
