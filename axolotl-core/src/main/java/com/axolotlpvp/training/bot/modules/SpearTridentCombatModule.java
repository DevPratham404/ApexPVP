package com.axolotlpvp.training.bot.modules;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import com.axolotlpvp.training.bot.KitCombatModule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Spear / Trident kit behavior. Handles both modern {@code *_SPEAR} items
 * (current {@code spear} kit uses {@code NETHERITE_SPEAR}) and {@code TRIDENT}.
 *
 * <p>Melee range favors sword/axe swaps and dash-in attacks. Outside melee
 * range the module holds item use for a tier-scaled charge duration instead of
 * flickering right-clicks, then releases at range with a slight vertical lead;
 * Riptide tridents launch directly when wet or in a storm.</p>
 */
public final class SpearTridentCombatModule implements KitCombatModule {

    private long chargeStartTick = -1;
    private long nextThrowReadyTick;
    private long nextRiptideTick;

    @Override
    @NotNull
    public String id() {
        return "SPEAR";
    }

    @Override
    public boolean canHandle(@NotNull KitCapabilities capabilities) {
        return capabilities.spear() || capabilities.trident();
    }

    @Override
    public boolean tick(@NotNull HybridCombatRuntime runtime) {
        Material spearType = runtime.findSpearOrTrident();
        if (spearType == null) {
            runtime.setModuleState("IDLE");
            return false;
        }
        Player bot = runtime.bot();
        Player target = runtime.target();
        long tick = runtime.tick();
        double dist = runtime.distanceToTarget();
        int strafe = (int) (((tick / 12) % 2 == 0) ? 1 : -1);

        // Inside melee range: cancel charging, swap to melee and dash in.
        if (dist <= 3.2) {
            if (chargeStartTick >= 0) {
                runtime.clearActiveItem();
                chargeStartTick = -1;
            }
            boolean swapped = runtime.swapToMeleeWeapon();
            if (swapped) {
                runtime.lockHotbar();
            }
            runtime.setModuleState("MELEE");
            if (dist > 1.8) {
                runtime.setMovementOverride(1, 0, true, false, false);
            } else {
                runtime.requestSprint();
            }
            runtime.queueAttack();
            return false;
        }

        // Ranged: aim at the opponent with slight vertical lead past 6 blocks.
        double lead = dist > 6.0 ? 0.35 + (dist - 6.0) * 0.06 : 0.0;
        Location aimPoint = target.getLocation().clone().add(
                0.0, target.getHeight() * 0.5 + lead, 0.0);
        runtime.setAimPoint(aimPoint);

        // Riptide launch when holding a trident in water / storm.
        if (spearType == Material.TRIDENT && tick >= nextRiptideTick
                && isRiptideReady(runtime, bot)) {
            if (!runtime.isHolding(Material.TRIDENT)) {
                runtime.swapToMaterial(Material.TRIDENT);
            }
            runtime.lockHotbar();
            ItemStack stack = bot.getInventory().getItemInMainHand();
            try {
                bot.startRiptideAttack(runtime.tier().spearChargeTicks(), 1.0f, stack);
                runtime.lockHotbar();
                runtime.setModuleState("RIPTIDE");
                nextRiptideTick = tick + runtime.tier().spearCooldownTicks();
                chargeStartTick = -1;
                return false;
            } catch (Throwable ignored) {
                // Fall through to regular trident throw.
            }
        }

        // Not currently charging.
        if (chargeStartTick < 0) {
            if (tick < nextThrowReadyTick) {
                runtime.setModuleState("THROW");
                applySpacing(runtime, dist, strafe);
                return false;
            }
            if (!runtime.isHolding(spearType) && !runtime.swapToMaterial(spearType)) {
                runtime.setModuleState("IDLE");
                return false;
            }
            runtime.lockHotbar();
            runtime.startUsingMainHand();
            chargeStartTick = tick;
            runtime.setModuleState("CHARGE");
            applySpacing(runtime, dist, strafe);
            return false;
        }

        // Already charging: hold the use action without restarting it each tick.
        if (!runtime.hasActiveItem()) {
            chargeStartTick = -1;
            runtime.setModuleState(runtime.isHolding(spearType) ? "THROW" : "IDLE");
            return false;
        }
        runtime.lockHotbar();
        applySpacing(runtime, dist, strafe);
        int needed = runtime.tier().spearChargeTicks();
        if (spearType == Material.TRIDENT) {
            // Vanilla only releases a thrown trident after at least 10 use ticks.
            needed = Math.max(needed, 10);
        }
        if (tick - chargeStartTick >= needed) {
            runtime.queueReleaseActiveItem();
            chargeStartTick = -1;
            nextThrowReadyTick = tick + runtime.tier().spearCooldownTicks();
            runtime.setModuleState("THROW");
            return false;
        }
        runtime.setModuleState("CHARGE");
        return false;
    }

    private void applySpacing(@NotNull HybridCombatRuntime runtime, double dist, int strafe) {
        int forward = dist < 4.0 ? -1 : (dist > 7.5 ? 1 : 0);
        runtime.setMovementOverride(forward, strafe, true, false, false);
    }

    private boolean isRiptideReady(@NotNull HybridCombatRuntime runtime, @NotNull Player bot) {
        if (runtime.tick() < nextRiptideTick) {
            return false;
        }
        if (!bot.isInWater()) {
            if (bot.getWorld() == null || !bot.getWorld().hasStorm()) {
                return false;
            }
        }
        ItemStack spear = null;
        if (runtime.hasMaterial(Material.TRIDENT)) {
            ItemStack hand = bot.getInventory().getItemInMainHand();
            if (hand != null && hand.getType() == Material.TRIDENT) {
                spear = hand;
            } else {
                for (ItemStack stack : bot.getInventory().getContents()) {
                    if (stack != null && stack.getType() == Material.TRIDENT) {
                        spear = stack;
                        break;
                    }
                }
            }
        }
        if (spear == null) {
            return false;
        }
        for (Enchantment enchantment : spear.getEnchantments().keySet()) {
            if ("riptide".equals(enchantment.getKey().getKey())) {
                return true;
            }
        }
        return false;
    }
}
