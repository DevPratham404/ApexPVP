package com.axolotlpvp.kit;

import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.Rank;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ArmorTrimSelectionTest {

    @Test
    @DisplayName("Trims are gated to Iron rank and above")
    void trimsRequireIronOrAbove() {
        assertFalse(ArmorTrimSelection.canUseTrims(null));
        assertFalse(ArmorTrimSelection.canUseTrims(Rank.COPPER_1));
        assertFalse(ArmorTrimSelection.canUseTrims(Rank.COPPER_3));
        assertTrue(ArmorTrimSelection.canUseTrims(Rank.IRON_1));
        assertTrue(ArmorTrimSelection.canUseTrims(Rank.IRON_2));
        assertTrue(ArmorTrimSelection.canUseTrims(Rank.GOLD_1));
        assertTrue(ArmorTrimSelection.canUseTrims(Rank.NETHERITE_3));
    }

    @Test
    @DisplayName("Round-trips material:pattern strings and normalizes namespaces/case")
    void encodeDecode() {
        ArmorTrimSelection selection = new ArmorTrimSelection("  MINECRAFT:Gold ", "Minecraft:Vex");
        assertEquals("gold:vex", selection.serialize());
        ArmorTrimSelection decoded = ArmorTrimSelection.decode("gold:vex");
        assertNotNull(decoded);
        assertEquals(selection, decoded);
        assertNull(ArmorTrimSelection.decode("gold"));
        assertNull(ArmorTrimSelection.decode("gold:vex:extra"));
        assertNull(ArmorTrimSelection.decode(":"));
        assertNull(ArmorTrimSelection.decode(""));
        assertNull(ArmorTrimSelection.decode(null));
    }

    @Test
    @DisplayName("Registry fallback lists cover all materials and patterns")
    void fallbackListsAreComplete() {
        assertTrue(ArmorTrimSelection.availableMaterials().contains("gold"));
        assertTrue(ArmorTrimSelection.availableMaterials().contains("resin"));
        assertTrue(ArmorTrimSelection.availablePatterns().contains("vex"));
        assertTrue(ArmorTrimSelection.availablePatterns().contains("wayfinder"));
    }

    @Test
    @DisplayName("forProfile enforces the rank gate and kit scoping")
    void forProfileEnforcesGate() {
        PlayerProfile profile = new PlayerProfile(UUID.randomUUID(), "Tester", Rank.COPPER_3, 1050, 0.0);
        profile.setArmorTrim("nodebuff", "gold:vex");
        assertNull(ArmorTrimSelection.forProfile(profile, "nodebuff"));

        profile.setRank(Rank.IRON_1);
        ArmorTrimSelection resolved = ArmorTrimSelection.forProfile(profile, "nodebuff");
        assertNotNull(resolved);
        assertEquals("gold:vex", resolved.serialize());
        assertNull(ArmorTrimSelection.forProfile(profile, "crystal"));
        assertNull(ArmorTrimSelection.forProfile(null, "nodebuff"));
    }

    @Test
    @DisplayName("applyToArmor keeps a 4-slot array and clones armor pieces")
    void applyToArmorClonesWithoutTrim() {
        ItemStack armor = mock(ItemStack.class);
        ItemStack clone = mock(ItemStack.class);
        when(armor.clone()).thenReturn(clone);

        ItemStack[] output = ArmorTrimSelection.applyToArmor(new ItemStack[]{armor, null, null, null}, null, null);

        assertEquals(4, output.length);
        assertSame(clone, output[0]);
        assertNull(output[1]);
        verify(armor, never()).setItemMeta(any());
        verify(clone, never()).setItemMeta(any());
    }

    @Test
    @DisplayName("applyToArmor handles a null source array")
    void applyToArmorHandlesNullSource() {
        ItemStack[] output = ArmorTrimSelection.applyToArmor(null, null, null);
        assertEquals(4, output.length);
        for (ItemStack item : output) {
            assertNull(item);
        }
    }
}
