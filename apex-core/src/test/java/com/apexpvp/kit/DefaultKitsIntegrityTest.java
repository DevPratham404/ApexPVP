package com.apexpvp.kit;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DefaultKitsIntegrityTest {

    @Test
    @DisplayName("Verify all kits in kits.yml parse cleanly into non-null ItemStacks")
    void testAllKitsParseValidItems() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream, "kits.yml must be present in resources");

        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);

        String[] expectedKits = {
                // Classic duel-network staples
                "nodebuff", "debuff", "gapple", "classic", "sword", "builduhc", "uhc", "op", "axe",
                // MCPvP roster (duplicate aliases are mapped to their canonical kit):
                // MCPvP "Pot" -> nodebuff, MCPvP "Netherite Pot" -> netherite-pot
                "crystal", "mace", "spear", "spear-mace", "elytra-mace", "shield", "smp",
                "diamond-smp", "netherite-pot", "bow", "early-game", "late-game", "end-game", "cart", "creeper",
                // Other big-server favorites
                "sumo", "boxing", "combo", "soup"
        };
        for (String kitId : expectedKits) {
            assertTrue(kitsSec.contains(kitId), "Kit " + kitId + " must exist in kits.yml");
            ConfigurationSection kSec = kitsSec.getConfigurationSection(kitId);
            assertNotNull(kSec);

            // Parse armor
            String helmetRaw = kSec.getString("armor.helmet");
            String chestRaw = kSec.getString("armor.chestplate");
            String legsRaw = kSec.getString("armor.leggings");
            String bootsRaw = kSec.getString("armor.boots");

            if (!kitId.equals("sumo") && !kitId.equals("boxing")) {
                assertNotNull(KitManager.parseItem(helmetRaw), kitId + " helmet must parse");
                assertNotNull(KitManager.parseItem(chestRaw), kitId + " chestplate must parse");
                assertNotNull(KitManager.parseItem(legsRaw), kitId + " leggings must parse");
                assertNotNull(KitManager.parseItem(bootsRaw), kitId + " boots must parse");
            }

            // Parse main items
            ConfigurationSection mainSec = kSec.getConfigurationSection("main-items");
            if (mainSec != null) {
                for (String slotKey : mainSec.getKeys(false)) {
                    String raw = mainSec.getString(slotKey);
                    ItemStack parsed = KitManager.parseItem(raw);
                    assertNotNull(parsed, "Kit " + kitId + " slot " + slotKey + " raw '" + raw + "' failed to parse");
                    assertNotEquals(Material.AIR, parsed.getType());
                    assertTrue(parsed.getAmount() >= 1, "Amount must be at least 1");
                }
            }
        }
    }

    @Test
    @DisplayName("Boxing kit must contain only a sword and speed potions, never golden apples or food")
    void testBoxingKitHasNoGoldenApples() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection boxing = config.getConfigurationSection("kits.boxing");
        assertNotNull(boxing);

        ConfigurationSection main = boxing.getConfigurationSection("main-items");
        assertNotNull(main);
        for (String slot : main.getKeys(false)) {
            String raw = main.getString(slot);
            assertNotNull(raw);
            assertFalse(raw.contains("GOLDEN_APPLE"), "Boxing must not contain golden apples (slot " + slot + ")");
            assertFalse(raw.contains("COOKED_BEEF"), "Boxing must not contain food (slot " + slot + ")");
        }
        assertEquals(3, main.getKeys(false).size(), "Boxing should only have sword + 2 speed potions");
    }

    @Test
    @DisplayName("Verify kits.yml does not contain duplicate alias kits or duplicate display names")
    void testNoDuplicateKits() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);

        // These old IDs duplicated canonical kits and must not return.
        assertFalse(kitsSec.contains("pot"), "pot duplicates nodebuff (MCPvP Pot / NoDebuff)");
        assertFalse(kitsSec.contains("custom"), "custom duplicates netherite-pot");

        java.util.Set<String> displayNames = new java.util.HashSet<>();
        for (String id : kitsSec.getKeys(false)) {
            String displayName = kitsSec.getString(id + ".display-name", id);
            assertTrue(displayNames.add(displayName), "Duplicate kit display name: " + displayName + " (" + id + ")");
        }
    }

    @Test
    @DisplayName("Verify NoDebuff kit composition contains 31 healing splash potions and full combat supplies")
    void testNoDebuffKitComposition() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection nodebuff = config.getConfigurationSection("kits.nodebuff");
        assertNotNull(nodebuff);

        assertEquals("POTION", nodebuff.getString("icon"));
        assertFalse(nodebuff.getBoolean("rules.allow-build"));
        assertTrue(nodebuff.getBoolean("rules.allow-hunger"));

        ConfigurationSection main = nodebuff.getConfigurationSection("main-items");
        assertNotNull(main);

        // Verify slot 0 is sword
        ItemStack sword = KitManager.parseItem(main.getString("0"));
        assertNotNull(sword);
        assertEquals(Material.DIAMOND_SWORD, sword.getType());

        // Verify slot 1 is pearls
        ItemStack pearls = KitManager.parseItem(main.getString("1"));
        assertNotNull(pearls);
        assertEquals(Material.ENDER_PEARL, pearls.getType());
        assertEquals(16, pearls.getAmount());

        // Verify slot 8 is food
        ItemStack beef = KitManager.parseItem(main.getString("8"));
        assertNotNull(beef);
        assertEquals(Material.COOKED_BEEF, beef.getType());
        assertEquals(64, beef.getAmount());

        // Count splash healing potions
        int splashPotCount = 0;
        for (String slot : main.getKeys(false)) {
            String raw = main.getString(slot);
            if (raw != null && raw.contains("SPLASH_POTION") && raw.contains("STRONG_HEALING")) {
                splashPotCount++;
            }
        }
        assertEquals(31, splashPotCount, "NoDebuff kit must contain exactly 31 Splash Potions of Healing II");
    }

    @Test
    @DisplayName("Verify BuildUHC kit composition contains water, lava, bow, apples, and blocks")
    void testBuildUHCComposition() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection builduhc = config.getConfigurationSection("kits.builduhc");
        assertNotNull(builduhc);

        assertTrue(builduhc.getBoolean("rules.allow-build"));
        ConfigurationSection main = builduhc.getConfigurationSection("main-items");
        assertNotNull(main);

        ItemStack sword = KitManager.parseItem(main.getString("0"));
        assertNotNull(sword);
        assertEquals(Material.DIAMOND_SWORD, sword.getType());

        ItemStack bow = KitManager.parseItem(main.getString("1"));
        assertNotNull(bow);
        assertEquals(Material.BOW, bow.getType());

        ItemStack cobble = KitManager.parseItem(main.getString("2"));
        assertNotNull(cobble);
        assertEquals(Material.COBBLESTONE, cobble.getType());
        assertEquals(64, cobble.getAmount());

        ItemStack water = KitManager.parseItem(main.getString("3"));
        assertNotNull(water);
        assertEquals(Material.WATER_BUCKET, water.getType());

        ItemStack lava = KitManager.parseItem(main.getString("4"));
        assertNotNull(lava);
        assertEquals(Material.LAVA_BUCKET, lava.getType());

        ItemStack gapples = KitManager.parseItem(main.getString("5"));
        assertNotNull(gapples);
        assertEquals(Material.GOLDEN_APPLE, gapples.getType());
        assertEquals(6, gapples.getAmount());
    }

    @Test
    @DisplayName("Verify Debuff kit contains slowness and poison potions")
    void testDebuffKitComposition() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection debuff = config.getConfigurationSection("kits.debuff");
        assertNotNull(debuff);

        ConfigurationSection main = debuff.getConfigurationSection("main-items");
        assertNotNull(main);

        String slot2 = main.getString("2");
        assertNotNull(slot2);
        assertTrue(slot2.contains("SPLASH_POTION") && slot2.contains("STRONG_SLOWNESS"));

        String slot3 = main.getString("3");
        assertNotNull(slot3);
        assertTrue(slot3.contains("SPLASH_POTION") && slot3.contains("STRONG_POISON"));
    }

    @Test
    @DisplayName("Verify Spear kit composition contains spear, 3 gapples, pearls, totem, harming and healing potions")
    void testSpearKitComposition() {
        InputStream stream = getClass().getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream);
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection spear = config.getConfigurationSection("kits.spear");
        assertNotNull(spear);

        assertEquals("NETHERITE_SPEAR", spear.getString("icon"));
        assertEquals("TOTEM_OF_UNDYING", spear.getString("offhand"));
        String displayName = spear.getString("display-name", "");
        assertTrue(displayName.contains("Spear"), "Spear kit must be labelled as Spear, not Trident");
        assertFalse(displayName.contains("Trident"), "Spear kit must not be mislabeled as Trident");

        // Verify armor
        ItemStack helmet = KitManager.parseItem(spear.getString("armor.helmet"));
        ItemStack chest = KitManager.parseItem(spear.getString("armor.chestplate"));
        ItemStack legs = KitManager.parseItem(spear.getString("armor.leggings"));
        ItemStack boots = KitManager.parseItem(spear.getString("armor.boots"));
        assertNotNull(helmet);
        assertNotNull(chest);
        assertNotNull(legs);
        assertNotNull(boots);
        assertEquals(Material.NETHERITE_HELMET, helmet.getType());
        assertEquals(Material.NETHERITE_CHESTPLATE, chest.getType());
        assertEquals(Material.NETHERITE_LEGGINGS, legs.getType());
        assertEquals(Material.NETHERITE_BOOTS, boots.getType());

        ConfigurationSection main = spear.getConfigurationSection("main-items");
        assertNotNull(main);

        // Slot 0: Netherite Spear
        ItemStack spearItem = KitManager.parseItem(main.getString("0"));
        assertNotNull(spearItem);
        assertEquals(Material.NETHERITE_SPEAR, spearItem.getType());

        // Slot 1: Exactly 3 non-enchanted golden apples
        ItemStack gapples = KitManager.parseItem(main.getString("1"));
        assertNotNull(gapples);
        assertEquals(Material.GOLDEN_APPLE, gapples.getType());
        assertEquals(3, gapples.getAmount());

        // Slot 2: Ender pearls
        ItemStack pearls = KitManager.parseItem(main.getString("2"));
        assertNotNull(pearls);
        assertEquals(Material.ENDER_PEARL, pearls.getType());
        assertEquals(16, pearls.getAmount());

        // Check for harming and healing potions
        boolean hasHarming = false;
        boolean hasHealing = false;
        for (String key : main.getKeys(false)) {
            String val = main.getString(key);
            if (val != null && val.contains("STRONG_HARMING")) hasHarming = true;
            if (val != null && val.contains("STRONG_HEALING")) hasHealing = true;
        }
        assertTrue(hasHarming, "Spear kit must contain Strong Harming splash potions");
        assertTrue(hasHealing, "Spear kit must contain Strong Healing splash potions");
    }

    private static YamlConfiguration loadDefaultKits() {
        InputStream stream = DefaultKitsIntegrityTest.class.getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream, "kits.yml must be present in resources");
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    private static java.util.Set<Material> materials(ConfigurationSection kit) {
        java.util.Set<Material> found = new java.util.HashSet<>();
        ConfigurationSection main = kit.getConfigurationSection("main-items");
        if (main != null) {
            for (String key : main.getKeys(false)) {
                ItemStack item = KitManager.parseItem(main.getString(key));
                assertNotNull(item, kit.getName() + " slot " + key + " must parse");
                found.add(item.getType());
            }
        }
        return found;
    }

    @Test
    @DisplayName("Verify Spear Mace kit combines Netherite Spear, Mace, Wind Charges, axe and full supplies")
    void testSpearMaceKitComposition() {
        ConfigurationSection kit = loadDefaultKits().getConfigurationSection("kits.spear-mace");
        assertNotNull(kit, "spear-mace kit must exist");
        assertEquals("MACE", kit.getString("icon"));
        assertEquals("TOTEM_OF_UNDYING", kit.getString("offhand"));

        java.util.Set<Material> main = materials(kit);
        assertTrue(main.contains(Material.NETHERITE_SPEAR), "spear-mace needs NETHERITE_SPEAR");
        assertTrue(main.contains(Material.MACE), "spear-mace needs MACE");
        assertTrue(main.contains(Material.WIND_CHARGE), "spear-mace needs WIND_CHARGE");
        assertTrue(main.contains(Material.NETHERITE_AXE), "spear-mace needs an axe for stun checks");
        assertTrue(main.contains(Material.ENCHANTED_GOLDEN_APPLE), "spear-mace needs enchanted golden apples");
        assertTrue(main.contains(Material.SPLASH_POTION), "spear-mace needs healing potions");

        ConfigurationSection mainSec = kit.getConfigurationSection("main-items");
        assertNotNull(mainSec);
        ItemStack spear = KitManager.parseItem(mainSec.getString("0"));
        assertNotNull(spear);
        assertEquals(Material.NETHERITE_SPEAR, spear.getType());
        assertTrue(spear.getEnchantments().keySet().stream()
                .anyMatch(e -> e.getKey().getKey().equals("lunge")), "Spear must have Lunge enchantment");
        ItemStack mace = KitManager.parseItem(mainSec.getString("1"));
        assertNotNull(mace);
        assertEquals(Material.MACE, mace.getType());
    }

    @Test
    @DisplayName("Verify Elytra Mace kit has Elytra in inventory plus Mace, Wind Charges, rockets and axe")
    void testElytraMaceKitComposition() {
        ConfigurationSection kit = loadDefaultKits().getConfigurationSection("kits.elytra-mace");
        assertNotNull(kit, "elytra-mace kit must exist");
        assertEquals("TOTEM_OF_UNDYING", kit.getString("offhand"));
        String chest = kit.getString("armor.chestplate", "");
        assertTrue(chest.contains("NETHERITE_CHESTPLATE"), "elytra-mace must launch with a Netherite chestplate");

        java.util.Set<Material> main = materials(kit);
        assertTrue(main.contains(Material.ELYTRA), "elytra-mace must carry ELYTRA in main inventory");
        assertTrue(main.contains(Material.MACE), "elytra-mace needs MACE");
        assertTrue(main.contains(Material.WIND_CHARGE), "elytra-mace needs WIND_CHARGE for takeoff");
        assertTrue(main.contains(Material.FIREWORK_ROCKET), "elytra-mace needs FIREWORK_ROCKET boosts");
        assertTrue(main.contains(Material.NETHERITE_AXE), "elytra-mace needs an axe for stun checks");
        assertTrue(main.contains(Material.SPLASH_POTION), "elytra-mace needs healing potions");
    }

    @Test
    @DisplayName("Verify Cart kit contains crossbow, arrows, rails, TNT minecarts, ignition and shield")
    void testCartKitComposition() {
        ConfigurationSection kit = loadDefaultKits().getConfigurationSection("kits.cart");
        assertNotNull(kit, "cart kit must exist");
        assertTrue(kit.getString("offhand", "").contains("SHIELD"), "cart needs a shield for the backstep");

        java.util.Set<Material> main = materials(kit);
        assertTrue(main.contains(Material.CROSSBOW), "cart skill requires a crossbow");
        assertTrue(main.contains(Material.ARROW), "cart skill requires arrows");
        assertTrue(main.contains(Material.RAIL), "cart skill requires rails");
        assertTrue(main.contains(Material.TNT_MINECART), "cart skill requires TNT minecarts");
        assertTrue(main.contains(Material.FLINT_AND_STEEL), "cart kit needs ignition");
        assertTrue(main.contains(Material.DIAMOND_SWORD), "cart kit needs a melee weapon");
    }

    @Test
    @DisplayName("Verify SMP, Netherite Pot and Mace kits include survival and combat essentials")
    void testOtherKitCompleteness() {
        YamlConfiguration config = loadDefaultKits();

        ConfigurationSection smp = config.getConfigurationSection("kits.smp");
        assertNotNull(smp);
        java.util.Set<Material> smpMain = materials(smp);
        assertTrue(smpMain.contains(Material.TOTEM_OF_UNDYING), "SMP needs a totem");
        assertTrue(smpMain.contains(Material.COBWEB), "SMP needs cobwebs");
        assertTrue(smpMain.contains(Material.OBSIDIAN), "SMP needs blocks");
        assertTrue(smpMain.contains(Material.WATER_BUCKET), "SMP needs water");
        assertTrue(smpMain.contains(Material.LAVA_BUCKET), "SMP needs lava");
        assertTrue(smpMain.contains(Material.SPLASH_POTION), "SMP needs healing potions");

        ConfigurationSection netheritePot = config.getConfigurationSection("kits.netherite-pot");
        assertNotNull(netheritePot);
        java.util.Set<Material> potMain = materials(netheritePot);
        assertTrue(potMain.contains(Material.ENCHANTED_GOLDEN_APPLE), "Netherite Pot needs enchanted golden apples");
        assertTrue(potMain.contains(Material.TOTEM_OF_UNDYING), "Netherite Pot needs totems");
        assertTrue(potMain.contains(Material.SPLASH_POTION), "Netherite Pot needs healing potions");

        ConfigurationSection mace = config.getConfigurationSection("kits.mace");
        assertNotNull(mace);
        java.util.Set<Material> maceMain = materials(mace);
        assertTrue(maceMain.contains(Material.MACE), "Mace kit needs a Mace");
        assertTrue(maceMain.contains(Material.WIND_CHARGE), "Mace kit needs Wind Charges");
        assertTrue(maceMain.contains(Material.NETHERITE_AXE), "Mace kit needs an axe for stun-slam");
        assertTrue(maceMain.contains(Material.TOTEM_OF_UNDYING), "Mace kit needs backup totems");
    }

    @Test
    @DisplayName("Verify no kit is accidentally empty except intentional Sumo mode")
    void testNoAccidentallyEmptyKit() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);
        for (String id : kitsSec.getKeys(false)) {
            ConfigurationSection main = kitsSec.getConfigurationSection(id + ".main-items");
            int count = main == null ? 0 : main.getKeys(false).size();
            if (id.equals("sumo")) {
                assertEquals(0, count, "Sumo intentionally has no items");
            } else if (id.equals("boxing")) {
                assertEquals(3, count, "Boxing contains only a sword and two speed potions");
                assertFalse(materials(kitsSec.getConfigurationSection(id)).stream()
                        .anyMatch(m -> m == Material.GOLDEN_APPLE || m == Material.ENCHANTED_GOLDEN_APPLE));
            } else {
                assertTrue(count >= 5, "Kit " + id + " should not be missing most of its contents (found " + count + " items)");
                assertFalse(materials(kitsSec.getConfigurationSection(id)).stream().allMatch(m -> m == Material.AIR));
            }
        }
    }

    @Test
    @DisplayName("Verify every enchantment and potion token in kits.yml resolves instead of silently failing")
    void testAllEnchantmentsAndPotionsResolve() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);
        int checkedEnchants = 0;
        int checkedPotions = 0;
        for (String id : kitsSec.getKeys(false)) {
            ConfigurationSection kit = kitsSec.getConfigurationSection(id);
            assertNotNull(kit);
            java.util.List<String> raws = new java.util.ArrayList<>();
            for (String field : new String[]{"icon", "offhand", "armor.helmet", "armor.chestplate", "armor.leggings", "armor.boots"}) {
                String raw = kit.getString(field);
                if (raw != null && !raw.isBlank()) raws.add(raw);
            }
            ConfigurationSection main = kit.getConfigurationSection("main-items");
            if (main != null) {
                for (String key : main.getKeys(false)) {
                    String raw = main.getString(key);
                    if (raw != null && !raw.isBlank()) raws.add(raw);
                }
            }
            for (String raw : raws) {
                java.util.regex.Matcher enchMatcher = java.util.regex.Pattern
                        .compile("ENCHANTS=([^;]+)").matcher(raw);
                while (enchMatcher.find()) {
                    for (String pair : enchMatcher.group(1).split(",")) {
                        String[] kv = pair.split("=");
                        assertNotNull(KitManager.resolveEnchantment(kv[0]),
                                "Kit " + id + " uses unresolved enchantment '" + kv[0] + "' in " + raw);
                        assertTrue(kv.length == 2 && kv[1].matches("\\d+"),
                                "Kit " + id + " has malformed enchantment '" + pair + "' in " + raw);
                        checkedEnchants++;
                    }
                }
                java.util.regex.Matcher potMatcher = java.util.regex.Pattern
                        .compile("POTION=([A-Z_]+)").matcher(raw);
                while (potMatcher.find()) {
                    String potion = potMatcher.group(1);
                    assertNotNull(KitManager.resolvePotionType(potion),
                            "Kit " + id + " uses unresolved potion type '" + potion + "' in " + raw);
                    checkedPotions++;
                }
            }
        }
        assertTrue(checkedEnchants > 100, "Expected to validate enchantments across the roster");
        assertTrue(checkedPotions > 100, "Expected to validate potion types across the roster");
    }
}
