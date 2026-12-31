package com.axolotlpvp.migration;

import com.axolotlpvp.database.DatabaseMigration;
import com.axolotlpvp.database.DatabaseType;
import com.axolotlpvp.database.schema.DatabaseSchema;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("Legacy ApexPvP -> AxolotlPvP migration")
class LegacyMigrationTest {

    private static final Logger LOGGER = Logger.getAnonymousLogger();

    @Test
    @DisplayName("Moves the legacy data folder atomically and stays idempotent")
    void movesLegacyDataFolder(@TempDir Path tempDir) throws Exception {
        Path plugins = tempDir.resolve("plugins");
        Path legacy = plugins.resolve("ApexPvP");
        Files.createDirectories(legacy.resolve("schematics"));
        Files.writeString(legacy.resolve("arenas.yml"), "templates: {}\n");
        Files.writeString(legacy.resolve("schematics").resolve("forest.schem"), "schematic-data");
        Files.writeString(legacy.resolve("training.csv"), "row");

        JavaPlugin plugin = mock(JavaPlugin.class);
        Path newFolder = plugins.resolve("AxolotlPvP");
        when(plugin.getDataFolder()).thenReturn(newFolder.toFile());
        when(plugin.getLogger()).thenReturn(LOGGER);

        LegacyMigration.migrateDataFolder(plugin);

        assertFalse(Files.exists(legacy), "Legacy folder should be moved, not duplicated");
        assertEquals("templates: {}\n", Files.readString(newFolder.resolve("arenas.yml")));
        assertEquals("schematic-data", Files.readString(newFolder.resolve("schematics/forest.schem")));
        assertTrue(Files.exists(newFolder.resolve("training.csv")));

        // A second call must be a harmless no-op.
        LegacyMigration.migrateDataFolder(plugin);
        assertTrue(Files.exists(newFolder.resolve("schematics/forest.schem")));
    }

    @Test
    @DisplayName("Migrates default config, SQLite file, messages prefix and arena world")
    void migratesConfigStorageMessagesAndWorld(@TempDir Path tempDir) throws Exception {
        Path plugins = tempDir.resolve("plugins");
        Path dataFolder = plugins.resolve("AxolotlPvP");
        Files.createDirectories(dataFolder);

        Path configFile = dataFolder.resolve("config.yml");
        Files.writeString(configFile, """
                # ==============================================================================
                #                       ApexPvP Configuration (Paper 26.3)
                # ==============================================================================
                storage:
                  type: "SQLITE"
                  sqlite:
                    file: "apex_pvp.db"
                  remote:
                    database: "apexpvp"
                    username: "apex_user"
                arenas:
                  world-name: "apex_arenas" # legacy default
                training-recorder:
                  enabled: false
                """);

        byte[] dbBytes = "legacy-sqlite-bytes".getBytes();
        Files.write(dataFolder.resolve("apex_pvp.db"), dbBytes);
        Files.writeString(dataFolder.resolve("messages.yml"),
                "prefix: \"<gradient:#00FFAA:#00AAFF><bold>ApexPvP</bold></gradient> <dark_gray>»</dark_gray> <gray>\"\n");

        Path legacyWorld = tempDir.resolve("world/dimensions/minecraft/apex_arenas");
        Files.createDirectories(legacyWorld.resolve("region"));
        Files.writeString(legacyWorld.resolve("region/r.0.0.mca"), "region-data");

        Files.createDirectories(dataFolder.resolve("maps"));
        Files.writeString(dataFolder.resolve("kits.yml"),
                "# ApexPvP Kits Configuration\n# admin permission: apexpvp.kit.admin\n");
        Files.writeString(dataFolder.resolve("arenas.yml"), "# ApexPvP Arena Templates Configuration\n");
        Files.writeString(dataFolder.resolve("maps/README.txt"), "=== ApexPvP Maps & Schematics Directory ===\n");

        Path legacyWorldGuard = plugins.resolve("WorldGuard/worlds/apex_arenas");
        Files.createDirectories(legacyWorldGuard);
        Files.writeString(legacyWorldGuard.resolve("config.yml"), "regions: {}\n");
        Path citizensSaves = plugins.resolve("Citizens/saves.yml");
        Files.createDirectories(citizensSaves.getParent());
        Files.writeString(citizensSaves, """
                npc:
                  '1':
                    traits:
                      location:
                        world: apex_arenas
                        x: 10.0
                """);

        AtomicReference<FileConfiguration> currentConfig =
                new AtomicReference<>(YamlConfiguration.loadConfiguration(configFile.toFile()));
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(LOGGER);
        when(plugin.getConfig()).thenAnswer(invocation -> currentConfig.get());
        doAnswer(invocation -> {
            currentConfig.set(YamlConfiguration.loadConfiguration(configFile.toFile()));
            return null;
        }).when(plugin).reloadConfig();

        LegacyMigration.migrateConfig(plugin);

        String updatedConfig = Files.readString(configFile);
        assertTrue(updatedConfig.contains("#                       AxolotlPvP Configuration"));
        assertTrue(updatedConfig.contains("file: \"axolotl_pvp.db\""));
        assertTrue(updatedConfig.contains("world-name: \"axolotl_arenas\" # legacy default"),
                "Inline comments and quote style must be preserved");
        assertTrue(updatedConfig.contains("database: \"axolotlpvp\""),
                "Untouched legacy default remote database name should be updated");
        assertTrue(updatedConfig.contains("username: \"axolotl_user\""),
                "Untouched legacy default remote username should be updated");

        assertEquals("axolotl_pvp.db", currentConfig.get().getString("storage.sqlite.file"));
        assertEquals("axolotl_arenas", currentConfig.get().getString("arenas.world-name"));

        assertArrayEquals(dbBytes, Files.readAllBytes(dataFolder.resolve("axolotl_pvp.db")));
        assertArrayEquals(dbBytes, Files.readAllBytes(dataFolder.resolve("apex_pvp.db")),
                "Legacy SQLite file must stay as a backup");

        String messages = Files.readString(dataFolder.resolve("messages.yml"));
        assertTrue(messages.contains("<bold>AxolotlPvP</bold>"));
        assertFalse(messages.contains("ApexPvP"));

        assertFalse(Files.exists(legacyWorld), "Legacy arena world should be moved to the new name");
        Path newWorld = tempDir.resolve("world/dimensions/minecraft/axolotl_arenas");
        assertEquals("region-data", Files.readString(newWorld.resolve("region/r.0.0.mca")));

        String kits = Files.readString(dataFolder.resolve("kits.yml"));
        assertTrue(kits.contains("# AxolotlPvP Kits Configuration"));
        assertTrue(kits.contains("axolotlpvp.kit.admin"));
        assertFalse(kits.contains("Apex"));
        assertFalse(kits.contains("apexpvp"));
        assertFalse(Files.readString(dataFolder.resolve("arenas.yml")).contains("Apex"));
        assertFalse(Files.readString(dataFolder.resolve("maps/README.txt")).contains("Apex"));

        assertFalse(Files.exists(legacyWorldGuard), "Legacy WorldGuard world folder should be moved");
        assertTrue(Files.exists(plugins.resolve("WorldGuard/worlds/axolotl_arenas/config.yml")));

        String citizens = Files.readString(citizensSaves);
        assertTrue(citizens.contains("world: axolotl_arenas"));
        assertFalse(citizens.contains("apex_arenas"));

        // Idempotent second run must not overwrite migrated data or config.
        Files.writeString(dataFolder.resolve("messages.yml"), "prefix: \"custom\"\n");
        LegacyMigration.migrateConfig(plugin);
        assertEquals("prefix: \"custom\"\n", Files.readString(dataFolder.resolve("messages.yml")));
        assertTrue(Files.readString(configFile).contains("file: \"axolotl_pvp.db\""));
    }

