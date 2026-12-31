package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Spear/Trident lunge into a Mace finisher:
 * PREP_DASH -> GAP_CLOSE (optional Wind Charge pop) -> STUN_CHECK (Axe if
 * blocking) -> MACE_SWAP_HIT -> RESET. Respects food level for lunging.
 */
public final class SpearMaceSkill implements CombatSkill {

    private long startTick;
    private long chargeStartTick = -1;
    private long releasedTick = -1;
    private boolean windPopped;
    private boolean axeChecked;
    private boolean axeSwung;
    private boolean maceHit;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.SPEAR_MACE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        return ctx.hasSpearOrTridentAny() && ctx.hasMace()
                && ctx.bot().getFoodLevel() > 6
                && ctx.dist() <= 8.5;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        chargeStartTick = -1;
        releasedTick = -1;
        windPopped = false;
        axeChecked = false;
        axeSwung = false;
        maceHit = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        double dist = ctx.dist();
        SkillSupport.aimChest(runtime, ctx.target());

        if (releasedTick < 0) {
            Material spear = ctx.spearOrTrident();
            if (spear == null) {
                return;
            }
            if (chargeStartTick < 0) {
                if (runtime.swapToMaterial(spear)) {
                    runtime.startUsingMainHand();
                    chargeStartTick = ctx.tick();
                }
                runtime.setModuleState("PREP_DASH");
                runtime.setMovementOverride(dist > 2.4 ? 1 : 0, 0, true, false, false);
                return;
            }
            runtime.lockHotbar();
            runtime.setModuleState("PREP_DASH");
            runtime.setMovementOverride(dist > 2.0 ? 1 : 0, 0, true, false, false);
            int needed = runtime.tier().spearChargeTicks();
            if (ctx.tick() - chargeStartTick >= needed || dist <= 3.2) {
                runtime.queueReleaseActiveItem();
                releasedTick = ctx.tick();
            }
            return;
        }

        if (ctx.tick() - releasedTick <= 2) {
            runtime.setModuleState("PREP_DASH");
            runtime.setMovementOverride(dist > 2.0 ? 1 : 0, 0, true, false, false);
            return;
        }

        if (dist > 3.4 && ctx.hasWindCharge() && !windPopped && bot.isOnGround()) {
            if (runtime.swapToMaterial(Material.WIND_CHARGE)) {
                float yaw = HybridCombatRuntime.aimToward(bot.getEyeLocation(),
                        ctx.target().getLocation().clone().add(0.0, 1.0, 0.0))[0];
                float pitch = (float) HybridCombatRuntime.clamp(
                        runtime.tier().windChargePitchDegrees(), 75.0, 85.0);
                if (runtime.throwWindCharge(yaw, pitch, "spear_mace")) {
                    windPopped = true;
                    runtime.setMovementOverride(1, 0, true, true, false);
                    runtime.lockHotbar();
                    runtime.setModuleState("GAP_CLOSE");
                    return;
                }
            }
        }
        if (dist > 3.2) {
            runtime.setMovementOverride(1, 0, true, bot.isOnGround() && dist > 4.0, false);
            runtime.setModuleState("GAP_CLOSE");
            return;
        }

        if (!axeChecked) {
            axeChecked = true;
            if (ctx.targetBlocking() && ctx.hasAxe()) {
                if (runtime.swapToMaterial(type -> type.name().endsWith("_AXE"))) {
                    runtime.lockHotbar();
                    runtime.queueAttack();
                    runtime.setModuleState("STUN_CHECK");
                    return;
                }
            }
        }
        if (!axeSwung && ctx.targetBlocking() && ctx.hasAxe()) {
            if (!runtime.isHolding(type -> type.name().endsWith("_AXE"))) {
                runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
            }
            runtime.lockHotbar();
            runtime.setMovementOverride(dist > 1.2 ? 1 : 0, 0, true, false, false);
            runtime.queueAttack();
            runtime.setModuleState("STUN_CHECK");
            if (runtime.wasAttackExecutedLastTick()) {
                axeSwung = true;
            }
            return;
        }

        if (ctx.hasMace() && !runtime.isHolding(Material.MACE)) {
            runtime.swapToMaterial(Material.MACE);
        }
        runtime.lockHotbar();
        runtime.setMovementOverride(dist > 1.15 ? 1 : 0, 0, true, false, false);
        runtime.setModuleState("MACE_SWAP_HIT");
        if (dist <= 3.3 && (!bot.isOnGround() || bot.getFallDistance() > 0.2f)) {
            runtime.queueAttack();
            if (runtime.wasAttackExecutedLastTick()) {
                maceHit = true;
            }
        } else if (dist <= 3.2 && ctx.tick() - releasedTick > 6) {
            runtime.queueAttack();
            if (runtime.wasAttackExecutedLastTick()) {
                maceHit = true;
            }
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (maceHit && ctx.tick() > releasedTick + 3) {
            return true;
        }
        return ctx.tick() - startTick > 70 || ctx.dist() > 11.0;
    }

    @Override
    public int priorityHint() {
        return 57;
    }
}
