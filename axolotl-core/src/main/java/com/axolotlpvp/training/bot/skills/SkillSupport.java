package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Shared placement/aim/movement helpers for the 18 extended macro skills. */
final class SkillSupport {

    private static final int[][] SUPPORT_OFFSETS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    private SkillSupport() {
    }

    static void aimChest(@NotNull HybridCombatRuntime runtime, @NotNull Player target) {
        runtime.setAimPoint(target.getLocation().clone()
                .add(0.0, target.getHeight() * 0.5, 0.0));
    }

    static void aimWithLead(@NotNull HybridCombatRuntime runtime,
                            @NotNull Player target,
                            double leadTicks,
                            double verticalLead) {
        Vector velocity = target.getVelocity();
        Location point = target.getLocation().clone()
                .add(velocity.getX() * leadTicks,
                        target.getHeight() * 0.5 + verticalLead + velocity.getY() * leadTicks,
                        velocity.getZ() * leadTicks);
        runtime.setAimPoint(point);
    }

    static double leadTicks(double dist) {
        return Math.max(0.0, dist) * 0.55;
    }

    static boolean isReplaceable(@NotNull Block block) {
        return block.isEmpty() || block.isLiquid() || block.isReplaceable();
    }

    static boolean hasSolidNeighbor(@NotNull Block block, @Nullable Player ignoreA, @Nullable Player ignoreB) {
        org.bukkit.block.BlockFace[] faces = {
                org.bukkit.block.BlockFace.DOWN, org.bukkit.block.BlockFace.UP,
                org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.WEST, org.bukkit.block.BlockFace.EAST
        };
        for (org.bukkit.block.BlockFace face : faces) {
            Block rel = block.getRelative(face);
            if (!isReplaceable(rel)) {
                return true;
            }
        }
        return false;
    }

    static boolean intersects(@NotNull Block block, @Nullable Player player) {
        if (player == null) {
            return false;
        }
        Location loc = player.getLocation();
        return block.getX() == loc.getBlockX() && block.getZ() == loc.getBlockZ()
                && (block.getY() == loc.getBlockY() || block.getY() == loc.getBlockY() + 1);
    }

