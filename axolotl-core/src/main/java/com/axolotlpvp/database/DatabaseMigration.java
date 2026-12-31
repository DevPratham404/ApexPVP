package com.axolotlpvp.database;

import org.jetbrains.annotations.NotNull;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;

/**
 * Renames legacy {@code apex_*} database tables to their {@code axolotl_*}
 * names before the current schema is created. Renaming (rather than copying)
 * keeps primary keys, foreign-key relationships, indexes and all existing rows
 * intact on SQLite, MySQL/MariaDB and PostgreSQL.
 */
public final class DatabaseMigration {

    /** Ordered parent-first so foreign-key references are updated consistently. */
    private static final Map<String, String> LEGACY_TABLE_RENAMES = createRenameMap();

    private DatabaseMigration() {
    }

    private static Map<String, String> createRenameMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("apex_players", "axolotl_players");
        map.put("apex_player_stats", "axolotl_player_stats");
        map.put("apex_player_kit_layouts", "axolotl_player_kit_layouts");
        map.put("apex_player_armor_trims", "axolotl_player_armor_trims");
        map.put("apex_player_custom_kits", "axolotl_player_custom_kits");
        map.put("apex_match_history", "axolotl_match_history");
        return Collections.unmodifiableMap(map);
    }

    /**
     * @return a read-only view of the legacy-to-current table name mapping
     */
    @NotNull
    public static Map<String, String> legacyTableRenames() {
        return LEGACY_TABLE_RENAMES;
    }

    /**
     * Renames every legacy table that exists when its current-name counterpart
     * does not. If both tables exist, the legacy table is left untouched and a
     * warning is logged so no data is overwritten or silently dropped.
     *
     * @return number of tables renamed
     */
    public static int migrateLegacyTables(@NotNull Connection connection,
                                          @NotNull DatabaseType type,
                                          @NotNull Logger logger) throws SQLException {
        Set<String> existingTables = existingTables(connection);
        int migrated = 0;

        try (Statement statement = connection.createStatement()) {
            for (Map.Entry<String, String> rename : LEGACY_TABLE_RENAMES.entrySet()) {
                String legacy = rename.getKey();
                String current = rename.getValue();
                boolean hasLegacy = existingTables.contains(legacy.toLowerCase(Locale.ROOT));
                boolean hasCurrent = existingTables.contains(current.toLowerCase(Locale.ROOT));

                if (!hasLegacy) {
                    continue;
                }
                if (hasCurrent) {
                    logger.warning("Database migration: both '" + legacy + "' and '" + current
                            + "' exist. The legacy table was left untouched; merge or remove it manually.");
                    continue;
                }

                statement.execute(renameSql(type, legacy, current));
                migrated++;
                logger.info("Migrated legacy database table " + legacy + " -> " + current + ".");
            }
        }
        return migrated;
    }

    @NotNull
    static String renameSql(@NotNull DatabaseType type, @NotNull String legacy, @NotNull String current) {
        return switch (type) {
            case MYSQL, MARIADB -> "RENAME TABLE `" + legacy + "` TO `" + current + "`";
            case POSTGRESQL, SQLITE -> "ALTER TABLE " + legacy + " RENAME TO " + current;
        };
    }

    @NotNull
    private static Set<String> existingTables(@NotNull Connection connection) throws SQLException {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet tables = metaData.getTables(null, null, "%", new String[]{"TABLE"})) {
            while (tables.next()) {
                String name = tables.getString("TABLE_NAME");
                if (name != null && !name.isBlank()) {
                    names.add(name);
                }
            }
        }
        return names;
    }
}
