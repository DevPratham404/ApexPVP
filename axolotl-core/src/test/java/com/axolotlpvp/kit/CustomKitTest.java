package com.axolotlpvp.kit;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CustomKitTest {

    @Test
    @DisplayName("Custom kit ids are restricted to safe lowercase tokens")
    void idValidation() {
        assertTrue(CustomKit.isValidId("my_kit-1"));
        assertTrue(CustomKit.isValidId("a"));
        assertFalse(CustomKit.isValidId(""));
        assertFalse(CustomKit.isValidId("MyKit"));
        assertFalse(CustomKit.isValidId("bad id"));
        assertFalse(CustomKit.isValidId("thisidisfartoolong"));
        assertFalse(CustomKit.isValidId(null));
    }

    @Test
    @DisplayName("Display names strip formatting characters and are length-limited")
    void displayNameSanitization() {
        assertEquals("My Kit", CustomKit.sanitizeDisplayName("<red>My Kit</red>", "mykit"));
        assertEquals("mykit", CustomKit.sanitizeDisplayName("   ", "mykit"));
        assertEquals("weird name", CustomKit.sanitizeDisplayName("weird &name", "x"));
        String longName = CustomKit.sanitizeDisplayName("a".repeat(100), "x");
        assertEquals(32, longName.length());
    }

    @Test
    @DisplayName("toKit exposes captured inventory, armor and offhand with no potion effects")
    void toKitBuildsOfficialCompatibleKit() {
        ItemStack[] main = new ItemStack[36];
        main[0] = new ItemStack(Material.DIAMOND_SWORD);
        main[1] = new ItemStack(Material.GOLDEN_APPLE, 4);
        ItemStack[] armor = new ItemStack[]{
                new ItemStack(Material.NETHERITE_BOOTS),
                new ItemStack(Material.NETHERITE_LEGGINGS),
                new ItemStack(Material.NETHERITE_CHESTPLATE),
                new ItemStack(Material.NETHERITE_HELMET)};
        ItemStack offhand = new ItemStack(Material.SHIELD);

        CustomKit custom = new CustomKit("mykit", "My Kit", main, armor, offhand);
        assertFalse(custom.isEmpty());
        Kit kit = custom.toKit();
        assertEquals("mykit", kit.getId());
        assertEquals("My Kit", kit.getDisplayName());
        assertEquals(Material.DIAMOND_SWORD, kit.getIcon().getType());
        assertEquals(Material.DIAMOND_SWORD, kit.getMainContents()[0].getType());
        assertEquals(4, kit.getMainContents()[1].getAmount());
        assertEquals(Material.NETHERITE_HELMET, kit.getArmorContents()[3].getType());
        assertEquals(Material.SHIELD, kit.getOffHand().getType());
        assertTrue(kit.getPotionEffects().isEmpty());
    }

    @Test
    @DisplayName("Empty custom kit detection ignores air and null")
    void emptyDetection() {
        CustomKit custom = new CustomKit("empty", "Empty", new ItemStack[36], new ItemStack[4], null);
        assertTrue(custom.isEmpty());
    }
}
