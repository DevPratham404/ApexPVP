package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.HazardIndex;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Critical-HP defensive pearl escape: only at HP <= 9 with the opponent
 * pressuring inside 5 blocks and no defensive pearl in the last 100 ticks.
 * Aims away (yaw + 180, pitch -15..-25) into open, non-hazard arena space.
 */
public final class SafePearlEscapeSkill implements CombatSkill {

    private static final double[] YAW_OFFSETS = {
            0.0, 25.0, -25.0, 50.0, -50.0, 80.0, -80.0,
            110.0, -110.0, 150.0, -150.0
    };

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
        if (!ctx.runtime().canThrowDefensivePearl()) {
            return false;
        }
        if (ctx.botHealth() > 9.0) {
            return false;
        }
        return ctx.dist() < 5.0;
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
                float awayYaw = (float) HybridCombatRuntime.wrapDegrees(
                        bot.getLocation().getYaw() + 180.0);
                float escapeYaw = chooseOpenEscapeYaw(ctx, awayYaw);
                float escapePitch = -20.0f; // within the -15..-25 degree band
                if (runtime.throwPearlAlong(escapeYaw, escapePitch,
                        HybridCombatRuntime.PearlIntent.ESCAPE_LOW_HP)) {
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

    private static float chooseOpenEscapeYaw(@NotNull BotContext ctx, float awayYaw) {
        for (double offset : YAW_OFFSETS) {
            float yaw = (float) HybridCombatRuntime.wrapDegrees(awayYaw + offset);
            if (isOpenEscapePath(ctx, yaw)) {
                return yaw;
            }
        }
        return awayYaw;
    }

    private static boolean isOpenEscapePath(@NotNull BotContext ctx, float yaw) {
        try {
            Player bot = ctx.bot();
            Location loc = bot.getLocation();
            World world = loc.getWorld();
            if (world == null) {
                return true;
            }
            double rad = Math.toRadians(yaw);
            // Minecraft yaw: forward = (-sin(yaw), cos(yaw)).
            double dirX = -Math.sin(rad);
            double dirZ = Math.cos(rad);
            ArenaInstance arena = null;
            try {
                if (ctx.runtime().match() != null) {
                    arena = ctx.runtime().match().getArena();
                }
            } catch (Throwable ignored) {
            }
            HazardIndex.Nearest nearest = new HazardIndex.Nearest();
            for (double step : new double[]{1.5, 3.0, 4.5}) {
                double x = loc.getX() + dirX * step;
                double z = loc.getZ() + dirZ * step;
                double y = loc.getY();
                if (arena != null) {
                    ArenaBounds bounds = arena.getBounds();
                    if (bounds != null && (x < bounds.getMinX() + 0.3
                            || x > bounds.getMaxX() + 0.7
                            || z < bounds.getMinZ() + 0.3
                            || z > bounds.getMaxZ() + 0.7)) {
                        return false;
                    }
                    HazardIndex hazards = arena.getHazardIndex();
                    if (hazards != null) {
                        nearest.reset();
                        hazards.findNearest(new Location(world, x, y, z), 1.5, nearest);
                        if (nearest.found && nearest.kind == HazardIndex.KIND_LAVA) {
                            return false;
                        }
                    }
                }
                int bx = (int) Math.floor(x);
                int by = (int) Math.floor(y);
                int bz = (int) Math.floor(z);
                Block feet = world.getBlockAt(bx, by, bz);
                Block body = world.getBlockAt(bx, by + 1, bz);
                Material feetType = feet.getType();
                Material bodyType = body.getType();
                if (feetType == Material.LAVA || bodyType == Material.LAVA
                        || feetType == Material.COBWEB || bodyType == Material.COBWEB) {
                    return false;
                }
            }
            return true;
        } catch (Throwable ignored) {
            return true;
        }
    }
}
