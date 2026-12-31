package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Detects an enemy thrown Ender Pearl, simulates its landing arc (gravity +
 * drag), counter-pearls or Wind Charge-resets depending on distance, and
 * pre-aims for the follow-up hit.
 */
public final class PearlCatchSkill implements CombatSkill {

    /** Ticks PEARL_CATCH stays masked after one attempt so counter-pearls cannot loop. */
    public static final int ATTEMPT_COOLDOWN_TICKS = 40;

    @Nullable
    private EnderPearl tracked;
    @Nullable
    private Location landing;
    private long startTick;
    private boolean acted;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.PEARL_CATCH;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (ctx.runtime().isSkillOnCooldown(id())) {
            return false;
        }
        if (!ctx.hasPearl() && !ctx.hasWindCharge()) {
            return false;
        }
        return findEnemyPearl(ctx) != null;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        tracked = findEnemyPearl(ctx);
        startTick = ctx.tick();
        acted = false;
        landing = tracked != null ? simulateLanding(tracked) : null;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        if (tracked == null || !tracked.isValid() || tracked.isDead()) {
            tracked = findEnemyPearl(ctx);
            landing = tracked != null ? simulateLanding(tracked) : null;
        }
        if (landing == null && tracked != null) {
            landing = simulateLanding(tracked);
        }
        Location predicted = landing != null ? landing : target.getLocation();
        // Pre-aim at the predicted follow-up location / target chest.
        runtime.setAimPoint(predicted.clone().add(0.0, 0.9, 0.0));

        Location botLoc = bot.getLocation();
        double landingDist = predicted.distance(botLoc);
        if (!acted) {
            acted = true;
            // One catch attempt per cooldown window; without this, two bots
            // counter-pearling each other ping-pong every couple of ticks and
            // drown out the rest of the mace selector.
            runtime.markSkillCooldown(id(), ATTEMPT_COOLDOWN_TICKS);
            if (landingDist < 3.5 && ctx.hasWindCharge()) {
                // Pearl is landing on top of us: reset with a downward launch.
                if (runtime.swapToMaterial(Material.WIND_CHARGE)) {
                    Location chest = target.getLocation().clone()
                            .add(0.0, target.getHeight() * 0.5, 0.0);
                    float yaw = HybridCombatRuntime.aimToward(bot.getEyeLocation(), chest)[0];
                    float pitch = (float) HybridCombatRuntime.clamp(
                            runtime.tier().windChargePitchDegrees(), 75.0, 85.0);
                    runtime.throwWindCharge(yaw, pitch, "pearl_catch");
                    runtime.setMovementOverride(-1, 0, true, true, false);
                    runtime.lockHotbar();
                    runtime.setModuleState("WIND_RESET");
                    return;
                }
            }
            if (ctx.hasPearl() && runtime.swapToMaterial(Material.ENDER_PEARL)) {
                // Counter-pearl toward the opponent's landing / follow-up point.
                Location aim = target.getLocation().clone()
                        .add(0.0, target.getHeight() * 0.5, 0.0);
                runtime.throwPearlAt(aim, HybridCombatRuntime.PearlIntent.PEARL_CATCH);
                runtime.lockHotbar();
                runtime.setModuleState("COUNTER_PEARL");
                return;
            }
        }
        // Pre-aim and drift toward the landing point with a short strafe.
        int forward = landingDist > 3.5 ? 1 : (landingDist < 1.5 ? -1 : 0);
        runtime.setMovementOverride(forward, runtime.tick() % 2 == 0 ? 1 : -1, true, false, false);
        runtime.setModuleState("PREAIM");
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return acted && ctx.tick() - startTick >= 2 || ctx.tick() - startTick > 20
                || (tracked != null && (!tracked.isValid() || tracked.isDead()));
    }

    @Override
    public int priorityHint() {
        return 70;
    }

    @Nullable
    private static EnderPearl findEnemyPearl(@NotNull BotContext ctx) {
        Player bot = ctx.bot();
        World world = bot.getWorld();
        if (world == null) {
            return null;
        }
        EnderPearl best = null;
        double bestDist = 24.0 * 24.0;
        for (Entity entity : bot.getNearbyEntities(24.0, 24.0, 24.0)) {
            if (!(entity instanceof EnderPearl pearl) || !pearl.isValid() || pearl.isDead()) {
                continue;
            }
            // PEARL_CATCH stays enabled only for an enemy pearl actively in the air.
            if (pearl.isOnGround()) {
                continue;
            }
            try {
                Entity shooter = pearl.getShooter() instanceof Entity e ? e : null;
                if (shooter != null && shooter.getUniqueId().equals(bot.getUniqueId())) {
                    continue;
                }
            } catch (Throwable ignored) {
                // Treat un-attributed pearls as hostile.
            }
            double d = pearl.getLocation().distanceSquared(bot.getLocation());
            if (d < bestDist) {
                bestDist = d;
                best = pearl;
            }
        }
        return best;
    }

    /**
     * Simple vanilla pearl trajectory (gravity 0.03, drag 0.99 per axis) until
     * the pearl hits a solid block or times out.
     */
    @NotNull
    static Location simulateLanding(@NotNull EnderPearl pearl) {
        Location loc = pearl.getLocation().clone();
        Vector velocity = pearl.getVelocity().clone();
        World world = loc.getWorld();
        for (int step = 0; step < 120; step++) {
            velocity.setY(velocity.getY() - 0.03);
            velocity.multiply(0.99);
            loc.add(velocity);
            if (world != null) {
                Block block = world.getBlockAt(loc);
                if (!block.isPassable() || loc.getY() < world.getMinHeight()) {
                    return loc.subtract(velocity);
                }
            }
        }
        return loc;
    }
}
