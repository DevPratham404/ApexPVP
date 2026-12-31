package com.axolotlpvp.training.bot.modules;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import com.axolotlpvp.training.bot.KitCombatModule;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Survival overlay / primary module: low-HP retreat and healing, cobweb/lava
 * water-bucket escape, defensive shielding and HT2+ anti-stun shield drops.
 */
public final class SurvivalHealModule implements KitCombatModule {

    private long nextWaterTick;
    private long dropShieldUntilTick;
    private boolean shieldRaisedByModule;

    @Override
    @NotNull
    public String id() {
        return "SURVIVAL";
    }

    @Override
    public boolean canHandle(@NotNull KitCapabilities capabilities) {
        return capabilities.survival();
    }

    @Override
    public boolean tick(@NotNull HybridCombatRuntime runtime) {
        Player bot = runtime.bot();
        Player target = runtime.target();
        long tick = runtime.tick();
        double dist = runtime.distanceToTarget();

        // Cobweb / lava escape with a water bucket (ignore plain water).
        if (tick >= nextWaterTick && runtime.hasMaterial(Material.WATER_BUCKET)) {
            Block feet = bot.getLocation().getBlock();
            Block body = feet.getRelative(BlockFace.UP);
            boolean hazard = HybridCombatRuntime.isWaterClearableHazard(feet.getType())
                    || HybridCombatRuntime.isWaterClearableHazard(body.getType());
            if (hazard && runtime.swapToMaterial(Material.WATER_BUCKET)
                    && runtime.placeWaterAtFeet()) {
                nextWaterTick = tick + 15;
                runtime.setModuleState("WATER");
                runtime.suppressAttack();
                runtime.markRetreating(true, false);
                retreatMovement(runtime, bot, dist);
                return true;
            }
        }

        // Active consume started for survival: finish it, keep retreating, no attacks.
        ItemStack active = bot.hasActiveItem() ? bot.getActiveItem() : null;
        boolean consuming = active != null
                && bot.getActiveItemHand() == EquipmentSlot.HAND
                && HybridCombatRuntime.isConsumable(active.getType());
        if (consuming) {
            if (runtime.shouldStopHealingConsume(bot)) {
                runtime.cancelHealConsume(bot);
                runtime.setModuleState("HEAL_CANCEL");
                return true;
            }
            runtime.lockHotbar();
            runtime.suppressAttack();
            runtime.markRetreating(true, true);
            retreatMovement(runtime, bot, dist);
            runtime.setModuleState("HEAL");
            return true;
        }

        double hp = bot.getHealth();
        if (hp <= runtime.tier().healThreshold()
                && hp < HybridCombatRuntime.maxHealth(bot) - 0.01
                && !runtime.isHealThreatened(bot)) {
            Material heal = chooseHeal(runtime);
            if (heal != null) {
                if (heal == Material.SPLASH_POTION) {
                    if (runtime.swapToMaterial(heal)) {
                        runtime.throwHealingSplashDown();
                        runtime.lockHotbar();
                        runtime.suppressAttack();
                        runtime.markRetreating(true, true);
                        retreatMovement(runtime, bot, dist);
                        runtime.setModuleState("HEAL");
                        return true;
                    }
                } else if (runtime.swapToMaterial(heal)) {
                    runtime.lockHotbar();
                    runtime.startUsingMainHand();
                    runtime.suppressAttack();
                    runtime.markRetreating(true, true);
                    retreatMovement(runtime, bot, dist);
                    runtime.setModuleState("HEAL");
                    return true;
                }
            }
            // No healing item available: enforce retreat spacing so the bot
            // creates distance instead of walking into the opponent.
            runtime.markRetreating(true, false);
            retreatMovement(runtime, bot, dist);
            runtime.setModuleState("RETREAT");
            return true;
        }

        return tickShield(runtime, bot, target, tick, dist);
    }

    @Nullable
    private Material chooseHeal(@NotNull HybridCombatRuntime runtime) {
        if (runtime.canReenterGapple()) {
            Material gapple = runtime.findMaterial(type ->
                    type == Material.ENCHANTED_GOLDEN_APPLE || type == Material.GOLDEN_APPLE);
            if (gapple != null) {
                return gapple;
            }
        }
        Material soup = runtime.findMaterial(type ->
                type == Material.MUSHROOM_STEW || type == Material.RABBIT_STEW
                        || type == Material.BEETROOT_SOUP);
        if (soup != null) {
            return soup;
        }
        Material splash = runtime.findMaterial(type -> type == Material.SPLASH_POTION);
        if (splash != null) {
            return splash;
        }
        return runtime.findMaterial(type -> type == Material.POTION);
    }

    private void retreatMovement(@NotNull HybridCombatRuntime runtime,
                                 @NotNull Player bot,
                                 double dist) {
        long tick = runtime.tick();
        int forward = dist < 6.5 ? -1 : 0;
        // Never freeze while healing: strafe with periodic jump-resets and
        // micro-strafes across the full consume duration.
        int strafe = ((tick / 6) % 2 == 0) ? 1 : -1;
        boolean jumpReset = bot.isOnGround() && tick % 12 == 0;
        runtime.setMovementOverride(forward, strafe, true, jumpReset, false);
    }

    private boolean tickShield(@NotNull HybridCombatRuntime runtime,
                               @NotNull Player bot,
                               @NotNull Player target,
                               long tick,
                               double dist) {
        ItemStack off = bot.getInventory().getItemInOffHand();
        boolean hasShield = off != null && off.getType() == Material.SHIELD;
        if (!hasShield) {
            shieldRaisedByModule = false;
            return false;
        }

        Material enemyMain = runtime.targetMainHandType();
        boolean enemyAxe = enemyMain.name().endsWith("_AXE");
        if (runtime.tier().antiStunShieldDrop() && enemyAxe && dist <= 3.5) {
            dropShieldUntilTick = tick + 8;
        }
        if (tick < dropShieldUntilTick) {
            if (runtime.activeItemIs(EquipmentSlot.OFF_HAND, Material.SHIELD)) {
                bot.clearActiveItem();
            }
            shieldRaisedByModule = false;
            runtime.suppressShieldRaise(true);
            if (!runtime.hasPrimaryModule()) {
                runtime.setModuleState("DROP_SHIELD");
            }
            return false;
        }

        boolean threat = dist <= 5.0 && (
                target.getFallDistance() > 1.0f
                        || target.getVelocity().getY() < -0.15
                        || enemyMain == Material.MACE);
        boolean shieldActive = runtime.activeItemIs(EquipmentSlot.OFF_HAND, Material.SHIELD);
        if (threat) {
            if (!shieldActive) {
                runtime.startUsingOffHand();
            }
            shieldRaisedByModule = true;
            runtime.setModuleShieldActive(true);
            if (!runtime.hasPrimaryModule()) {
                runtime.setModuleState("SHIELD");
            }
            return false;
        }
        if (shieldRaisedByModule) {
            if (shieldActive) {
                bot.clearActiveItem();
            }
            shieldRaisedByModule = false;
        }
        return false;
    }
}
