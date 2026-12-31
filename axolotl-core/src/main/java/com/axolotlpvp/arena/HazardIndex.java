package com.axolotlpvp.arena;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small per-arena index of block hazards used by the Crystal/Cart/UHC training radar.
 *
 * <p>The index is built once from the arena bounds and kept in sync by
 * {@code BlockTrackerListener} as players place, break, or detonate blocks. This
 * avoids a 17x17x17 block scan per player per tick.</p>
 */
public final class HazardIndex {

    /** Above this volume the one-time scan is skipped (placed-block updates still work). */
    private static final long MAX_SCAN_VOLUME = 2_000_000L;

    public static final byte KIND_COBWEB = 1;
    public static final byte KIND_LAVA = 2;

    private final World world;
    private volatile ArenaBounds bounds;
    private final Map<BlockPos, Byte> hazards = new ConcurrentHashMap<>();
    private volatile boolean valid;

    public HazardIndex(@Nullable World world, @Nullable ArenaBounds bounds) {
        this.world = world;
        this.bounds = bounds;
    }

    public void setBounds(@Nullable ArenaBounds newBounds) {
        this.bounds = newBounds;
        this.valid = false;
        this.hazards.clear();
    }

    public void invalidate() {
        this.valid = false;
    }

    /**
     * Rebuilds the index by scanning the arena bounds. Runs on the server thread.
     */
    public synchronized void rebuild() {
        hazards.clear();
        World w = world;
        ArenaBounds b = bounds;
        if (w == null || b == null) {
            valid = true;
            return;
        }
        if (b.getVolume() > MAX_SCAN_VOLUME) {
            // Very large custom maps: keep the index valid but empty. Placed blocks
            // are still tracked through BlockTrackerListener, which covers PvP play.
            valid = true;
            return;
        }
        for (int x = b.getMinX(); x <= b.getMaxX(); x++) {
            for (int z = b.getMinZ(); z <= b.getMaxZ(); z++) {
                for (int y = b.getMinY(); y <= b.getMaxY(); y++) {
                    byte kind = kindOf(w.getBlockAt(x, y, z).getType());
                    if (kind != 0) {
                        hazards.put(new BlockPos(x, y, z), kind);
                    }
                }
            }
        }
        valid = true;
    }

    private void ensureBuilt() {
        if (!valid) {
            rebuild();
        }
    }

    /**
     * Updates the index for a block that has just been placed or otherwise became a hazard.
     */
    public void addIfHazard(@NotNull Block block) {
        if (!valid) {
            return;
        }
        BlockPos pos = BlockPos.of(block);
        byte kind = kindOf(block.getType());
        if (kind != 0) {
            hazards.put(pos, kind);
        } else {
            hazards.remove(pos);
        }
    }

    public void remove(@NotNull BlockPos pos) {
        if (valid) {
            hazards.remove(pos);
        }
    }

    /**
     * Finds the nearest indexed cobweb or lava block within {@code radius} blocks.
     * The supplied result object is reused to avoid per-tick allocation.
     */
    public void findNearest(@NotNull Location origin, double radius, @NotNull Nearest out) {
        out.reset();
        ensureBuilt();
        if (hazards.isEmpty()) {
            return;
        }
        double best = radius * radius;
        double ox = origin.getX();
        double oy = origin.getY();
        double oz = origin.getZ();
        for (Map.Entry<BlockPos, Byte> entry : hazards.entrySet()) {
            BlockPos pos = entry.getKey();
            double cx = pos.x() + 0.5;
            double cy = pos.y() + 0.5;
            double cz = pos.z() + 0.5;
            double dx = cx - ox;
            double dy = cy - oy;
            double dz = cz - oz;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance < best) {
                best = distance;
                out.found = true;
                out.kind = entry.getValue();
                out.x = cx;
                out.y = cy;
                out.z = cz;
            }
        }
    }

    private static byte kindOf(@NotNull Material type) {
        if (type == Material.COBWEB) {
            return KIND_COBWEB;
        }
        if (type == Material.LAVA) {
            return KIND_LAVA;
        }
        return 0;
    }

    /**
     * Reusable nearest-hazard result holder.
     */
    public static final class Nearest {
        public boolean found;
        public byte kind;
        public double x;
        public double y;
        public double z;

        public void reset() {
            found = false;
            kind = 0;
            x = 0;
            y = 0;
            z = 0;
        }
    }
}