    @Test
    @DisplayName("Renames legacy SQLite tables in place, preserving rows and foreign keys")
    void renamesLegacySqliteTables(@TempDir Path tempDir) throws Exception {
        Path db = tempDir.resolve("migrated.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + db);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE apex_players (
                        uuid VARCHAR(36) PRIMARY KEY,
                        username VARCHAR(16) NOT NULL,
                        current_rank VARCHAR(32) NOT NULL DEFAULT 'COPPER_1',
                        elo INT NOT NULL DEFAULT 800,
                        coins REAL NOT NULL DEFAULT 0.0,
                        current_streak INT DEFAULT 0,
                        best_streak INT DEFAULT 0,
                        loss_streak INT DEFAULT 0,
                        worst_loss_streak INT DEFAULT 0,
                        allow_duel_requests BOOLEAN DEFAULT 1,
                        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                        last_seen TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                    )""");
            statement.execute("""
                    CREATE TABLE apex_player_stats (
                        uuid VARCHAR(36) NOT NULL,
                        kit_id VARCHAR(32) NOT NULL,
                        wins INT NOT NULL DEFAULT 0,
                        losses INT NOT NULL DEFAULT 0,
                        kills INT NOT NULL DEFAULT 0,
                        deaths INT NOT NULL DEFAULT 0,
                        PRIMARY KEY (uuid, kit_id),
                        FOREIGN KEY (uuid) REFERENCES apex_players(uuid) ON DELETE CASCADE
                    )""");
            statement.execute("INSERT INTO apex_players (uuid, username, elo) VALUES ('uuid-1', 'Tester', 1234)");
            statement.execute("INSERT INTO apex_player_stats (uuid, kit_id, wins) VALUES ('uuid-1', 'nodebuff', 7)");

            int migrated = DatabaseMigration.migrateLegacyTables(connection, DatabaseType.SQLITE, LOGGER);
            assertEquals(2, migrated);

            try (ResultSet rs = statement.executeQuery("SELECT username, elo FROM axolotl_players WHERE uuid = 'uuid-1'")) {
                assertTrue(rs.next());
                assertEquals("Tester", rs.getString("username"));
                assertEquals(1234, rs.getInt("elo"));
            }
            try (ResultSet rs = statement.executeQuery("SELECT wins FROM axolotl_player_stats WHERE uuid = 'uuid-1'")) {
                assertTrue(rs.next());
                assertEquals(7, rs.getInt("wins"));
            }
            try (ResultSet rs = statement.executeQuery("PRAGMA foreign_key_list(axolotl_player_stats)")) {
                assertTrue(rs.next());
                assertEquals("axolotl_players", rs.getString("table"),
                        "SQLite should retarget foreign keys to the renamed parent table");
            }

            // Current DDL must be able to complete the schema after migration.
            List<String> ddl = DatabaseSchema.getInitStatements(DatabaseType.SQLITE);
            for (String sql : ddl) {
                statement.execute(sql);
            }

            assertEquals(0, DatabaseMigration.migrateLegacyTables(connection, DatabaseType.SQLITE, LOGGER),
                    "Second migration run must be a no-op");
        }
    }
}
