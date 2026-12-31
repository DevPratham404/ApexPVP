package com.axolotlpvp.kit;

import com.axolotlpvp.ui.gui.KitMenuLayout;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the shipped MCPvP / PvPClubs / Hoplite-style roster in kits.yml.
 */
class DefaultKitsIntegrityTest {

    private static final Set<String> REQUIRED_IDS = new LinkedHashSet<>(List.of(
            // Classic PvP
            "nodebuff", "netherite-pot", "debuff", "sword", "axe", "combo", "boxing", "soup", "sumo",
            // SMP & UHC
            "uhc", "smp", "hcf", "cart", "creeper",
            // Mace & Spear
            "mace", "spear", "spear-mace", "elytra-mace", "trident",
            // Crystal & Archery
            "crystal", "anchor", "bow"
    ));

    private static YamlConfiguration loadDefaultKits() {
        InputStream stream = DefaultKitsIntegrityTest.class.getClassLoader().getResourceAsStream("kits.yml");
        assertNotNull(stream, "kits.yml must be present in resources");
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    /** Raw item strings from either the list form or the legacy slot-map form. */
    private static List<String> mainItems(ConfigurationSection kit) {
        List<String> result = new ArrayList<>();
        if (kit.isList("main-items")) {
            List<?> list = kit.getList("main-items");
            if (list != null) {
                for (Object entry : list) {
                    if (entry != null && !String.valueOf(entry).isBlank()) {
                        result.add(String.valueOf(entry));
                    }
                }
            }
            return result;
        }
        ConfigurationSection main = kit.getConfigurationSection("main-items");
        if (main != null) {
            for (String key : main.getKeys(false)) {
                String raw = main.getString(key);
                if (raw != null && !raw.isBlank()) {
                    result.add(raw);
                }
            }
        }
        return result;
    }

    private static Set<Material> materials(ConfigurationSection kit) {
        Set<Material> found = new HashSet<>();
        for (String raw : mainItems(kit)) {
            ItemStack item = KitManager.parseItem(raw);
            assertNotNull(item, kit.getName() + " item '" + raw + "' must parse");
            found.add(item.getType());
        }
        return found;
    }

    private static ConfigurationSection kit(YamlConfiguration config, String id) {
        ConfigurationSection sec = config.getConfigurationSection("kits." + id);
        assertNotNull(sec, id + " kit must exist");
        return sec;
    }

    @Test
    @DisplayName("Every kit parses cleanly with valid armor, offhand, items and menu category")
    void testAllKitsParseValidItems() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);
        Set<String> ids = kitsSec.getKeys(false);
        assertEquals(REQUIRED_IDS, ids, "The roster must contain exactly the rebuilt kit list");
        assertEquals(22, ids.size());

