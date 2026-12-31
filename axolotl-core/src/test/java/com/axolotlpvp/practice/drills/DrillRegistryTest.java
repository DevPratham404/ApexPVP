package com.axolotlpvp.practice.drills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Drill registry & first-wave definitions")
class DrillRegistryTest {

    private static final Set<String> REQUIRED_IDS = Set.of(
            "STUN_SLAM", "WIND_LAUNCH_SMASH", "WIND_BURST_CHAIN", "ELYTRA_MACE", "PEARL_MACE",
            "HIT_CRYSTAL", "DTAP_CRYSTAL", "ANCHOR_COMBO", "PEARL_FLASH_COMBO",
            "LUNGE_SWAP", "INSTA_CART", "CROSSBOW_CART",
            "SHIELD_BREAKER", "ANTI_STUN_DROP", "HIT_SELECT_SPACING",
            "PEARL_CATCH", "WEB_TRAP_LAVA", "SAFE_PEARL_ESCAPE"
    );

    @Test
    @DisplayName("Registry contains all 18 requested drills with unique ids")
    void testAllRequiredDrillsPresent() {
        List<DrillDefinition> all = DrillRegistry.all();
        assertEquals(18, all.size());
        Set<String> ids = new HashSet<>();
        for (DrillDefinition definition : all) {
            assertTrue(ids.add(definition.id()), "Duplicate id " + definition.id());
        }
        assertEquals(REQUIRED_IDS, ids);
        assertEquals(ids, new HashSet<>(DrillRegistry.ids()));
    }

    @Test
    @DisplayName("Every category has its expected first-wave drills")
    void testCategoryGrouping() {
        Map<DrillCategory, Integer> expectedCounts = new EnumMap<>(DrillCategory.class);
        expectedCounts.put(DrillCategory.MACE, 5);
        expectedCounts.put(DrillCategory.CRYSTAL_ANCHOR, 4);
        expectedCounts.put(DrillCategory.CART_SPEAR, 3);
        expectedCounts.put(DrillCategory.SWORD_SHIELD, 3);
        expectedCounts.put(DrillCategory.MOVEMENT_UTILITY, 3);
        int total = 0;
        for (DrillCategory category : DrillCategory.values()) {
            List<DrillDefinition> drills = DrillRegistry.byCategory(category);
            assertEquals(expectedCounts.get(category), drills.size(), "Wrong count for " + category);
            for (DrillDefinition drill : drills) {
                assertEquals(category, drill.category());
            }
            total += drills.size();
        }
        assertEquals(18, total);
    }

    @Test
    @DisplayName("Definitions have playable kits, sequences, behaviors, and defaults")
    void testDefinitionsAreWellFormed() {
        Set<String> validKits = Set.of("mace", "crystal", "spear", "spear-mace", "smp", "sword", "cart", "elytra-mace");
        for (DrillDefinition drill : DrillRegistry.all()) {
            assertNotNull(drill.displayName());
            assertFalse(drill.description().isBlank());
            assertTrue(validKits.contains(drill.kitId()), "Unexpected kit " + drill.kitId());
            assertNotNull(drill.icon());
            assertNotNull(drill.behavior());
            assertFalse(drill.sequence().isEmpty());
            assertEquals(5, drill.defaultReps());
            assertTrue(drill.timeoutMillis() >= 2_000L);
            assertFalse(drill.describeSequence().isBlank());
        }
    }

    @Test
    @DisplayName("STUN_SLAM requires the axe shield stun before the falling mace smash")
    void testStunSlamDefinition() {
        DrillDefinition stun = DrillRegistry.byId("stun_slam");
        assertNotNull(stun);
        assertEquals(List.of(DrillSignal.PLAYER_AXE_HIT_SHIELD, DrillSignal.PLAYER_MACE_SMASH), stun.sequence());
        assertEquals(DrillBotBehavior.HOLD_SHIELD_STRAFE, stun.behavior());
        assertEquals("mace", stun.kitId());
    }

    @Test
    @DisplayName("Redesigned wind, anchor and cart drills grade the full gameplay sequence")
    void testRedesignedSequences() {
        assertEquals(List.of(DrillSignal.PLAYER_WIND_LAUNCHED, DrillSignal.PLAYER_MACE_SMASH),
                DrillRegistry.byId("WIND_LAUNCH_SMASH").sequence());
        assertEquals(List.of(DrillSignal.PLAYER_MACE_SMASH, DrillSignal.PLAYER_MACE_SMASH),
                DrillRegistry.byId("WIND_BURST_CHAIN").sequence());
        assertEquals(List.of(DrillSignal.PLAYER_ANCHOR_PLACED, DrillSignal.PLAYER_ANCHOR_CHARGED,
                        DrillSignal.PLAYER_ANCHOR_DETONATED, DrillSignal.BOT_CRYSTAL_DAMAGE, DrillSignal.PLAYER_HIT),
                DrillRegistry.byId("ANCHOR_COMBO").sequence());
        assertEquals(List.of(DrillSignal.PLAYER_CART_PLACED, DrillSignal.PLAYER_CART_DETONATED,
                        DrillSignal.BOT_CRYSTAL_DAMAGE),
                DrillRegistry.byId("INSTA_CART").sequence());
        assertEquals(List.of(DrillSignal.PLAYER_CART_PLACED, DrillSignal.PLAYER_CART_SHOT,
                        DrillSignal.BOT_CRYSTAL_DAMAGE),
                DrillRegistry.byId("CROSSBOW_CART").sequence());
    }

    @Test
    @DisplayName("Lookup is case-insensitive and unknown ids return null")
    void testLookup() {
        assertEquals(DrillRegistry.byId("STUN_SLAM"), DrillRegistry.byId("stun_slam"));
        assertNull(DrillRegistry.byId("DOES_NOT_EXIST"));
        assertNull(DrillRegistry.byId(null));
    }
}
