package com.axolotlpvp.migration;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-time, idempotent migration from the legacy ApexPvP installation layout
 * to the AxolotlPvP layout.
 *
 * <p>The legacy folder, database file and world are never deleted or
 * overwritten when a destination already exists. Every step is best-effort and
 * aborts safely (keeping the legacy setting) if data would otherwise be lost.</p>
 */
public final class LegacyMigration {

    public static final String LEGACY_DATA_FOLDER = "ApexPvP";
    public static final String LEGACY_SQLITE_FILE = "apex_pvp.db";
    public static final String LEGACY_WORLD_NAME = "apex_arenas";
    public static final String LEGACY_WORLD_GUARD_FOLDER = "apex_arenas";

    private LegacyMigration() {
    }

    /**
     * Moves {@code plugins/ApexPvP} to {@code plugins/AxolotlPvP} before the new
     * plugin saves any default resource. A same-filesystem directory rename is
     * atomic and avoids duplicating large training-data directories. If the new
     * folder already has content, only missing files are copied.
     */
    public static void migrateDataFolder(@NotNull JavaPlugin plugin) {
        File newDir = plugin.getDataFolder();
        File parent = newDir.getParentFile();
        if (parent == null) {
            return;
        }
        File oldDir = new File(parent, LEGACY_DATA_FOLDER);
        if (!oldDir.isDirectory()) {
            return;
        }

        try {
            if (!newDir.exists()) {
                moveDirectory(oldDir.toPath(), newDir.toPath());
                plugin.getLogger().info("Migrated legacy data folder plugins/"
                        + LEGACY_DATA_FOLDER + " -> plugins/" + newDir.getName() + ".");
                return;
            }

            if (isEmptyDirectory(newDir)) {
                Files.delete(newDir.toPath());
                moveDirectory(oldDir.toPath(), newDir.toPath());
                plugin.getLogger().info("Migrated legacy data folder plugins/"
                        + LEGACY_DATA_FOLDER + " -> plugins/" + newDir.getName() + ".");
                return;
            }

            int copied = copyMissing(oldDir.toPath(), newDir.toPath());
            if (copied > 0) {
                plugin.getLogger().info("Merged " + copied + " missing legacy file(s) from plugins/"
                        + LEGACY_DATA_FOLDER + " into plugins/" + newDir.getName() + ".");
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to migrate legacy data folder plugins/"
                    + LEGACY_DATA_FOLDER + " to plugins/" + newDir.getName(), e);
        }
    }

    /**
     * Migrates legacy default storage/world settings after the configuration has
     * been copied or created. Custom settings are left untouched.
     */
    public static void migrateConfig(@NotNull JavaPlugin plugin) {
        FileConfiguration config = plugin.getConfig();
        File dataFolder = plugin.getDataFolder();
        File configFile = new File(dataFolder, "config.yml");
        boolean configChanged = false;

        String sqliteFile = config.getString("storage.sqlite.file", "axolotl_pvp.db");
        if (LEGACY_SQLITE_FILE.equals(sqliteFile)) {
            if (migrateSqliteFile(plugin, dataFolder)) {
                if (rewriteConfigValue(configFile, "file", LEGACY_SQLITE_FILE, "axolotl_pvp.db")) {
                    configChanged = true;
                }
            }
        }

        // Comments and header branding in an existing config are cosmetic only.
        if (replaceBrandInFile(configFile, false)) {
            configChanged = true;
        }

        // Only replace the untouched legacy default remote names; custom remote
        // database/user names are left exactly as configured.
        if (rewriteConfigValue(configFile, "database", "apexpvp", "axolotlpvp")) {
            configChanged = true;
        }
        if (rewriteConfigValue(configFile, "username", "apex_user", "axolotl_user")) {
            configChanged = true;
        }

        String worldName = config.getString("arenas.world-name", "axolotl_arenas");
        if (LEGACY_WORLD_NAME.equals(worldName)) {
            File worldContainer = resolveWorldContainer(plugin);
            if (migrateArenaWorld(plugin, worldContainer)) {
                if (rewriteConfigValue(configFile, "world-name", LEGACY_WORLD_NAME, "axolotl_arenas")) {
                    configChanged = true;
                }
            }
        }

        if (configChanged) {
            plugin.reloadConfig();
        }

        // Existing servers often have a custom prefix; keep its styling while
        // replacing the old brand token so players never see ApexPvP in chat.
        File messagesFile = new File(dataFolder, "messages.yml");
        if (messagesFile.isFile() && replaceBrandInFile(messagesFile, true)) {
            plugin.getLogger().info("Updated legacy brand text in messages.yml.");
        }

        // Header comments and permission hints in the remaining data files.
        cleanLegacyBrandAssets(plugin, dataFolder);
    }