    /** Nearest reachable replaceable block around the target for obsidian/rail/anchor/web. */
    @Nullable
    static Block findPlacementBlock(@NotNull HybridCombatRuntime runtime,
                                    @NotNull Player bot,
                                    @NotNull Player target) {
        World world = target.getWorld();
        if (world == null) {
            return null;
        }
        Location tLoc = target.getLocation();
        int tx = tLoc.getBlockX();
        int ty = tLoc.getBlockY();
        int tz = tLoc.getBlockZ();
        Block best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dy = 0; dy >= -1; dy--) {
            for (int[] offset : SUPPORT_OFFSETS) {
                Block candidate = world.getBlockAt(tx + offset[0], ty + dy, tz + offset[1]);
                if (!isReplaceable(candidate)) {
                    continue;
                }
                if (!candidate.getRelative(0, -1, 0).getType().isSolid()) {
                    continue;
                }
                if (intersects(candidate, bot) || intersects(candidate, target)) {
                    continue;
                }
                Location center = candidate.getLocation().add(0.5, 0.5, 0.5);
                if (bot.getEyeLocation().distanceSquared(center) > 4.75 * 4.75) {
                    continue;
                }
                if (!hasSolidNeighbor(candidate, bot, target)) {
                    continue;
                }
                double d = bot.getLocation().distanceSquared(center);
                if (d < bestDist) {
                    bestDist = d;
                    best = candidate;
                }
            }
        }
        return best;
    }

    /** Existing nearby obsidian / crying obsidian / bedrock support block. */
    @Nullable
    static Block findExistingCrystalBase(@NotNull Player bot, @NotNull Player target) {
        World world = target.getWorld();
        if (world == null) {
            return null;
        }
        Location tLoc = target.getLocation();
        int tx = tLoc.getBlockX();
        int ty = tLoc.getBlockY();
        int tz = tLoc.getBlockZ();
        Block best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    Block candidate = world.getBlockAt(tx + dx, ty + dy, tz + dz);
                    if (!HybridCombatRuntime.isCrystalBase(candidate.getType())) {
                        continue;
                    }
                    Block above = candidate.getRelative(0, 1, 0);
                    if (!above.isEmpty() && !above.isLiquid()) {
                        continue;
                    }
                    Location center = candidate.getLocation().add(0.5, 1.0, 0.5);
                    if (bot.getEyeLocation().distanceSquared(center) > 5.0 * 5.0) {
                        continue;
                    }
                    double d = bot.getLocation().distanceSquared(center);
                    if (d < bestDist) {
                        bestDist = d;
                        best = candidate;
                    }
                }
            }
        }
        return best;
    }

    /** Block at/near the opponent's feet or chase path where a web/lava trap can be placed. */
    @Nullable
    static Block findTrapBlock(@NotNull HybridCombatRuntime runtime,
                               @NotNull Player bot,
                               @NotNull Player target) {
        World world = target.getWorld();
        if (world == null) {
            return null;
        }
        Location tLoc = target.getLocation();
        Vector vel = target.getVelocity();
        int tx = tLoc.getBlockX();
        int ty = tLoc.getBlockY();
        int tz = tLoc.getBlockZ();
        int leadX = (int) Math.round(vel.getX() * 6.0);
        int leadZ = (int) Math.round(vel.getZ() * 6.0);
        int[][] candidates = {
                {leadX, 0, leadZ}, {leadX, -1, leadZ},
                {0, 0, 0}, {0, -1, 0},
                {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
                {1, -1, 0}, {-1, -1, 0}, {0, -1, 1}, {0, -1, -1},
                {2, 0, 0}, {-2, 0, 0}, {0, 0, 2}, {0, 0, -2}
        };
        for (int[] c : candidates) {
            Block block = world.getBlockAt(tx + c[0], ty + c[1], tz + c[2]);
            if (!isReplaceable(block) || block.isLiquid()) {
                continue;
            }
            if (intersects(block, bot) || intersects(block, target)) {
                continue;
            }
            if (!hasSolidNeighbor(block, bot, target)) {
                continue;
            }
            Location center = block.getLocation().add(0.5, 0.5, 0.5);
            if (bot.getEyeLocation().distanceSquared(center) <= 4.75 * 4.75) {
                return block;
            }
        }
        return null;
    }

    /** Finds a cover filler cell between the bot and an explosive device. */
    @Nullable
    static Block findCoverBlock(@NotNull Player bot, @NotNull Location device) {
        World world = bot.getWorld();
        if (world == null) {
            return null;
        }
        Location bLoc = bot.getLocation();
        double dx = device.getX() - bLoc.getX();
        double dz = device.getZ() - bLoc.getZ();
        double len = Math.hypot(dx, dz);
        if (len < 1.5) {
            return null;
        }
        double step = Math.min(1.5, len * 0.45);
        for (int dy = 0; dy <= 1; dy++) {
            int bx = (int) Math.floor(bLoc.getX() + dx / len * step);
            int by = bLoc.getBlockY() + dy;
            int bz = (int) Math.floor(bLoc.getZ() + dz / len * step);
            Block block = world.getBlockAt(bx, by, bz);
            if (!isReplaceable(block)) {
                continue;
            }
            if (intersects(block, bot)) {
                continue;
            }
            if (!hasSolidNeighbor(block, bot, null)) {
                continue;
            }
            Location center = block.getLocation().add(0.5, 0.5, 0.5);
            if (bot.getEyeLocation().distanceSquared(center) <= 4.75 * 4.75) {
                return block;
            }
        }
        return null;
    }

    @Nullable
    static Material fillerBlock(@NotNull BotContext ctx) {
        if (ctx.hasMaterial(Material.COBBLESTONE)) return Material.COBBLESTONE;
        if (ctx.hasMaterial(Material.OBSIDIAN)) return Material.OBSIDIAN;
        if (ctx.hasMaterial(Material.STONE)) return Material.STONE;
        if (ctx.hasMaterial(Material.DIRT)) return Material.DIRT;
        if (ctx.hasMaterial(Material.NETHERRACK)) return Material.NETHERRACK;
        return null;
    }

    @Nullable
    static EnderCrystal findCrystalNear(@NotNull Location location) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        for (Entity entity : world.getNearbyEntities(location, 1.3, 1.8, 1.3)) {
            if (entity instanceof EnderCrystal crystal && crystal.isValid()) {
                return crystal;
            }
        }
        return null;
    }

    static boolean selfDamageNonLethal(@NotNull Player bot, double distanceToDevice) {
        double estimated = Math.max(0.0, 1.0 - distanceToDevice / 12.0) * 20.0;
        return distanceToDevice >= 2.6 && bot.getHealth() - estimated > 1.5;
    }

    /** Moves/keeps the bot at a safe distance from an explosive device. */
    static void backstep(@NotNull HybridCombatRuntime runtime,
                         @NotNull Player bot,
                         @NotNull Location device) {
        double deviceDist = bot.getLocation().distance(device);
        int forward = deviceDist < 3.4 ? -1 : 0;
        runtime.setMovementOverride(forward, 0, true, false, false);
    }

    static void raiseShield(@NotNull HybridCombatRuntime runtime, @NotNull BotContext ctx) {
        if (!ctx.hasShield()) {
            return;
        }
        if (!runtime.startUsingOffHand()) {
            return;
        }
        runtime.lockHotbar();
    }

    static boolean isTrappedInWebOrLava(@NotNull BotContext ctx) {
        Player bot = ctx.bot();
        Location loc = bot.getLocation();
        World world = loc.getWorld();
        if (world != null) {
            Material feet = world.getBlockAt(loc).getType();
            Material body = world.getBlockAt(loc.clone().add(0, 1, 0)).getType();
            if (HybridCombatRuntime.isWaterClearableHazard(feet)
                    || HybridCombatRuntime.isWaterClearableHazard(body)) {
                return true;
            }
        }
        float[] obs = ctx.observation();
        return obs != null && obs.length > 54 && obs[54] > 0.5f;
    }
}
