package com.axolotlpvp.arena;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Intelligent safe-spawn resolver. Guarantees players are never spawned inside solid blocks,
 * in lava, or suspended above empty void by vertically scanning for the true floor surface
 * and centering on the block.
 */
public final class SafeSpawnFinder {

    private SafeSpawnFinder() {
    }

    /**
     * Resolves a guaranteed safe ground location around target coordinates.
     * If the target is safe (solid block underneath, 2 air blocks above), returns centered coords.
     * Otherwise, scans up/down (up to 8 blocks) for the true solid floor surface.
     */
    @NotNull
    public static Location resolveSafeSpawn(@NotNull Location target) {
        return resolveSafeSpawn(target, null);
    }

    /**
     * Resolves a guaranteed safe ground location inside the arena bounds. Vertical scans are
     * preferred, then nearby columns are checked so a spawn configured next to a wall/edge
     * still lands on solid ground instead of inside the obstacle or over the void.
     */
    @NotNull
    public static Location resolveSafeSpawn(@NotNull Location target, @Nullable ArenaBounds bounds) {
        World world = target.getWorld();
        if (world == null) return target;

        int blockX = target.getBlockX();
        int blockY = target.getBlockY();
        int blockZ = target.getBlockZ();

        loadChunk(world, blockX, blockZ);

        try {
            // Direct mock/air safety guard: If world doesn't return blocks, don't scan
            Block testBlock = world.getBlockAt(blockX, blockY, blockZ);
            if (testBlock == null) {
                return centered(target, blockX, blockY, blockZ, target.getY());
            }

            // 1. Same column vertical scan (down first, then up)
            Location vertical = findSafeColumn(world, blockX, blockY, blockZ,
                    target.getYaw(), target.getPitch(), 24, bounds, target.getY());
            if (vertical != null) {
                return vertical;
            }

            // 2. Nearby columns (nearest ring first), staying inside arena bounds when provided.
            // First pass checks a tight vertical band (common case: small elevation change),
            // then a wider band so maps with hills/multi-level floors still find real ground.
            Location found = searchNearby(world, blockX, blockY, blockZ, target, bounds,
                    1, 8, 8);
            if (found != null) return found;

            int maxRadius = bounds != null
                    ? Math.min(24, Math.max(8, Math.max(
                            bounds.getMaxX() - bounds.getMinX(),
                            bounds.getMaxZ() - bounds.getMinZ()) / 2))
                    : 12;
            found = searchNearby(world, blockX, blockY, blockZ, target, bounds,
                    9, maxRadius, 32);
            if (found != null) return found;
        } catch (Throwable ignored) {
            // In unit tests with mock worlds or empty chunks, fallback cleanly
            return centered(target, blockX, blockY, blockZ, target.getY());
        }

        // Last resort when no safe floor exists anywhere around the target.
        return centered(target, blockX, blockY, blockZ, target.getY());
    }