    private static void cleanLegacyBrandAssets(@NotNull JavaPlugin plugin, @NotNull File dataFolder) {
        for (String name : List.of("kits.yml", "arenas.yml", "maps/README.txt")) {
            File file = new File(dataFolder, name);
            if (file.isFile() && replaceBrandInFile(file, true)) {
                plugin.getLogger().info("Updated legacy brand text in " + name + ".");
            }
        }
    }

    /**
     * Copies the legacy default SQLite database to the new default filename.
     * The legacy file is kept as a backup. Returns {@code false} only when a
     * copy was required and failed, so callers keep the legacy config value.
     */
    private static boolean migrateSqliteFile(@NotNull JavaPlugin plugin, @NotNull File dataFolder) {
        Path source = new File(dataFolder, LEGACY_SQLITE_FILE).toPath();
        Path target = new File(dataFolder, "axolotl_pvp.db").toPath();

        if (Files.isRegularFile(target)) {
            return true;
        }
        if (!Files.isRegularFile(source)) {
            // Fresh install with a legacy config: simply point config at the new default.
            return true;
        }

        try {
            Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
            Path sourceWal = source.resolveSibling(source.getFileName() + "-wal");
            if (Files.isRegularFile(sourceWal)) {
                Files.copy(sourceWal, target.resolveSibling(target.getFileName() + "-wal"),
                        StandardCopyOption.COPY_ATTRIBUTES);
            }
            plugin.getLogger().info("Migrated legacy SQLite database " + LEGACY_SQLITE_FILE
                    + " -> axolotl_pvp.db (legacy file kept as backup).");
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to copy legacy SQLite database "
                    + LEGACY_SQLITE_FILE + " to axolotl_pvp.db; keeping legacy database setting.", e);
            return false;
        }
    }

    /**
     * Moves the legacy arena world folder to its new name. Paper 26.3 stores
     * custom dimensions below {@code world/dimensions/minecraft/<name>}; older
     * flat layouts are also checked. Returns {@code false} only when a move was
     * attempted and failed, so callers keep the legacy world setting.
     */
    static boolean migrateArenaWorld(@NotNull JavaPlugin plugin, @NotNull File worldContainer) {
        Path root = worldContainer.toPath();
        Path legacy = findLegacyArenaWorld(root);
        if (legacy == null) {
            // No legacy world exists (fresh install, or already migrated previously).
            return true;
        }

        Path target = legacy.resolveSibling("axolotl_arenas");
        if (Files.exists(target)) {
            plugin.getLogger().info("Arena world migration skipped: " + target + " already exists (legacy world kept untouched).");
            return true;
        }

        try {
            Files.move(legacy, target);
            plugin.getLogger().info("Migrated legacy arena world " + legacy + " -> " + target + ".");
            migrateWorldGuardFolder(plugin);
            migrateCitizensNpcWorld(plugin);
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to move legacy arena world " + legacy
                    + " to " + target + "; keeping legacy world setting.", e);
            return false;
        }
    }

    @Nullable
    private static Path findLegacyArenaWorld(@NotNull Path root) {
        List<Path> candidates = List.of(
                root.resolve("world").resolve("dimensions").resolve("minecraft").resolve(LEGACY_WORLD_NAME),
                root.resolve("dimensions").resolve("minecraft").resolve(LEGACY_WORLD_NAME),
                root.resolve("world").resolve(LEGACY_WORLD_NAME),
                root.resolve(LEGACY_WORLD_NAME)
        );
        for (Path candidate : candidates) {
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    @NotNull
    private static File resolveWorldContainer(@NotNull JavaPlugin plugin) {
        try {
            File container = Bukkit.getWorldContainer();
            if (container != null) {
                return container;
            }
        } catch (Throwable ignored) {
            // Unit-test / non-server fallback.
        }
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir != null && pluginsDir.getParentFile() != null) {
            return pluginsDir.getParentFile();
        }
        return plugin.getDataFolder();
    }

    /**
     * Moves WorldGuard's per-world settings for the old arena world to the new
     * world name so no legacy-named world folder is left behind. Purely
     * best-effort: WorldGuard may not be installed.
     */
    private static void migrateWorldGuardFolder(@NotNull JavaPlugin plugin) {
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) {
            return;
        }
        Path oldWorldGuard = new File(pluginsDir, "WorldGuard/worlds/" + LEGACY_WORLD_GUARD_FOLDER).toPath();
        Path newWorldGuard = new File(pluginsDir, "WorldGuard/worlds/axolotl_arenas").toPath();
        if (!Files.isDirectory(oldWorldGuard) || Files.exists(newWorldGuard)) {
            return;
        }
        try {
            Path parent = newWorldGuard.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.move(oldWorldGuard, newWorldGuard);
            plugin.getLogger().info("Moved WorldGuard world settings for the migrated arena world.");
        } catch (IOException e) {
            plugin.getLogger().warning("Could not move WorldGuard world settings for the migrated arena world: " + e.getMessage());
        }
    }

    /**
     * Updates NPC locations saved by Citizens so NPCs that stood in the old
     * arena world resolve against the renamed world instead of failing.
     */
    private static void migrateCitizensNpcWorld(@NotNull JavaPlugin plugin) {
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) {
            return;
        }
        Path saves = new File(pluginsDir, "Citizens/saves.yml").toPath();
        if (!Files.isRegularFile(saves)) {
            return;
        }
        try {
            String text = Files.readString(saves, StandardCharsets.UTF_8);
            String updated = text
                    .replace("world: apex_arenas", "world: axolotl_arenas")
                    .replace("world: \"apex_arenas\"", "world: \"axolotl_arenas\"")
                    .replace("world: 'apex_arenas'", "world: 'axolotl_arenas'");
            if (!updated.equals(text)) {
                Files.writeString(saves, updated, StandardCharsets.UTF_8);
                plugin.getLogger().info("Updated legacy arena world references in Citizens/saves.yml.");
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not update Citizens NPC world references: " + e.getMessage());
        }
    }

    private static void moveDirectory(@NotNull Path source, @NotNull Path target) throws IOException {
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.move(source, target);
    }

    private static boolean isEmptyDirectory(@NotNull File directory) {
        String[] entries = directory.list();
        return entries != null && entries.length == 0;
    }

    private static int copyMissing(@NotNull Path source, @NotNull Path destination) throws IOException {
        final int[] copied = {0};
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path target = destination.resolve(source.relativize(dir));
                Files.createDirectories(target);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path target = destination.resolve(source.relativize(file));
                if (!Files.exists(target)) {
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.copy(file, target, StandardCopyOption.COPY_ATTRIBUTES);
                    copied[0]++;
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return copied[0];
    }

    /**
     * Rewrites a single YAML scalar value while preserving indentation, quote
     * style, inline comments and all surrounding comments. For example:
     * {@code file: "apex_pvp.db"} -> {@code file: "axolotl_pvp.db"}.
     */
    static boolean rewriteConfigValue(@NotNull File configFile,
                                      @NotNull String key,
                                      @NotNull String oldValue,
                                      @NotNull String newValue) {
        if (!configFile.isFile()) {
            return false;
        }
        try {
            String text = Files.readString(configFile.toPath(), StandardCharsets.UTF_8);
            Pattern pattern = Pattern.compile(
                    "(?m)^(\\s*" + Pattern.quote(key) + ":\\s*)([\"']?)" + Pattern.quote(oldValue) + "\\2(\\s*(?:#.*)?)$");
            Matcher matcher = pattern.matcher(text);
            if (!matcher.find()) {
                return false;
            }
            String updated = matcher.replaceFirst(Matcher.quoteReplacement(
                    matcher.group(1) + matcher.group(2) + newValue + matcher.group(2) + matcher.group(3)));
            if (updated.equals(text)) {
                return false;
            }
            Files.writeString(configFile.toPath(), updated, StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Replaces legacy brand tokens in a configuration file without touching
     * unrelated user values. When {@code includeLowercaseToken} is true the
     * lowercase permission/placeholder token is also renamed (messages only).
     */
    static boolean replaceBrandInFile(@NotNull File file, boolean includeLowercaseToken) {
        if (!file.isFile()) {
            return false;
        }
        try {
            String text = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            String updated = text
                    .replace("ApexPvP", "AxolotlPvP")
                    .replace("ApexPVP", "AxolotlPvP")
                    .replace("APEXPVP", "AXOLOTLPVP");
            if (includeLowercaseToken) {
                updated = updated.replace("apexpvp", "axolotlpvp");
            }
            if (updated.equals(text)) {
                return false;
            }
            Files.writeString(file.toPath(), updated, StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
