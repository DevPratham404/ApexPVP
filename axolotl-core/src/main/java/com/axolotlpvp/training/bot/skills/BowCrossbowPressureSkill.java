package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Long-range Bow draw/release or Crossbow shot with horizontal + vertical
 * lead at &gt; 6 blocks; avoids close-range bow spam.
 */
public final class BowCrossbowPressureSkill implements CombatSkill {

    private long startTick;
    private long drawStartTick = -1;
    private boolean released;
    private long releaseTick = -1;
    private boolean crossbow;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.BOW_CROSSBOW_PRESSURE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.hasArrow()) {
            return false;
        }
        if (!ctx.hasBow() && !ctx.hasCrossbow()) {
            return false;
        }
        double dist = ctx.dist();
        return dist > 6.0 && dist <= 28.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        drawStartTick = -1;
        released = false;
        releaseTick = -1;
        crossbow = !ctx.hasBow() && ctx.hasCrossbow();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        double lead = runtime.tier().rangedLeadTicks(dist);
        double verticalLead = Math.min(1.8, dist * 0.045);
        SkillSupport.aimWithLead(runtime, target, lead, verticalLead);

        if (released) {
            runtime.setModuleState(crossbow ? "CROSSBOW_RELEASE" : "BOW_RELEASE");
            return;
        }

        Material weapon = crossbow ? Material.CROSSBOW : Material.BOW;
        if (!runtime.isHolding(weapon)) {
            if (!runtime.swapToMaterial(weapon)) {
                return;
            }
            runtime.startUsingMainHand();
            runtime.lockHotbar();
            drawStartTick = ctx.tick();
            runtime.setModuleState(crossbow ? "CROSSBOW_LOAD" : "BOW_DRAW");
            return;
        }
        runtime.lockHotbar();
        if (drawStartTick < 0) {
            runtime.startUsingMainHand();
            drawStartTick = ctx.tick();
        }
        runtime.setModuleState(crossbow ? "CROSSBOW_LOAD" : "BOW_DRAW");
        int needed = crossbow ? runtime.tier().crossbowLoadTicks() : runtime.tier().bowDrawTicks();
        if (ctx.tick() - drawStartTick >= needed || dist <= 6.0) {
            runtime.queueReleaseActiveItem();
            released = true;
            releaseTick = ctx.tick();
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (released) {
            return ctx.tick() - releaseTick >= 2;
        }
        if (ctx.dist() <= 6.0) {
            return true;
        }
        return ctx.tick() - startTick > 60 || ctx.dist() > 32.0;
    }

    @Override
    public int priorityHint() {
        return 42;
    }
}