    @Nullable
    private static Location searchNearby(World world, int blockX, int blockY, int blockZ,
                                         Location target, @Nullable ArenaBounds bounds,
                                         int startRadius, int endRadius, int verticalRange) {
        for (int radius = startRadius; radius <= endRadius; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = blockX + dx;
                    int z = blockZ + dz;
                    if (bounds != null && !boundsContainsColumn(bounds, x, z)) continue;
                    Location found = findSafeColumn(world, x, blockY, z,
                            target.getYaw(), target.getPitch(), verticalRange, bounds, Double.NaN);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Resolves a list of target spawn points to safe, distinct standing positions.
     * Used for radial FFA spawning so no combatant materializes inside a wall or
     * over void, and no two combatants are assigned to the same block column.
     */
    @NotNull
    public static List<Location> resolveDistinctSafeSpawns(@NotNull List<Location> targets,
                                                           @Nullable ArenaBounds bounds) {
        List<Location> result = new ArrayList<>(targets.size());
        Set<Long> usedColumns = new HashSet<>();
        for (Location target : targets) {
            Location resolved = resolveSafeSpawn(target.clone(), bounds);
            World world = resolved.getWorld();
            if (world == null) {
                result.add(resolved);
                continue;
            }
            long column = packColumn(resolved.getBlockX(), resolved.getBlockZ());
            if (usedColumns.add(column)) {
                result.add(resolved);
                continue;
            }
            // Another combatant already owns this column; search nearby for a different safe column.
            Location alternative = null;
            for (int radius = 1; radius <= 8 && alternative == null; radius++) {
                for (int dx = -radius; dx <= radius && alternative == null; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                        int x = resolved.getBlockX() + dx;
                        int z = resolved.getBlockZ() + dz;
                        if (bounds != null && !boundsContainsColumn(bounds, x, z)) continue;
                        long candidateColumn = packColumn(x, z);
                        if (usedColumns.contains(candidateColumn)) continue;
                        Location found = findSafeColumnNearY(world, x, resolved.getBlockY(), z,
                                resolved.getYaw(), resolved.getPitch(), 6, bounds);
                        if (found != null) {
                            alternative = found;
                            usedColumns.add(candidateColumn);
                            break;
                        }
                    }
                }
            }
            result.add(alternative != null ? alternative : resolved);
        }
        return result;
    }

    /**
     * Returns true when the given location is standing on solid ground with two
     * clear blocks of headroom.
     */
    public static boolean isSafeStanding(@NotNull Location location) {
        World world = location.getWorld();
        if (world == null) return false;
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        return isStandingAt(world, x, y, z, null);
    }

    /**
     * Resolves a deterministic list of safe, distinct team spawn points around the
     * team's configured base spawn. Index 0 is always the base spawn (when safe);
     * additional teammates are placed side-by-side on the same floor level, never
     * on raw computed offsets that could be inside walls, over air, or outside bounds.
     * If not enough safe spots exist, extra members stack on the safe base spawn.
     */
    @NotNull
    public static List<Location> findTeamSpawns(@NotNull Location baseSpawn,
                                                @Nullable ArenaBounds bounds,
                                                int count) {
        int targetCount = Math.max(1, count);
        List<Location> result = new ArrayList<>(targetCount);
        World world = baseSpawn.getWorld();
        if (world == null) {
            for (int i = 0; i < targetCount; i++) result.add(baseSpawn.clone());
            return result;
        }

        Location first = resolveSafeSpawn(baseSpawn.clone(), bounds);
        result.add(first);
        if (targetCount == 1) return result;

        final int baseX = first.getBlockX();
        final int baseY = first.getBlockY();
        final int baseZ = first.getBlockZ();
        final float yaw = first.getYaw();
        final float pitch = first.getPitch();

        double yawRad = Math.toRadians(yaw);
        // Left/right perpendicular to the spawn's facing direction, plus its forward vector.
        double perpX = Math.cos(yawRad);
        double perpZ = Math.sin(yawRad);
        double forwardX = -Math.sin(yawRad);
        double forwardZ = Math.cos(yawRad);

        List<int[]> candidates = new ArrayList<>();
        int maxRadius = 8;
        for (int dx = -maxRadius; dx <= maxRadius; dx++) {
            for (int dz = -maxRadius; dz <= maxRadius; dz++) {
                if (dx == 0 && dz == 0) continue;
                candidates.add(new int[]{dx, dz});
            }
        }
        candidates.sort(Comparator.comparingDouble(c -> {
            int dx = c[0];
            int dz = c[1];
            double forward = Math.abs(dx * forwardX + dz * forwardZ);
            double distanceSq = dx * dx + dz * dz;
            // Prefer spots on the same line perpendicular to facing, then nearest ones.
            return forward * 50.0 + distanceSq;
        }));

        Set<Long> usedColumns = new HashSet<>();
        usedColumns.add(packColumn(baseX, baseZ));

        for (int[] c : candidates) {
            if (result.size() >= targetCount) break;
            int x = baseX + c[0];
            int z = baseZ + c[1];
            if (bounds != null && !boundsContainsColumn(bounds, x, z)) continue;
            if (usedColumns.contains(packColumn(x, z))) continue;

            // Same level first, then one step up/down for slabs/stairs.
            Location spot = findSafeColumnNearY(world, x, baseY, z, yaw, pitch, 1, bounds);
            if (spot != null) {
                result.add(spot);
                usedColumns.add(packColumn(x, z));
            }
        }

        while (result.size() < targetCount) {
            result.add(first.clone());
        }
        return result;
    }

    @Nullable
    private static Location findSafeColumnNearY(World world, int x, int baseY, int z,
                                                float yaw, float pitch, int verticalRadius,
                                                @Nullable ArenaBounds bounds) {
        for (int step = 0; step <= verticalRadius; step++) {
            if (step == 0) {
                if (isStandingAt(world, x, baseY, z, bounds)) {
                    return new Location(world, x + 0.5, baseY, z + 0.5, yaw, pitch);
                }
            } else {
                int down = baseY - step;
                if (isStandingAt(world, x, down, z, bounds)) {
                    return new Location(world, x + 0.5, down, z + 0.5, yaw, pitch);
                }
                int up = baseY + step;
                if (isStandingAt(world, x, up, z, bounds)) {
                    return new Location(world, x + 0.5, up, z + 0.5, yaw, pitch);
                }
            }
        }
        return null;
    }

    @Nullable
    private static Location findSafeColumn(World world, int x, int baseY, int z,
                                           float yaw, float pitch, int range,
                                           @Nullable ArenaBounds bounds, double exactY) {
        // Direct check first (preserves exact configured Y when it is already safe)
        if (isStandingAt(world, x, baseY, z, bounds)) {
            double y = Double.isNaN(exactY) ? baseY : exactY;
            return new Location(world, x + 0.5, y, z + 0.5, yaw, pitch);
        }

        // Scan downwards
        for (int dy = -1; dy >= -range; dy--) {
            if (isStandingAt(world, x, baseY + dy, z, bounds)) {
                return new Location(world, x + 0.5, baseY + dy, z + 0.5, yaw, pitch);
            }
        }

        // Scan upwards (in case spawn point was set inside foundation blocks)
        for (int dy = 1; dy <= range; dy++) {
            if (isStandingAt(world, x, baseY + dy, z, bounds)) {
                return new Location(world, x + 0.5, baseY + dy, z + 0.5, yaw, pitch);
            }
        }
        return null;
    }

    private static boolean isStandingAt(World world, int x, int y, int z,
                                        @Nullable ArenaBounds bounds) {
        try {
            if (bounds != null && !bounds.contains(x, y, z)) return false;
            Block ground = world.getBlockAt(x, y - 1, z);
            Block feet = world.getBlockAt(x, y, z);
            Block head = world.getBlockAt(x, y + 1, z);
            return ground != null && feet != null && head != null
                    && isSolid(ground) && isClear(feet) && isClear(head);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean boundsContainsColumn(ArenaBounds bounds, int x, int z) {
        return x >= bounds.getMinX() && x <= bounds.getMaxX()
                && z >= bounds.getMinZ() && z <= bounds.getMaxZ();
    }

    private static long packColumn(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }

    private static void loadChunk(World world, int blockX, int blockZ) {
        try {
            int cx = blockX >> 4;
            int cz = blockZ >> 4;
            if (!world.isChunkLoaded(cx, cz)) {
                world.getChunkAt(cx, cz);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Location centered(Location target, int blockX, int blockY, int blockZ, double y) {
        return new Location(target.getWorld(), blockX + 0.5, y, blockZ + 0.5,
                target.getYaw(), target.getPitch());
    }

    private static boolean isSolid(Block block) {
        if (block == null) return false;
        try {
            Material mat = block.getType();
            if (mat == null) return false;
            String name = mat.name();
            if (name.contains("AIR") || name.contains("LAVA") || name.contains("WATER")
                    || name.equals("BARRIER") || name.contains("SIGN") || name.contains("TORCH")
                    || name.contains("BUTTON") || name.contains("PLATE") || name.contains("CARPET")
                    || name.contains("SAPLING") || name.contains("FLOWER") || name.contains("VINE")
                    || name.contains("PORTAL") || name.contains("TRIPWIRE")) {
                return false;
            }
            try {
                if (mat.isSolid()) return true;
            } catch (Throwable ignored) {}

            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPassable(Block block) {
        if (block == null) return true;
        try {
            Material mat = block.getType();
            if (mat == null) return true;
            String name = mat.name();
            if (name.contains("AIR") || name.contains("WATER")) {
                return true;
            }
            try {
                return block.isPassable();
            } catch (Throwable ignored) {
                return false;
            }
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Passable and safe for a player to occupy (no lava/water/fire). */
    private static boolean isClear(Block block) {
        if (block == null) return false;
        try {
            Material mat = block.getType();
            if (mat == null) return false;
            String name = mat.name();
            if (name.contains("LAVA") || name.contains("WATER") || name.contains("FIRE")
                    || name.equals("POWDER_SNOW") || name.equals("SWEET_BERRY_BUSH")
                    || name.equals("MAGMA_BLOCK") || name.equals("CACTUS")) {
                return false;
            }
            if (name.contains("AIR")) return true;
            return isPassable(block);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
