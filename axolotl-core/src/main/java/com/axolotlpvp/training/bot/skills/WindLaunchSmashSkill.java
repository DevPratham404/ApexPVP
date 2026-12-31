package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Jump + look down (75-85 deg) + throw Wind Charge + swap to Mace + track the
 * target horizontally + falling smash when {@code fallDistance > 1.5}.
 */
public final class WindLaunchSmashSkill implements CombatSkill {

    private static final double MIN_WIND_LAUNCH_DIST = 1.5;
    private static final double MAX_WIND_LAUNCH_DIST = 10.5;
    private static final int FAILED_ATTEMPT_COOLDOWN_TICKS = 15;

    private boolean launched;
    private boolean windThrowAttempted;
    private long startTick;
    private long launchTick;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.WIND_LAUNCH_SMASH;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        // Wind Charge may launch from close range too (grounded-mace fix), as
        // long as a charge remains and the target is within launch band.
        // Once launched, keep the macro action alive through the whole arc so
        // the last Wind Charge still completes its falling smash.
        if (launched) {
            return ctx.dist() <= 12.0 || !ctx.bot().isOnGround();
        }
        return ctx.hasWindCharge() && ctx.dist() <= MAX_WIND_LAUNCH_DIST
                && !ctx.runtime().isWindChargeOnCooldown();
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        launched = false;
        windThrowAttempted = false;
        startTick = ctx.tick();
        launchTick = -1;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();

        if (!launched) {
            // At most one Wind Charge attempt per macro invocation. Failed
            // throws/launches exit cleanly instead of re-throwing next tick.
            if (windThrowAttempted) {
                return;
            }
            if (!ctx.hasWindCharge()
                    || !bot.isOnGround() || bot.isGliding()
                    || bot.getFallDistance() > 0.05f
                    || dist < MIN_WIND_LAUNCH_DIST || dist > MAX_WIND_LAUNCH_DIST
                    || runtime.isNearArenaCeiling()
                    || runtime.isNearArenaCorner()) {
                windThrowAttempted = true;
                runtime.setModuleState("LAUNCH_ABORT");
                return;
            }
            windThrowAttempted = true;
            if (!runtime.swapToMaterial(Material.WIND_CHARGE)) {
                runtime.setModuleState("LAUNCH_FAILED");
                return;
            }
            Location eye = bot.getEyeLocation();
            Location chest = target.getLocation().clone().add(0.0, target.getHeight() * 0.5, 0.0);
            float yaw = HybridCombatRuntime.aimToward(eye, chest)[0];
            float pitch = runtime.tier().windChargePitchDegrees();
            float chance = Math.max(0.05f, runtime.tier().windChargeChance());
            float inaccuracy = 1.0f - chance;
            yaw += (runtime.random().nextFloat() * 2.0f - 1.0f) * inaccuracy * 12.0f;
            pitch += (runtime.random().nextFloat() * 2.0f - 1.0f) * inaccuracy * 8.0f;
            pitch = (float) HybridCombatRuntime.clamp(pitch, 75.0, 85.0);
            if (runtime.throwWindCharge(yaw, pitch, "launch_smash")) {
                launched = true;
                launchTick = runtime.tick();
                runtime.setMovementOverride(1, 0, true, true, false);
                runtime.lockHotbar();
                runtime.setModuleState("LAUNCH");
            } else {
                runtime.setModuleState("LAUNCH_FAILED");
            }
            return;
        }

        // Airborne tracking / falling smash.
        if (runtime.hasMaterial(Material.MACE)
                && (bot.getFallDistance() > 1.5f || (launchTick >= 0 && runtime.tick() - launchTick > 3))
                && !runtime.isHolding(Material.MACE)) {
            runtime.swapToMaterial(Material.MACE);
        }
        runtime.lockHotbar();
        boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
        boolean landed = bot.isOnGround() && bot.getFallDistance() <= 0.05f;
        long elapsed = launchTick >= 0 ? runtime.tick() - launchTick : 0;
        if (landed && elapsed >= 4) {
            // Landing short: immediately drive back into approach instead of stalling.
            runtime.setMovementOverride(1, 0, true, false, false);
            runtime.setModuleState(dist > 3.5 ? "SHORT_APPROACH" : "LANDED");
            return;
        }
        // Force forward sprint-steering toward the predicted hitbox instead
        // of accepting the ONNX forward=0 air drift. Pitch at chest during the
        // ascent and feet during the descent so horizontal distance closes
        // before fallDistance drops.
        double leadTicks = SkillSupport.leadTicks(dist);
        org.bukkit.util.Vector enemyVel = target.getVelocity();
        Location predicted = target.getLocation().clone().add(
                enemyVel.getX() * leadTicks,
                descending ? 0.2 : target.getHeight() * 0.5,
                enemyVel.getZ() * leadTicks);
        runtime.setAimPoint(predicted);
        runtime.setMovementOverride(1, 0, true, false, false);
        if (bot.getFallDistance() > 1.5f && dist <= 3.2 && descending) {
            runtime.setModuleState("SMASH");
            runtime.queueAttack();
        } else if (!bot.isOnGround()) {
            runtime.setModuleState("WIND_BURST");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (!launched) {
            if (windThrowAttempted) {
                ctx.runtime().markSkillCooldown(id(), FAILED_ATTEMPT_COOLDOWN_TICKS);
                return true;
            }
            return ctx.tick() - startTick > 3;
        }
        long elapsed = ctx.tick() - launchTick;
        if (elapsed > 100) {
            return true;
        }
        // Finished once the launch arc has come back down. Landing close to
        // the opponent must also release the macro action so the selector can
        // re-plan (launch again with a remaining charge, CREATE_SPACE, etc.).
        return elapsed >= 4 && ctx.bot().isOnGround() && ctx.bot().getFallDistance() <= 0.05f;
    }

    @Override
    public int priorityHint() {
        return 50;
    }
}
