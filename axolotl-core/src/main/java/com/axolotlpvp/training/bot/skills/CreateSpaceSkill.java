package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Creates space from close-range grounded disadvantage: brief S-tap / turn
 * away + sprint-jump, or a Wind Charge reset when a charge is available.
 */
public final class CreateSpaceSkill implements CombatSkill {

    private static final double MIN_WIND_RESET_DIST = 1.0;

    private long startTick;
    private boolean windAttempted;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.CREATE_SPACE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        return ctx.dist() < 4.0 && (ctx.hasWindCharge() || ctx.hasPearl() || ctx.bot().isOnGround());
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        windAttempted = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        int strafe = (int) (((ctx.tick() / 4) % 2 == 0) ? 1 : -1);
        // S-tap back, sprint-jump away and strafe.
        runtime.setMovementOverride(-1, strafe, true, bot.isOnGround(), false);
        if (bot.isOnGround()) {
            runtime.requestJump();
            runtime.requestSprint();
        }
        if (!windAttempted && ctx.hasWindCharge()
                && bot.isOnGround() && !bot.isGliding()
                && bot.getFallDistance() <= 0.05f
                && ctx.dist() >= MIN_WIND_RESET_DIST
                && !runtime.isWindChargeOnCooldown()
                && !runtime.isNearArenaCeiling()
                && !runtime.isNearArenaCorner()) {
            float chance = runtime.tier().windChargeChance();
            if (runtime.random().nextFloat() <= chance * 0.5f) {
                // One Wind Charge attempt per CREATE_SPACE invocation; a
                // failed/blocked throw falls back to the jump without retry.
                windAttempted = true;
                if (runtime.swapToMaterial(Material.WIND_CHARGE)) {
                    Location chest = target.getLocation().clone()
                            .add(0.0, target.getHeight() * 0.5, 0.0);
                    float yaw = HybridCombatRuntime.aimToward(bot.getEyeLocation(), chest)[0];
                    float pitch = (float) HybridCombatRuntime.clamp(
                            runtime.tier().windChargePitchDegrees(), 75.0, 85.0);
                    if (runtime.throwWindCharge(yaw, pitch, "create_space")) {
                        runtime.lockHotbar();
                        runtime.setModuleState("WIND_RESET");
                        return;
                    }
                }
            }
        }
        runtime.setModuleState("S_TAP_JUMP");
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return ctx.tick() - startTick >= 8 || ctx.dist() > 4.0;
    }

    @Override
    public int priorityHint() {
        return 40;
    }
}
