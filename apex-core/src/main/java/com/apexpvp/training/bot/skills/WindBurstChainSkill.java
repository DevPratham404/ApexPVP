package com.apexpvp.training.bot.skills;

import com.apexpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * After a falling Mace hit launches the bot with Wind Burst, keep the aim
 * locked horizontally onto the target and line up the next falling smash.
 */
public final class WindBurstChainSkill implements CombatSkill {

    private long startTick;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.WIND_BURST_CHAIN;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        long sinceSmash = runtime.tick() - runtime.lastMaceSmashTick();
        return sinceSmash >= 0 && sinceSmash <= 45
                && (!ctx.bot().isOnGround() || ctx.bot().getFallDistance() > 0.2f)
                && ctx.dist() <= 7.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        if (runtime.hasMaterial(Material.MACE) && !runtime.isHolding(Material.MACE)) {
            runtime.swapToMaterial(Material.MACE);
        }
        runtime.lockHotbar();
        runtime.setAimPoint(target.getLocation().clone()
                .add(0.0, target.getHeight() * 0.5, 0.0));
        int forward = dist > 1.1 ? 1 : 0;
        runtime.setMovementOverride(forward, 0, true, bot.isOnGround() && dist <= 3.2, false);
        boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
        if (bot.getFallDistance() > 1.5f && dist <= 3.2 && descending) {
            runtime.setModuleState("CHAIN_SMASH");
            runtime.queueAttack();
        } else {
            runtime.setModuleState("TRACK");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (ctx.tick() - startTick > 80) {
            return true;
        }
        return ctx.bot().isOnGround() && ctx.bot().getFallDistance() <= 0.05f
                && ctx.tick() - startTick > 6;
    }

    @Override
    public int priorityHint() {
        return 55;
    }
}
