package com.axolotlpvp.arena;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Arena editing persistence")
class ArenaPersistenceTest {

    @TempDir
    Path tempDir;

    private ArenaManager manager(YamlConfiguration config) {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tempDir.toFile());
        when(plugin.getConfig()).thenReturn(config);
        return new ArenaManager(plugin);
    }

    private ArenaTemplate template() {
        return new ArenaTemplate(
                8, "glaciem", "Glaciem", new ArenaBounds(-30, 0, -30, 30, 40, 30),
                new ArenaTemplate.SpawnPoint(-18, 1, 0, -90, 0),
                new ArenaTemplate.SpawnPoint(18, 1, 0, 90, 0),
                new ArenaTemplate.SpawnPoint(0, 1, -18, 180, 0),
                new ArenaTemplate.SpawnPoint(0, 1, 18, 0, 0),
                new ArenaTemplate.SpawnPoint(0, 15, 0, 0, 45),
                new ArenaTemplate.SpawnPoint(0, 1, 0, 0, 0),
                true, true, true, false, true, true,
                64, 104, "glaciem.schem", 0,
                true, true, true, List.of("nodebuff", "gapple"), false, "PACKED_ICE",
                false, 900, 120, 45, 10.0, 4.0);
    }

    @Test
    @DisplayName("edited arena fields and former legacy ids survive a reload")
    void testEditsSurviveReload() throws Exception {
        ArenaManager manager = manager(new YamlConfiguration());
        ArenaTemplate edited = template();

        manager.saveTemplateToConfig(edited);

        File file = new File(tempDir.toFile(), "arenas.yml");
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        assertTrue(saved.isConfigurationSection("templates.glaciem"));

        Method load = ArenaManager.class.getDeclaredMethod("loadTemplates");
        load.setAccessible(true);
        load.invoke(manager);

        ArenaTemplate loaded = manager.getTemplate("glaciem");
        assertNotNull(loaded, "arena with a former legacy id must not be stripped on load");
        assertFalse(loaded.isSafeZoneEnabled());
        assertEquals(900, loaded.getMatchDurationSeconds());
        assertEquals(120, loaded.getBorderShrinkDelaySeconds());
        assertEquals(45, loaded.getBorderShrinkDurationSeconds());
        assertEquals(10.0, loaded.getBorderMinimumRadius());
        assertEquals(4.0, loaded.getBorderDamagePerSecond());
        assertEquals(List.of("nodebuff", "gapple"), loaded.getAllowedModes());
        assertEquals("PACKED_ICE", loaded.getIconMaterial());
        assertEquals("glaciem.schem", loaded.getSchematicFile());
    }

    @Test
    @DisplayName("template ids are monotonic and never reuse a legacy world cell")
    void testTemplateIdsNeverReuseLegacyCells() throws Exception {
        ArenaManager manager = manager(new YamlConfiguration());
        ArenaTemplate legacy = template();
        manager.saveTemplateToConfig(legacy);

        Method load = ArenaManager.class.getDeclaredMethod("loadTemplates");
        load.setAccessible(true);
        load.invoke(manager);

        int first = manager.getNextAvailableTemplateId();
        int second = manager.getNextAvailableTemplateId();
        assertTrue(first >= 64, "New template ids must skip legacy world cells, got " + first);
        assertEquals(first + 1, second);

        File file = new File(tempDir.toFile(), "arenas.yml");
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        assertEquals(second + 1, saved.getInt("next-template-id"),
                "The allocator counter must persist across restarts/reloads");
    }
}
