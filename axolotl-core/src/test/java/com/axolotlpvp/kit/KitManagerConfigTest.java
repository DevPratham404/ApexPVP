package com.axolotlpvp.kit;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KitManagerConfigTest {

    private static YamlConfiguration defaultKits() {
        InputStream stream = KitManagerConfigTest.class.getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream, "kits.yml must exist in resources");
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("Default kits.yml exposes the full real-style roster with rules and categories")
    void testDefaultKitsConfig() {
        ConfigurationSection section = defaultKits().getConfigurationSection("kits");
        assertNotNull(section, "kits section must exist");

        for (String id : List.of("nodebuff", "netherite-pot", "debuff", "sword", "axe", "combo", "boxing",
                "soup", "sumo", "uhc", "smp", "hcf", "cart", "creeper", "mace", "spear", "spear-mace",
                "elytra-mace", "trident", "crystal", "anchor", "bow")) {
            assertTrue(section.contains(id), id + " kit must exist");
            assertTrue(section.contains(id + ".category"), id + " kit must declare a category");
            assertNotNull(section.getString(id + ".display-name"), id + " kit must declare a display name");
        }
        assertFalse(section.contains("pot"), "Pot must not duplicate NoDebuff");
        assertFalse(section.contains("custom"), "custom must not duplicate Netherite Pot");
        assertFalse(section.contains("shield"), "shield must not duplicate Axe & Shield");
        assertFalse(section.contains("archer"), "archer must not duplicate Bow");
        assertFalse(section.contains("insta-cart"), "insta-cart must not duplicate Cart");

        assertTrue(section.getBoolean("combo.rules.combo-mode"), "Combo kit must have combo-mode enabled");
        assertFalse(section.getBoolean("combo.rules.sumo-mode"));

        assertTrue(section.getBoolean("sumo.rules.sumo-mode"), "Sumo kit must have sumo-mode enabled");
        assertFalse(section.getBoolean("sumo.rules.allow-hunger"));

        assertTrue(section.getBoolean("uhc.rules.allow-build"), "UHC must allow building");
        assertFalse(section.getBoolean("nodebuff.rules.allow-build"));
        assertTrue(section.getBoolean("soup.rules.soup-mode"), "Soup kit must enable soup mode");
        assertTrue(section.getBoolean("soup.rules.remove-empty-bottles"));
        assertTrue(section.getBoolean("crystal.rules.allow-build"), "Crystal must allow building");
        assertTrue(section.getBoolean("creeper.rules.allow-mobs"), "Creeper must allow spawn eggs");
    }

    @Test
    @DisplayName("kits.yml uses ordered list main-items so kits are easy to author")
    void testMainItemsListSyntax() {
        ConfigurationSection nodebuff = defaultKits().getConfigurationSection("kits.nodebuff");
        assertNotNull(nodebuff);
        assertTrue(nodebuff.isList("main-items"), "Default roster uses the compact list form");
        List<?> items = nodebuff.getList("main-items");
        assertNotNull(items);
        assertTrue(items.size() >= 10);
        assertEquals("DIAMOND_SWORD:1:ENCHANTS=sharpness=5,fire_aspect=2,unbreaking=3", String.valueOf(items.get(0)));
        assertEquals("ENDER_PEARL:16", String.valueOf(items.get(1)));
    }

    @Test
    @DisplayName("Kit YAML round-trip keeps metadata, category and slot map form")
    void testKitYamlRoundTrip() {
        YamlConfiguration config = new YamlConfiguration();
        String path = "kits.custom_pvp";

        config.set(path + ".display-name", "<red>Custom PvP</red>");
        config.set(path + ".icon", "NETHERITE_SWORD");
        config.set(path + ".category", "classic");
        config.set(path + ".rules.allow-build", true);
        config.set(path + ".rules.combo-mode", false);
        config.set(path + ".armor.helmet", "NETHERITE_HELMET");
        config.set(path + ".offhand", "TOTEM_OF_UNDYING:1");
        config.set(path + ".main-items.0", "NETHERITE_SWORD");
        config.set(path + ".main-items.1", "GOLDEN_APPLE:16");

        String savedYaml = config.saveToString();
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(new StringReader(savedYaml));
        ConfigurationSection kSec = loaded.getConfigurationSection("kits.custom_pvp");
        assertNotNull(kSec);

        assertEquals("<red>Custom PvP</red>", kSec.getString("display-name"));
        assertEquals("NETHERITE_SWORD", kSec.getString("icon"));
        assertEquals("classic", kSec.getString("category"));
        assertTrue(kSec.getBoolean("rules.allow-build"));
        assertEquals("NETHERITE_HELMET", kSec.getString("armor.helmet"));
        assertEquals("TOTEM_OF_UNDYING:1", kSec.getString("offhand"));
        assertEquals("GOLDEN_APPLE:16", kSec.getString("main-items.1"));
    }
}