        for (String kitId : ids) {
            ConfigurationSection kSec = kitsSec.getConfigurationSection(kitId);
            assertNotNull(kSec);
            String category = kSec.getString("category");
            assertNotNull(category, kitId + " should declare a category");
            assertNotNull(KitMenuLayout.Category.parse(category), kitId + " has unknown category " + category);
            assertFalse(kSec.getString("display-name", "").isBlank(), kitId + " needs a display name");
            assertNotNull(Material.matchMaterial(kSec.getString("icon", "")), kitId + " icon must be a material");

            for (String slot : new String[]{"helmet", "chestplate", "leggings", "boots"}) {
                String raw = kSec.getString("armor." + slot);
                if (raw != null && !raw.isBlank()) {
                    assertNotNull(KitManager.parseItem(raw), kitId + " " + slot + " must parse");
                }
            }
            String offhand = kSec.getString("offhand");
            if (offhand != null && !offhand.isBlank()) {
                assertNotNull(KitManager.parseItem(offhand), kitId + " offhand must parse");
            }

            List<String> items = mainItems(kSec);
            assertTrue(items.size() <= 36, kitId + " cannot have more than 36 main items");
            for (String raw : items) {
                ItemStack parsed = KitManager.parseItem(raw);
                assertNotNull(parsed, "Kit " + kitId + " item '" + raw + "' failed to parse");
                assertNotEquals(Material.AIR, parsed.getType());
                assertTrue(parsed.getAmount() >= 1, "Amount must be at least 1");
            }
        }
    }

    @Test
    @DisplayName("Roster has no legacy alias kits or duplicate display names")
    void testNoDuplicateKits() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);

        assertFalse(kitsSec.contains("pot"), "pot duplicates nodebuff (MCPvP Pot / NoDebuff)");
        assertFalse(kitsSec.contains("custom"), "custom duplicates netherite-pot");
        assertFalse(kitsSec.contains("shield"), "shield duplicates axe (Axe & Shield)");
        assertFalse(kitsSec.contains("archer"), "archer duplicates bow");
        assertFalse(kitsSec.contains("builduhc"), "builduhc merged into uhc");
        assertFalse(kitsSec.contains("insta-cart"), "insta-cart merged into cart");

        for (String id : kitsSec.getKeys(false)) {
            ConfigurationSection kSec = kitsSec.getConfigurationSection(id);
            assertNotNull(kSec);
            assertFalse(materials(kSec).contains(Material.ENCHANTED_GOLDEN_APPLE),
                    "Kit " + id + " must not contain Notch apples by default");
            assertFalse(materials(kSec).contains(Material.POTION),
                    "Kit " + id + " must use SPLASH_POTION instead of drinkable POTION bottles");
        }

        Set<String> displayNames = new HashSet<>();
        for (String id : kitsSec.getKeys(false)) {
            String displayName = kitsSec.getString(id + ".display-name", id);
            assertTrue(displayNames.add(displayName), "Duplicate kit display name: " + displayName + " (" + id + ")");
        }
    }

    @Test
    @DisplayName("NoDebuff carries a realistic potion loadout, sword, pearls and food")
    void testNoDebuffKitComposition() {
        ConfigurationSection nodebuff = kit(loadDefaultKits(), "nodebuff");
        assertEquals("SPLASH_POTION", nodebuff.getString("icon"));
        assertFalse(nodebuff.getBoolean("rules.allow-build"));
        assertTrue(nodebuff.getBoolean("rules.allow-hunger", true), "Hunger is allowed unless explicitly disabled");

        List<String> items = mainItems(nodebuff);
        assertEquals("DIAMOND_SWORD:1:ENCHANTS=sharpness=5,fire_aspect=2,unbreaking=3", items.get(0));
        assertEquals("ENDER_PEARL:16", items.get(1));
        assertEquals("COOKED_BEEF:64", items.get(8));

        int healing = 0;
        int speed = 0;
        for (String raw : items) {
            if (raw.contains("SPLASH_POTION") && raw.contains("STRONG_HEALING")) healing++;
            if (raw.contains("POTION") && raw.contains("STRONG_SWIFTNESS")) speed++;
        }
        assertTrue(healing >= 12 && healing <= 22, "NoDebuff should have 12-22 healing splashes, got " + healing);
        assertTrue(speed >= 2, "NoDebuff needs speed potions");
    }

    @Test
    @DisplayName("Boxing is sword + speed only; Sumo has no items")
    void testBoxingAndSumo() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection boxing = kit(config, "boxing");
        List<String> items = mainItems(boxing);
        assertEquals(3, items.size(), "Boxing should only have sword + 2 speed potions");
        for (String raw : items) {
            assertFalse(raw.contains("GOLDEN_APPLE"), "Boxing must not contain golden apples");
            assertFalse(raw.contains("COOKED_BEEF"), "Boxing must not contain food");
        }
        assertTrue(mainItems(kit(config, "sumo")).isEmpty(), "Sumo intentionally has no items");
        assertTrue(kit(config, "sumo").getBoolean("rules.sumo-mode"));
    }

    @Test
    @DisplayName("UHC contains sword, axe, bow, crossbow, lava, water, blocks and gapples with natural regen off")
    void testBuildUHCComposition() {
        ConfigurationSection uhc = kit(loadDefaultKits(), "uhc");
        assertTrue(uhc.getBoolean("rules.allow-build"));
        assertTrue(uhc.getBoolean("rules.allow-block-break"));
        assertFalse(uhc.getBoolean("rules.natural-regeneration", true));
        Set<Material> mats = materials(uhc);
        assertTrue(mats.contains(Material.DIAMOND_SWORD));
        assertTrue(mats.contains(Material.DIAMOND_AXE));
        assertTrue(mats.contains(Material.BOW));
        assertTrue(mats.contains(Material.CROSSBOW));
        assertTrue(mats.contains(Material.FISHING_ROD));
        assertTrue(mats.contains(Material.LAVA_BUCKET));
        assertTrue(mats.contains(Material.WATER_BUCKET));
        assertTrue(mats.contains(Material.COBBLESTONE));
        assertTrue(mats.contains(Material.GOLDEN_APPLE));
        List<String> items = mainItems(uhc);
        assertEquals(Material.DIAMOND_SWORD, KitManager.parseItem(items.get(0)).getType());
        assertEquals(Material.DIAMOND_AXE, KitManager.parseItem(items.get(1)).getType());
    }

    @Test
    @DisplayName("Debuff combines slowness, poison and harming with healing")
    void testDebuffKitComposition() {
        List<String> items = mainItems(kit(loadDefaultKits(), "debuff"));
        assertTrue(items.stream().anyMatch(s -> s.contains("STRONG_SLOWNESS")));
        assertTrue(items.stream().anyMatch(s -> s.contains("STRONG_POISON")));
        assertTrue(items.stream().anyMatch(s -> s.contains("STRONG_HARMING")));
        assertTrue(items.stream().anyMatch(s -> s.contains("STRONG_HEALING")));
    }

    @Test
    @DisplayName("Spear kit uses the Netherite Spear with Lunge plus classic supplies")
    void testSpearKitComposition() {
        ConfigurationSection spear = kit(loadDefaultKits(), "spear");
        assertEquals("NETHERITE_SPEAR", spear.getString("icon"));
        assertEquals("TOTEM_OF_UNDYING", spear.getString("offhand"));
        String displayName = spear.getString("display-name", "");
        assertTrue(displayName.contains("Spear"));
        assertFalse(displayName.contains("Trident"));

        ItemStack chest = KitManager.parseItem(spear.getString("armor.chestplate"));
        assertNotNull(chest);
        assertEquals(Material.NETHERITE_CHESTPLATE, chest.getType());

        List<String> items = mainItems(spear);
        ItemStack spearItem = KitManager.parseItem(items.get(0));
        assertNotNull(spearItem);
        assertEquals(Material.NETHERITE_SPEAR, spearItem.getType());
        assertTrue(spearItem.getEnchantments().keySet().stream()
                .anyMatch(e -> e.getKey().getKey().equals("lunge")), "Spear must have Lunge");

        Set<Material> mats = materials(spear);
        assertTrue(mats.contains(Material.GOLDEN_APPLE));
        assertTrue(mats.contains(Material.ENDER_PEARL));
        assertTrue(mats.contains(Material.SPLASH_POTION));
    }

    @Test
    @DisplayName("Mace, Spear Mace and Elytra Mace carry the items drills take from them")
    void testMaceFamilyComposition() {
        YamlConfiguration config = loadDefaultKits();

        ConfigurationSection mace = kit(config, "mace");
        Set<Material> maceMain = materials(mace);
        assertTrue(maceMain.contains(Material.MACE));
        assertTrue(maceMain.contains(Material.WIND_CHARGE));
        assertTrue(maceMain.contains(Material.ENDER_PEARL));
        assertTrue(maceMain.contains(Material.NETHERITE_AXE));
        assertTrue(maceMain.contains(Material.NETHERITE_SWORD));
        assertTrue(maceMain.contains(Material.TOTEM_OF_UNDYING));
        Set<String> maceEnchants = new HashSet<>();
        for (String raw : mainItems(mace)) {
            ItemStack item = KitManager.parseItem(raw);
            if (item != null && item.getType() == Material.MACE) {
                item.getEnchantments().keySet().forEach(e -> maceEnchants.add(e.getKey().getKey()));
            }
        }
        assertTrue(maceEnchants.containsAll(Set.of("density", "breach", "wind_burst")),
                "Mace kit must carry density + wind burst and breach maces for the drills");

        ConfigurationSection spearMace = kit(config, "spear-mace");
        assertEquals("MACE", spearMace.getString("icon"));
        assertEquals("TOTEM_OF_UNDYING", spearMace.getString("offhand"));
        Set<Material> smMain = materials(spearMace);
        assertTrue(smMain.contains(Material.NETHERITE_SPEAR));
        assertTrue(smMain.contains(Material.MACE));
        assertTrue(smMain.contains(Material.WIND_CHARGE));
        assertTrue(smMain.contains(Material.NETHERITE_AXE));
        assertTrue(smMain.contains(Material.GOLDEN_APPLE));
        assertTrue(smMain.contains(Material.SPLASH_POTION));

        ConfigurationSection elytra = kit(config, "elytra-mace");
        assertEquals("TOTEM_OF_UNDYING", elytra.getString("offhand"));
        assertTrue(elytra.getString("armor.chestplate", "").contains("NETHERITE_CHESTPLATE"));
        Set<Material> elytraMain = materials(elytra);
        assertTrue(elytraMain.contains(Material.ELYTRA), "Elytra Mace must carry ELYTRA in main inventory");
        assertTrue(elytraMain.contains(Material.MACE));
        assertTrue(elytraMain.contains(Material.WIND_CHARGE));
        assertTrue(elytraMain.contains(Material.FIREWORK_ROCKET));
        assertTrue(elytraMain.contains(Material.NETHERITE_AXE));
        assertTrue(elytraMain.contains(Material.SPLASH_POTION));
    }

    @Test
    @DisplayName("Cart carries crossbow, arrows, rails, TNT minecarts and ignition")
    void testCartKitsComposition() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection cart = kit(config, "cart");
        assertTrue(cart.getString("offhand", "").contains("SHIELD"), "cart needs a shield");
        assertTrue(cart.getBoolean("rules.allow-build"), "cart must allow building");
        Set<Material> main = materials(cart);
        assertTrue(main.contains(Material.CROSSBOW), "cart needs a crossbow");
        assertTrue(main.contains(Material.ARROW), "cart needs arrows");
        assertTrue(main.contains(Material.RAIL), "cart needs rails");
        assertTrue(main.contains(Material.TNT_MINECART), "cart needs TNT minecarts");
        assertTrue(main.contains(Material.FLINT_AND_STEEL), "cart needs ignition");
        assertTrue(main.contains(Material.DIAMOND_SWORD), "cart needs a melee weapon");
    }

    @Test
    @DisplayName("Crystal, Anchor, SMP, Netherite Pot, Sword, Spear Mace and Elytra Mace expose drill items")
    void testDrillRequiredKits() {
        YamlConfiguration config = loadDefaultKits();

        Set<Material> crystalMain = materials(kit(config, "crystal"));
        assertTrue(crystalMain.containsAll(Set.of(Material.OBSIDIAN, Material.END_CRYSTAL,
                Material.NETHERITE_SWORD, Material.RESPAWN_ANCHOR, Material.GLOWSTONE,
                Material.TOTEM_OF_UNDYING, Material.ENDER_PEARL)));
        ItemStack crystalChest = KitManager.parseItem(kit(config, "crystal").getString("armor.chestplate"));
        assertNotNull(crystalChest);
        assertEquals(Material.NETHERITE_CHESTPLATE, crystalChest.getType());

        Set<Material> anchorMain = materials(kit(config, "anchor"));
        assertTrue(anchorMain.containsAll(Set.of(Material.RESPAWN_ANCHOR, Material.GLOWSTONE,
                Material.TOTEM_OF_UNDYING, Material.ENDER_PEARL)));

        Set<Material> smpMain = materials(kit(config, "smp"));
        assertTrue(smpMain.containsAll(Set.of(Material.TOTEM_OF_UNDYING, Material.COBWEB,
                Material.LAVA_BUCKET, Material.WATER_BUCKET, Material.OBSIDIAN, Material.NETHERITE_SWORD,
                Material.GOLDEN_APPLE, Material.ENDER_PEARL)));

        Set<Material> swordMain = materials(kit(config, "sword"));
        assertTrue(swordMain.containsAll(Set.of(Material.DIAMOND_SWORD, Material.GOLDEN_APPLE)));

        Set<Material> netheritePotMain = materials(kit(config, "netherite-pot"));
        assertTrue(netheritePotMain.containsAll(Set.of(Material.NETHERITE_SWORD,
                Material.GOLDEN_APPLE, Material.TOTEM_OF_UNDYING, Material.SPLASH_POTION)));
    }

    @Test
    @DisplayName("No kit is accidentally empty apart from Sumo")
    void testNoAccidentallyEmptyKit() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);
        for (String id : kitsSec.getKeys(false)) {
            ConfigurationSection kSec = kitsSec.getConfigurationSection(id);
            assertNotNull(kSec);
            int count = mainItems(kSec).size();
            if (id.equals("sumo")) {
                assertEquals(0, count, "Sumo intentionally has no items");
            } else if (id.equals("boxing") || id.equals("sword")) {
                assertEquals(3, count, id + " intentionally has a minimal 3-item loadout");
            } else {
                assertTrue(count >= 5, "Kit " + id + " should not be missing most of its contents (found " + count + ")");
            }
        }
    }

    @Test
    @DisplayName("Every enchantment and potion token in kits.yml resolves instead of silently failing")
    void testAllEnchantmentsAndPotionsResolve() {
        YamlConfiguration config = loadDefaultKits();
        ConfigurationSection kitsSec = config.getConfigurationSection("kits");
        assertNotNull(kitsSec);
        int checkedEnchants = 0;
        int checkedPotions = 0;
        for (String id : kitsSec.getKeys(false)) {
            ConfigurationSection kit = kitsSec.getConfigurationSection(id);
            assertNotNull(kit);
            List<String> raws = new ArrayList<>();
            for (String field : new String[]{"offhand", "armor.helmet", "armor.chestplate", "armor.leggings", "armor.boots"}) {
                String raw = kit.getString(field);
                if (raw != null && !raw.isBlank()) raws.add(raw);
            }
            raws.addAll(mainItems(kit));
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
        assertTrue(checkedEnchants >= 50, "Expected to validate enchantments across the roster, got " + checkedEnchants);
        assertTrue(checkedPotions >= 20, "Expected to validate potion types across the roster, got " + checkedPotions);
    }
}
