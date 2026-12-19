package com.apexpvp.training.bot.skills;

import com.apexpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Critical-HP defensive pearl escape: pitch away (yaw + 180, pitch -15),
 * throw the pearl, then hand off to RETREAT_HEAL.
 */
public final class SafePearlEscapeSkill implements CombatSkill {

    private long startTick;
    private boolean thrown;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.SAFE_PEARL_ESCAPE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.hasPearl()) {
            return false;
        }
        double hp = ctx.botHealth();
        double max = ctx.botMaxHealth();
        double critical = Math.min(6.0, max * 0.3);
        return hp <= critical && ctx.dist() < 4.5;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        thrown = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        if (!thrown) {
            if (runtime.swapToMaterial(Material.ENDER_PEARL)) {
                float awayYaw = bot.getLocation().getYaw() + 180.0f;
                if (runtime.throwPearlAlong(awayYaw, -15.0f)) {
                    thrown = true;
                }
            }
        }
        runtime.setMovementOverride(-1, 0, true, bot.isOnGround(), false);
        runtime.setModuleState("ESCAPE_PEARL");
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return thrown && ctx.tick() - startTick >= 1 || ctx.tick() - startTick > 5;
    }

    @Override
    public int priorityHint() {
        return 98;
    }
}
