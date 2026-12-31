package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Elytra + Mace dive: TAKEOFF_BOOST -> DIVE_TRACK -> CHESTPLATE_SWAP_OR_HOLD
 * -> STUN_CHECK -> MACE_SMASH -> RESET, respecting arena ceiling bounds.
 */
public final class ElytraMaceSkill implements CombatSkill {

    /** Ticks ELYTRA_MACE stays masked after a dive ends (success or fail). */
    public static final int POST_ATTEMPT_COOLDOWN_TICKS = 80;
    private static final double MIN_GROUNDED_LAUNCH_DIST = 6.0;

    private long startTick;
    private long boostTick = -1;
    private boolean boosted;
    private boolean axeSwung;
    private boolean skipped;
    private boolean aborted;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.ELYTRA_MACE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.hasElytra() || !ctx.hasMace()) {
            return false;
        }
        if (!ctx.hasWindCharge() && !ctx.hasFireworkRocket()) {
            return false;
        }
        if (ctx.runtime().isSkillOnCooldown(id())) {
            return false;
        }
        double dist = ctx.dist();
        if (dist > 18.0) {
            return false;
        }
        // Only take off when there is real distance to close or the bot is
        // already airborne/gliding; grounded close-range spam is not allowed.
        boolean airborneTrigger = !ctx.bot().isOnGround() || ctx.bot().isGliding();
        if (!airborneTrigger && dist < MIN_GROUNDED_LAUNCH_DIST) {
            return false;
        }
        try {
            ArenaBounds bounds = ctx.runtime().match().getArena().getBounds();
            Location loc = ctx.bot().getLocation();
            if (loc.getY() > bounds.getMaxY() - 2.5
                    || loc.getX() < bounds.getMinX() || loc.getX() > bounds.getMaxX()
                    || loc.getZ() < bounds.getMinZ() || loc.getZ() > bounds.getMaxZ()) {
                return false;
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        boostTick = -1;
        boosted = false;
        axeSwung = false;
        aborted = false;
        skipped = ctx.runtime().random().nextFloat() > ctx.tier().advancedSkillChance();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        SkillSupport.aimWithLead(runtime, target, SkillSupport.leadTicks(dist), 0.2);
        if (skipped) {
            runtime.setModuleState("SKIP_LOW_TIER");
            return;
        }
        if (aborted) {
            runtime.setModuleState("ABORT_TAKEOFF");
            return;
        }

        boolean nearCeiling = runtime.isNearArenaCeiling();

        if (!boosted) {
            boolean hasFirework = ctx.hasFireworkRocket();
            boolean hasWind = ctx.hasWindCharge();
            // Preconditions are checked before touching the chest slot: a
            // failed tick-1 takeoff must leave the Chestplate equipped.
            if (nearCeiling || (!hasFirework && !hasWind)) {
                abortTakeoff(ctx, runtime, bot);
                return;
            }
            if (bot.isOnGround()) {
                if (ctx.tick() - startTick > 4) {
                    abortTakeoff(ctx, runtime, bot);
                    return;
                }
                if (hasWind && !hasFirework) {
                    // Grounded Wind Charge launch commits to the glide: equip
                    // the Elytra only now and allow at most one throw.
                    if (!runtime.isWearingElytra() && !runtime.equipElytra()) {
                        abortTakeoff(ctx, runtime, bot);
                        return;
                    }
                    if (runtime.swapToMaterial(Material.WIND_CHARGE)) {
                        float yaw = HybridCombatRuntime.aimToward(bot.getEyeLocation(),
                                target.getLocation().clone().add(0.0, 1.0, 0.0))[0];
                        float pitch = (float) HybridCombatRuntime.clamp(
                                runtime.tier().windChargePitchDegrees(), 75.0, 85.0);
                        if (runtime.throwWindCharge(yaw, pitch, "elytra_takeoff")) {
                            boosted = true;
                            boostTick = ctx.tick();
                            runtime.setMovementOverride(1, 0, true, true, false);
                            runtime.setModuleState("TAKEOFF_BOOST");
                            return;
                        }
                    }
                    abortTakeoff(ctx, runtime, bot);
                    return;
                }
                // Firework takeoff: jump while wearing Elytra, then boost once
                // actually gliding.
                if (!runtime.isWearingElytra() && !runtime.equipElytra()) {
                    abortTakeoff(ctx, runtime, bot);
                    return;
                }
                runtime.setMovementOverride(1, 0, true, true, false);
                runtime.requestJump();
                runtime.requestSprint();
                runtime.setModuleState("TAKEOFF_BOOST");
                return;
            }
            if (hasFirework && bot.isGliding()
                    && runtime.swapToMaterial(Material.FIREWORK_ROCKET)) {
                if (!runtime.isWearingElytra() && !runtime.equipElytra()) {
                    abortTakeoff(ctx, runtime, bot);
                    return;
                }
                if (runtime.useFireworkBoost()) {
                    boosted = true;
                    boostTick = ctx.tick();
                    runtime.setModuleState("TAKEOFF_BOOST");
                    return;
                }
            }
            if (ctx.tick() - startTick > 12) {
                abortTakeoff(ctx, runtime, bot);
                return;
            }
            runtime.setModuleState("TAKEOFF_BOOST");
            return;
        }

        runtime.setMovementOverride(dist > 1.5 ? 1 : 0, 0, true, false, false);
        runtime.setModuleState("DIVE_TRACK");

        if (!axeSwung && ctx.targetBlocking() && ctx.hasAxe() && dist <= 4.2
                && (bot.getFallDistance() > 0.5f || !bot.isOnGround())) {
            if (runtime.swapToMaterial(type -> type.name().endsWith("_AXE"))) {
                runtime.restoreBestChestplate(bot);
                runtime.lockHotbar();
                runtime.queueAttack();
                runtime.setModuleState("STUN_CHECK");
                if (runtime.wasAttackExecutedLastTick()) {
                    axeSwung = true;
                }
                return;
            }
        }

        if (ctx.hasMace() && !runtime.isHolding(Material.MACE)) {
            runtime.swapToMaterial(Material.MACE);
        }
        runtime.lockHotbar();
        boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
        if (descending) {
            // Restore protection as soon as the dive starts descending so the
            // bot never trades hits while still wearing an Elytra.
            runtime.restoreBestChestplate(bot);
        }
        if (dist <= 3.3 && bot.getFallDistance() > 1.2f && descending) {
            runtime.queueAttack();
            runtime.setModuleState("MACE_SMASH");
        } else if (bot.isOnGround()) {
            // Immediately restore the Chestplate on landing.
            runtime.restoreBestChestplate(bot);
            runtime.setModuleState(ctx.tick() - boostTick > 3
                    ? "CHESTPLATE_SWAP_OR_HOLD" : "LANDED");
        }
    }

    private void abortTakeoff(@NotNull BotContext ctx,
                              @NotNull HybridCombatRuntime runtime,
                              @NotNull Player bot) {
        aborted = true;
        runtime.restoreBestChestplate(bot);
        runtime.setModuleState("ABORT_TAKEOFF");
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        boolean done = skipped || aborted || ctx.tick() - startTick > 110
                || (boosted && ctx.tick() - boostTick > 4
                && ctx.bot().isOnGround() && ctx.bot().getFallDistance() <= 0.05f);
        if (done) {
            // Guaranteed exit/interrupt/landing chest protection.
            ctx.runtime().restoreBestChestplate(ctx.bot());
            ctx.runtime().markSkillCooldown(id(), POST_ATTEMPT_COOLDOWN_TICKS);
        }
        return done;
    }

    @Override
    public int priorityHint() {
        return 58;
    }
}
