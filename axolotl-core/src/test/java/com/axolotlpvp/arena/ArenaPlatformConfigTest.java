package com.axolotlpvp.arena;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the configuration defaults that keep imported arena cells clean and
 * prevent a stale bedrock sub-floor from appearing under schematic maps.
 */
class ArenaPlatformConfigTest {

    private YamlConfiguration loadConfig() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("config.yml");
        assertNotNull(stream, "config.yml must exist in resources");
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("Imported arenas clear the cell before pasting by default")
    void testClearBeforePasteDefaultsOn() {
        YamlConfiguration config = loadConfig();
        assertTrue(config.getBoolean("arenas.default-platform.clear-before-paste", true),
                "clear-before-paste must default to true so stale platform blocks are removed");
    }

    @Test
    @DisplayName("Failed schematic paste does not fall back to the built-in platform by default")
    void testSchematicFallbackDefaultsOff() {
        YamlConfiguration config = loadConfig();
        assertFalse(config.getBoolean("arenas.schematic.fallback-to-default-platform", false),
                "a failed paste must not dump the bedrock platform on top of an imported map");
    }

    @Test
    @DisplayName("Bedrock foundation is configurable and defaults off for clean built-in platforms")
    void testBedrockFoundationConfigurable() {
        YamlConfiguration config = loadConfig();
        assertTrue(config.contains("arenas.default-platform.bedrock-foundation"),
                "bedrock-foundation key must be present");
        assertFalse(config.getBoolean("arenas.default-platform.bedrock-foundation", true),
                "bedrock-foundation must default off so fallback platforms do not show a bedrock slab");
    }
}
