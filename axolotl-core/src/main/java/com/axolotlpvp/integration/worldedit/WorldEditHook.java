package com.axolotlpvp.integration.worldedit;

import com.axolotlpvp.arena.ArenaBounds;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * Safe integration hook for FastAsyncWorldEdit (FAWE) and standard WorldEdit.
 * Uses lazy inner class loading to prevent NoClassDefFoundError when WorldEdit is absent.
 */
public class WorldEditHook {

    public static boolean isAvailable() {
        try {
            if (Bukkit.getServer() == null || Bukkit.getPluginManager() == null) {
                return false;
            }
            return Bukkit.getPluginManager().isPluginEnabled("FastAsyncWorldEdit")
                    || Bukkit.getPluginManager().isPluginEnabled("WorldEdit");
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    public static ArenaBounds getPlayerSelectionBounds(@NotNull Player player) {
        if (!isAvailable()) return null;
        try {
            return WorldEditAdapter.getPlayerSelectionBounds(player);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static ArenaBounds getSchematicBounds(@Nullable File file) {
        if (!isAvailable() || file == null || !file.exists()) return null;
        try {
            return WorldEditAdapter.getSchematicBounds(file);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean pasteSchematic(@NotNull File file,
                                         @NotNull World world,
                                         int centerX, int originY, int centerZ) {
        return pasteSchematic(file, world, centerX, originY, centerZ, 0);
    }

    public static boolean pasteSchematic(@NotNull File file,
                                         @NotNull World world,
                                         int centerX, int originY, int centerZ, int floorOffset) {
        if (!isAvailable() || !file.exists()) return false;
        try {
            return WorldEditAdapter.pasteSchematic(file, world, centerX, originY, centerZ, floorOffset);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Clears every block inside the given cuboid to air.
     *
     * <p>Used before pasting a schematic so that stale terrain from a previous
     * platform build (most notably the old bedrock sub-floor) cannot linger
     * underneath the imported map and ruin its appearance.</p>
     *
     * @return {@code true} when the region was cleared successfully.
     */
    public static boolean clearRegion(@NotNull World world,
                                      int minX, int minY, int minZ,
                                      int maxX, int maxY, int maxZ) {
        if (!isAvailable()) return false;
        try {
            return WorldEditAdapter.clearRegion(world, minX, minY, minZ, maxX, maxY, maxZ);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Copies a cuboid region from any world into a standalone schematic file.
     *
     * <p>Used by the arena creation wizard so an arena built in the lobby (or any
     * other world) is captured and pasted into its dedicated arena cell instead of
     * being replaced by the generic fallback platform.</p>
     *
     * @return {@code true} when the schematic was written successfully.
     */
    public static boolean saveRegionAsSchematic(@NotNull World world,
                                                int minX, int minY, int minZ,
                                                int maxX, int maxY, int maxZ,
                                                @NotNull File destination) {
        if (!isAvailable()) return false;
        try {
            return WorldEditAdapter.saveRegionAsSchematic(world, minX, minY, minZ,
                    maxX, maxY, maxZ, destination);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Inner adapter isolating WorldEdit/FAWE class references.
     * Only loaded into JVM if isAvailable() evaluates to true.
     */
    private static class WorldEditAdapter {

        @Nullable
        static ArenaBounds getPlayerSelectionBounds(@NotNull Player player) {
            org.bukkit.plugin.Plugin plugin = Bukkit.getPluginManager().getPlugin("WorldEdit");
            if (plugin == null) {
                plugin = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
            }
            if (!(plugin instanceof com.sk89q.worldedit.bukkit.WorldEditPlugin wep)) {
                return null;
            }

            com.sk89q.worldedit.LocalSession session = wep.getSession(player);
            if (session == null) return null;

            com.sk89q.worldedit.world.World weWorld = com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(player.getWorld());
            com.sk89q.worldedit.regions.Region region = session.getSelection(weWorld);
            if (region == null) return null;

            com.sk89q.worldedit.math.BlockVector3 min = region.getMinimumPoint();
            com.sk89q.worldedit.math.BlockVector3 max = region.getMaximumPoint();

            return new ArenaBounds(min.getBlockX(), min.getBlockY(), min.getBlockZ(),
                                   max.getBlockX(), max.getBlockY(), max.getBlockZ());
        }

        static boolean saveRegionAsSchematic(@NotNull World world,
                                             int minX, int minY, int minZ,
                                             int maxX, int maxY, int maxZ,
                                             @NotNull File destination) {
            try {
                com.sk89q.worldedit.world.World weWorld =
                        com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(world);
                com.sk89q.worldedit.math.BlockVector3 min = com.sk89q.worldedit.math.BlockVector3.at(
                        Math.min(minX, maxX), Math.min(minY, maxY), Math.min(minZ, maxZ));
                com.sk89q.worldedit.math.BlockVector3 max = com.sk89q.worldedit.math.BlockVector3.at(
                        Math.max(minX, maxX), Math.max(minY, maxY), Math.max(minZ, maxZ));
                com.sk89q.worldedit.regions.Region region =
                        new com.sk89q.worldedit.regions.CuboidRegion(min, max);

                com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard clipboard =
                        new com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard(region);
                clipboard.setOrigin(region.getMinimumPoint());

                try (com.sk89q.worldedit.EditSession editSession =
                             com.sk89q.worldedit.WorldEdit.getInstance().newEditSession(weWorld)) {
                    com.sk89q.worldedit.function.operation.Operations.complete(
                            new com.sk89q.worldedit.function.operation.ForwardExtentCopy(
                                    editSession, region, clipboard, region.getMinimumPoint()));
                }

                // Resolve the modern Sponge .schem format explicitly. Relying on
                // findByFile()/findByExtension() picks the discontinued legacy
                // .schematic writer under FAWE 2.x and is missing entirely in
                // WorldEdit 7.4+. "sponge" exists in WorldEdit; FAWE registers the
                // standard Sponge v3 writer as "sponge.3". Both can read Sponge v3.
                com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat format =
                        resolveSchematicFormat();
                if (format == null) {
                    return false;
                }

                File parent = destination.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    return false;
                }
                try (java.io.OutputStream out = new java.io.FileOutputStream(destination);
                     com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter writer =
                             format.getWriter(out)) {
                    writer.write(clipboard);
                }
                return true;
            } catch (Throwable failure) {
                Bukkit.getLogger().log(java.util.logging.Level.WARNING,
                        "[AxolotlPvP] Failed to save arena selection as schematic: " + destination, failure);
                return false;
            }
        }

        @Nullable
        private static com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat resolveSchematicFormat() {
            com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat format = null;
            for (String alias : new String[]{"sponge", "sponge.3", "sponge.2", "schem"}) {
                try {
                    format = com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats.findByAlias(alias);
                } catch (Throwable ignored) {
                    format = null;
                }
                if (format != null) {
                    String name = format.getName() == null ? "" : format.getName().toLowerCase(java.util.Locale.ROOT);
                    // Never select the discontinued legacy .schematic/MCEdit writer.
                    if (!name.contains("mcedit") && !name.contains("legacy")) {
                        return format;
                    }
                    format = null;
                }
            }
            return null;
        }

        @Nullable
        static ArenaBounds getSchematicBounds(@NotNull File file) {
            try {
                com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat format =
                        com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats.findByFile(file);
                if (format == null) return null;

                try (InputStream in = new FileInputStream(file);
                     com.sk89q.worldedit.extent.clipboard.io.ClipboardReader reader = format.getReader(in)) {
                    com.sk89q.worldedit.extent.clipboard.Clipboard clipboard = reader.read();
                    if (clipboard == null) return null;

                    com.sk89q.worldedit.regions.Region region = clipboard.getRegion();
                    int width = region.getWidth();
                    int height = region.getHeight();
                    int length = region.getLength();

                    int halfW = width / 2;
                    int halfL = length / 2;
                    return new ArenaBounds(-halfW, 0, -halfL, halfW, Math.max(30, height), halfL);
                }
            } catch (Throwable ignored) {
                return null;
            }
        }

        static boolean pasteSchematic(@NotNull File file,
                                      @NotNull World world,
                                      int centerX, int originY, int centerZ, int floorOffset) {
            try {
                com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat format =
                        com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats.findByFile(file);
                if (format == null) return false;

                try (InputStream in = new FileInputStream(file);
                     com.sk89q.worldedit.extent.clipboard.io.ClipboardReader reader = format.getReader(in)) {
                    com.sk89q.worldedit.extent.clipboard.Clipboard clipboard = reader.read();
                    if (clipboard == null) return false;

                    com.sk89q.worldedit.world.World weWorld = com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(world);
                    try (com.sk89q.worldedit.EditSession editSession =
                                 com.sk89q.worldedit.WorldEdit.getInstance().newEditSession(weWorld)) {
                        int targetMinX = centerX - clipboard.getDimensions().getX() / 2;
                        int targetMinY = originY - floorOffset;
                        int targetMinZ = centerZ - clipboard.getDimensions().getZ() / 2;

                        int toX = targetMinX + (clipboard.getOrigin().getX() - clipboard.getMinimumPoint().getX());
                        int toY = targetMinY + (clipboard.getOrigin().getY() - clipboard.getMinimumPoint().getY());
                        int toZ = targetMinZ + (clipboard.getOrigin().getZ() - clipboard.getMinimumPoint().getZ());

                        com.sk89q.worldedit.function.operation.Operation operation =
                                new com.sk89q.worldedit.session.ClipboardHolder(clipboard)
                                        .createPaste(editSession)
                                        .to(com.sk89q.worldedit.math.BlockVector3.at(toX, toY, toZ))
                                        .ignoreAirBlocks(false)
                                        .build();
                        com.sk89q.worldedit.function.operation.Operations.complete(operation);
                        return true;
                    }
                }
            } catch (Throwable ignored) {
                return false;
            }
        }

        static boolean clearRegion(@NotNull World world,
                                   int minX, int minY, int minZ,
                                   int maxX, int maxY, int maxZ) {
            try {
                com.sk89q.worldedit.world.World weWorld = com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(world);
                com.sk89q.worldedit.math.BlockVector3 a = com.sk89q.worldedit.math.BlockVector3.at(
                        Math.min(minX, maxX), Math.min(minY, maxY), Math.min(minZ, maxZ));
                com.sk89q.worldedit.math.BlockVector3 b = com.sk89q.worldedit.math.BlockVector3.at(
                        Math.max(minX, maxX), Math.max(minY, maxY), Math.max(minZ, maxZ));
                com.sk89q.worldedit.regions.Region region = new com.sk89q.worldedit.regions.CuboidRegion(a, b);
                try (com.sk89q.worldedit.EditSession editSession =
                             com.sk89q.worldedit.WorldEdit.getInstance().newEditSession(weWorld)) {
                    editSession.setBlocks(region,
                            com.sk89q.worldedit.world.block.BlockTypes.AIR.getDefaultState());
                    return true;
                }
            } catch (Throwable ignored) {
                return false;
            }
        }
    }
}
