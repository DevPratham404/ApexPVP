package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Neutral melee: Sword/Axe strafing, W-tapping, jump-crits and spacing.
 * Grounded Mace swings are suppressed whenever Wind Charges or a Sword/Axe
 * are available (see {@link SkillConditions#maceMeleeSuppressed}).
 */
public final class MeleeNeutralSkill implements CombatSkill {

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.MELEE_NEUTRAL;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (ctx.maceMeleeSuppressed()) {
            return false;
        }
        return ctx.dist() <= 4.5;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        double dist = ctx.dist();
        if (ctx.hasMace() && ctx.runtime().capabilities().mace()
                && !ctx.maceMeleeSuppressed() && !ctx.hasSword() && !ctx.hasAxe()) {
            if (!runtime.isHolding(Material.MACE)) {
                runtime.swapToMaterial(Material.MACE);
            }
            runtime.lockHotbar();
        } else if (ctx.hasSword() || ctx.hasAxe()) {
            runtime.swapToMeleeWeapon();
        }
        int strafe = (int) (((ctx.tick() / 8) % 2 == 0) ? 1 : -1);
        int forward = dist > 1.8 ? 1 : (dist < 1.15 ? -1 : 0);
        // W-tap: brief release/back-step every ~18 ticks while spacing.
        if (ctx.tick() % 18 == 0 || ctx.tick() % 18 == 1) {
            forward = -1;
        }
        boolean jumpCrit = bot.isOnGround() && ctx.tick() % 24 == 0 && dist <= 3.2;
        runtime.setMovementOverride(forward, strafe, forward > 0, jumpCrit, false);
        runtime.setModuleState("STRAFE");
        if (dist <= 3.2) {
            runtime.queueAttack();
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return false;
    }

    @Override
    public int priorityHint() {
        return 10;
    }
}
