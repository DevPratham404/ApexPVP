package com.axolotlpvp.database.schema;

import com.axolotlpvp.database.DatabaseType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Generates dialect-specific SQL DDL statements for AxolotlPvP tables.
 */
public final class DatabaseSchema {

    private DatabaseSchema() {
        // Utility
    }

    @NotNull
    public static List<String> getInitStatements(@NotNull DatabaseType type) {
        List<String> statements = new ArrayList<>();

        String doubleType = switch (type) {
            case POSTGRESQL -> "DOUBLE PRECISION";
            case SQLITE -> "REAL";
            case MYSQL, MARIADB -> "DOUBLE";
        };

        String timestampType = switch (type) {
            case POSTGRESQL -> "TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP";
            case SQLITE -> "TIMESTAMP DEFAULT CURRENT_TIMESTAMP";
            case MYSQL, MARIADB -> "TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP";
        };

        // 1. Core Player Profile Table
        statements.add("""
            CREATE TABLE IF NOT EXISTS axolotl_players (
                uuid VARCHAR(36) PRIMARY KEY,
                username VARCHAR(16) NOT NULL,
                current_rank VARCHAR(32) NOT NULL DEFAULT 'COPPER_1',
                elo INT NOT NULL DEFAULT 800,
                coins %s NOT NULL DEFAULT 0.0,
                current_streak INT NOT NULL DEFAULT 0,
                best_streak INT NOT NULL DEFAULT 0,
                loss_streak INT NOT NULL DEFAULT 0,
                worst_loss_streak INT NOT NULL DEFAULT 0,
                allow_duel_requests BOOLEAN NOT NULL DEFAULT 1,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                last_seen %s
            );
            """.formatted(doubleType, timestampType));

        // 2. Player Kit Statistics Table
        statements.add("""
            CREATE TABLE IF NOT EXISTS axolotl_player_stats (
                uuid VARCHAR(36) NOT NULL,
                kit_id VARCHAR(32) NOT NULL,
                wins INT NOT NULL DEFAULT 0,
                losses INT NOT NULL DEFAULT 0,
                kills INT NOT NULL DEFAULT 0,
                deaths INT NOT NULL DEFAULT 0,
                PRIMARY KEY (uuid, kit_id),
                FOREIGN KEY (uuid) REFERENCES axolotl_players(uuid) ON DELETE CASCADE
            );
            """);

        // 3. Custom Kit Hotbar Layouts Table
        statements.add("""
            CREATE TABLE IF NOT EXISTS axolotl_player_kit_layouts (
                uuid VARCHAR(36) NOT NULL,
                kit_id VARCHAR(32) NOT NULL,
                serialized_layout TEXT NOT NULL,
                updated_at %s,
                PRIMARY KEY (uuid, kit_id),
                FOREIGN KEY (uuid) REFERENCES axolotl_players(uuid) ON DELETE CASCADE
            );
            """.formatted(timestampType));

        // 3b. Per-player, per-kit Armor Trim Choices
        statements.add("""
            CREATE TABLE IF NOT EXISTS axolotl_player_armor_trims (
                uuid VARCHAR(36) NOT NULL,
                kit_id VARCHAR(32) NOT NULL,
                trim_value VARCHAR(64) NOT NULL,
                updated_at %s,
                PRIMARY KEY (uuid, kit_id),
                FOREIGN KEY (uuid) REFERENCES axolotl_players(uuid) ON DELETE CASCADE
            );
            """.formatted(timestampType));

        // 3c. Per-player Custom Kits (player-authored personal loadouts)
        statements.add("""
            CREATE TABLE IF NOT EXISTS axolotl_player_custom_kits (
                uuid VARCHAR(36) NOT NULL,
                kit_id VARCHAR(32) NOT NULL,
                display_name VARCHAR(64) NOT NULL,
                serialized_items TEXT NOT NULL,
                updated_at %s,
                PRIMARY KEY (uuid, kit_id),
                FOREIGN KEY (uuid) REFERENCES axolotl_players(uuid) ON DELETE CASCADE
            );
            """.formatted(timestampType));

        // 4. Match Audit History Table
        statements.add("""
            CREATE TABLE IF NOT EXISTS axolotl_match_history (
                match_id VARCHAR(36) PRIMARY KEY,
                mode VARCHAR(16) NOT NULL,
                kit_id VARCHAR(32) NOT NULL,
                arena_id VARCHAR(32) NOT NULL,
                winner_uuid VARCHAR(36) NOT NULL,
                loser_uuid VARCHAR(36) NOT NULL,
                elo_delta INT NOT NULL DEFAULT 0,
                stake_amount %s NOT NULL DEFAULT 0.0,
                duration_seconds INT NOT NULL,
                completed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            );
            """.formatted(doubleType));

        // Indexes for performance
        if (type != DatabaseType.SQLITE) {
            statements.add("CREATE INDEX IF NOT EXISTS idx_axolotl_players_elo ON axolotl_players(elo DESC);");
            statements.add("CREATE INDEX IF NOT EXISTS idx_axolotl_match_history_winner ON axolotl_match_history(winner_uuid);");
            statements.add("CREATE INDEX IF NOT EXISTS idx_axolotl_match_history_loser ON axolotl_match_history(loser_uuid);");
        } else {
            statements.add("CREATE INDEX IF NOT EXISTS idx_axolotl_players_elo ON axolotl_players(elo);");
            statements.add("CREATE INDEX IF NOT EXISTS idx_axolotl_match_history_winner ON axolotl_match_history(winner_uuid);");
            statements.add("CREATE INDEX IF NOT EXISTS idx_axolotl_match_history_loser ON axolotl_match_history(loser_uuid);");
        }

        return statements;
    }
}
