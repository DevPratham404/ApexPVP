package com.axolotlpvp.training.bot.modules;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import com.axolotlpvp.training.bot.KitCombatModule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Mace kit behavior: Wind Charge launches, shield stun-slam with an axe,
 * falling mace smashes and sprint-jump/pearl fallback when out of charges.
 */
public final class MaceCombatModule implements KitCombatModule {

    private long nextLaunchAttemptTick;
    private long nextFallbackJumpTick;
    private long nextPearlTick;
    private long stunReturnTick;

    @Override
    @NotNull
    public String id() {
        return "MACE";
    }

    @Override
    public boolean canHandle(@NotNull KitCapabilities capabilities) {
        return capabilities.mace();
    }

    @Override
    public boolean tick(@NotNull HybridCombatRuntime runtime) {
        Player bot = runtime.bot();
        Player target = runtime.target();
        long tick = runtime.tick();
        double dist = runtime.distanceToTarget();
        float fallDistance = bot.getFallDistance();
        boolean hasMace = runtime.hasMaterial(Material.MACE);
        boolean hasAxe = runtime.hasMaterialMatching(type -> type.name().endsWith("_AXE"));

        // Return to the Mace immediately after the shield-break axe swing.
        if (stunReturnTick > 0) {
            if (runtime.wasAttackExecutedLastTick() || tick - stunReturnTick >= 4) {
                if (hasMace) {
                    runtime.swapToMaterial(Material.MACE);
                }
                runtime.lockHotbar();
                stunReturnTick = 0;
                runtime.setModuleState("STUN_SLAM");
            } else {
                if (hasAxe) {
                    runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
                }
                runtime.queueAttack();
                runtime.lockHotbar();
                runtime.setModuleState("STUN_SLAM");
                return false;
            }
        }

        // Shield Stun-Slam: falling toward a shield-raising opponent -> axe swing.
        if (fallDistance > 1.5f && runtime.targetBlocking() && dist <= 4.2 && hasAxe) {
            if (runtime.swapToMaterial(type -> type.name().endsWith("_AXE"))) {
                runtime.queueAttack();
                runtime.lockHotbar();
                runtime.setModuleState("STUN_SLAM");
                stunReturnTick = tick + 1;
                return false;
            }
        }

        // Falling Mace Smash: hold Mace, steer onto the target, hit near landing.
        if (fallDistance > 1.5f && dist <= 3.2) {
            if (hasMace && !runtime.isHolding(Material.MACE)) {
                runtime.swapToMaterial(Material.MACE);
            }
            runtime.lockHotbar();
            runtime.setModuleState("SMASH");
            int forward = dist > 1.05 ? 1 : 0;
            runtime.setMovementOverride(forward, 0, true, false, false);
            boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
            double ground = runtime.groundDistanceBelow();
            if (descending && (ground <= 2.0 || fallDistance >= 2.5f)) {
                runtime.queueAttack();
            }
            return false;
        }

        // Wind Charge launch in the 4-10 block band, tier-scaled frequency/accuracy.
        if (runtime.countMaterial(Material.WIND_CHARGE) > 0
                && bot.isOnGround() && !bot.isGliding()
                && dist >= 4.0 && dist <= 10.0
                && !runtime.isWindChargeOnCooldown()
                && !runtime.isNearArenaCeiling()
                && !runtime.isNearArenaCorner()
                && tick >= nextLaunchAttemptTick) {
            float chance = runtime.tier().windChargeChance();
            if (runtime.random().nextFloat() <= chance) {
                if (runtime.swapToMaterial(Material.WIND_CHARGE)) {
                    Location eye = bot.getEyeLocation();
                    Location chest = target.getLocation().clone()
                            .add(0.0, target.getHeight() * 0.5, 0.0);
                    float yaw = HybridCombatRuntime.aimToward(eye, chest)[0];
                    float pitch = runtime.tier().windChargePitchDegrees();
                    float inaccuracy = 1.0f - chance;
                    yaw += (runtime.random().nextFloat() * 2.0f - 1.0f) * inaccuracy * 12.0f;
                    pitch += (runtime.random().nextFloat() * 2.0f - 1.0f) * inaccuracy * 8.0f;
                    // Always launch with a downward 75-85 degree pitch so the
                    // Wind Charge burst lands underneath the bot and pops it up.
                    pitch = (float) HybridCombatRuntime.clamp(pitch, 75.0, 85.0);
                    if (runtime.throwWindCharge(yaw, pitch, "module_launch")) {
                        runtime.setMovementOverride(1, 0, true, true, false);
                        runtime.lockHotbar();
                        runtime.setModuleState("LAUNCH");
                        nextLaunchAttemptTick = tick + runtime.tier().windChargeCooldownTicks();
                        return false;
                    }
                }
            }
            nextLaunchAttemptTick = tick + Math.max(4,
                    runtime.tier().comboSwapGapTicks() + 2 + runtime.random().nextInt(4));
        }

        // No Wind Charges left: sprint-jumps / pearls to regain height or spacing.
        if (runtime.countMaterial(Material.WIND_CHARGE) == 0
                && dist > 3.4
                && tick >= nextFallbackJumpTick) {
            nextFallbackJumpTick = tick + runtime.tier().fallbackJumpIntervalTicks();
            runtime.requestJump();
            runtime.requestSprint();
            runtime.setModuleState("FALLBACK");
            double dy = target.getLocation().getY() - bot.getLocation().getY();
            if (dy > 1.5 && runtime.hasMaterial(Material.ENDER_PEARL) && tick >= nextPearlTick
                    && runtime.canThrowAggressivePearl()) {
                if (runtime.swapToMaterial(Material.ENDER_PEARL)) {
                    runtime.throwPearlAt(target.getLocation().clone().add(0.0, 1.0, 0.0),
                            HybridCombatRuntime.PearlIntent.PEARL_MACE);
                    nextPearlTick = tick + 80;
                    return false;
                }
            }
            return false;
        }

        // Immediate Mace fix: never queue grounded Mace swings while Wind
        // Charges or a Sword/Axe are available inside 4 blocks; swap to melee
        // if no charge is left to launch.
        if (dist < 4.0 && bot.isOnGround() && hasMace
                && (runtime.countMaterial(Material.WIND_CHARGE) > 0
                || runtime.hasMaterialMatching(type -> type.name().endsWith("_SWORD")
                || type.name().endsWith("_AXE")))) {
            if (runtime.countMaterial(Material.WIND_CHARGE) == 0) {
                runtime.swapToMeleeWeapon();
                runtime.lockHotbar();
                runtime.setModuleState("MELEE_SWAP");
                runtime.queueAttack();
            }
            return false;
        }

        // Melee: hold the Mace so the shared baseline/attack guard can swing.
        if (dist <= 3.4 && hasMace) {
            if (!runtime.isHolding(Material.MACE)) {
                runtime.swapToMaterial(Material.MACE);
            }
            runtime.lockHotbar();
            runtime.setModuleState("MELEE");
            runtime.queueAttack();
        }
        return false;
    }
}
