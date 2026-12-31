package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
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
        boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
        boolean landed = bot.isOnGround() && bot.getFallDistance() <= 0.05f;
        double leadTicks = SkillSupport.leadTicks(dist);
        org.bukkit.util.Vector enemyVel = target.getVelocity();
        Location predicted = target.getLocation().clone().add(
                enemyVel.getX() * leadTicks,
                descending ? 0.2 : target.getHeight() * 0.5,
                enemyVel.getZ() * leadTicks);
        runtime.setAimPoint(predicted);
        if (landed) {
            runtime.setMovementOverride(dist > 1.2 ? 1 : 0, 0, true, false, false);
            runtime.setModuleState(dist > 3.5 ? "SHORT_APPROACH" : "LANDED");
            return;
        }
        // Force forward sprint-steering toward the predicted hitbox while
        // airborne so the chain keeps closing into Mace reach.
        runtime.setMovementOverride(1, 0, true, false, false);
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
