package com.axolotlpvp.arena;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Arena template toggles and team spawns")
class ArenaTemplateTogglesTest {

    private ArenaTemplate template() {
        return new ArenaTemplate(
                1, "test", "Test Arena", new ArenaBounds(-20, 0, -20, 20, 30, 20),
                new ArenaTemplate.SpawnPoint(-15, 1, 0, -90, 0),
                new ArenaTemplate.SpawnPoint(15, 1, 0, 90, 0),
                new ArenaTemplate.SpawnPoint(0, 1, -15, 180, 0),
                new ArenaTemplate.SpawnPoint(0, 1, 15, 0, 0),
                new ArenaTemplate.SpawnPoint(0, 15, 0, 0, 45),
                new ArenaTemplate.SpawnPoint(0, 1, 0, 0, 0),
                false, false, true, false, true, true,
                64, 84, null, 0, true, true, true, List.of(), false, null,
                true, 600, 180, 60, 6.0, 2.0);
    }

    @Test
    @DisplayName("legacy constructors keep team C/D at A/B positions")
    void testLegacyDefaults() {
        ArenaTemplate legacy = new ArenaTemplate(
                2, "legacy", "Legacy", new ArenaBounds(-20, 0, -20, 20, 30, 20),
                new ArenaTemplate.SpawnPoint(-15, 1, 0, -90, 0),
                new ArenaTemplate.SpawnPoint(15, 1, 0, 90, 0),
                new ArenaTemplate.SpawnPoint(0, 15, 0, 0, 45),
                false, false, 64, 84, null);

        assertEquals(legacy.getRelativeSpawnA(), legacy.getRelativeSpawnC());
        assertEquals(legacy.getRelativeSpawnB(), legacy.getRelativeSpawnD());
        assertTrue(legacy.isAllowHunger());
        assertFalse(legacy.isAllowMobs());
        assertTrue(legacy.isNaturalRegeneration());
        assertTrue(legacy.isFallDamage());
    }

    @Test
    @DisplayName("with methods update toggles and dedicated spawns")
    void testWithMethods() {
        ArenaTemplate updated = template()
                .withAllowBuild(true)
                .withAllowBlockBreak(true)
                .withAllowHunger(false)
                .withAllowMobs(true)
                .withNaturalRegeneration(false)
                .withFallDamage(false)
                .withSpawnC(new ArenaTemplate.SpawnPoint(5, 2, 5, 45, 0))
                .withSpawnD(new ArenaTemplate.SpawnPoint(-5, 2, -5, -45, 0));

        assertTrue(updated.isAllowBuild());
        assertTrue(updated.isAllowBlockBreak());
        assertFalse(updated.isAllowHunger());
        assertTrue(updated.isAllowMobs());
        assertFalse(updated.isNaturalRegeneration());
        assertFalse(updated.isFallDamage());
        assertEquals(5.0, updated.getRelativeSpawnC().x());
        assertEquals(-5.0, updated.getRelativeSpawnD().x());
    }

    @Test
    @DisplayName("per-arena match and safe-zone settings update independently")
    void testMatchSettings() {
        ArenaTemplate updated = template()
                .withSafeZoneEnabled(false)
                .withMatchDurationSeconds(900)
                .withBorderShrinkDelaySeconds(120)
                .withBorderShrinkDurationSeconds(45)
                .withBorderMinimumRadius(10.0)
                .withBorderDamagePerSecond(4.0);

        assertFalse(updated.isSafeZoneEnabled());
        assertEquals(900, updated.getMatchDurationSeconds());
        assertEquals(120, updated.getBorderShrinkDelaySeconds());
        assertEquals(45, updated.getBorderShrinkDurationSeconds());
        assertEquals(10.0, updated.getBorderMinimumRadius());
        assertEquals(4.0, updated.getBorderDamagePerSecond());
        // Unrelated fields survive the copy.
        assertTrue(updated.isAllowHunger());
        assertEquals("test", updated.getId());
    }
}
