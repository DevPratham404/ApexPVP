package com.axolotlpvp.integration.vexbot;

import com.axolotlpvp.training.bot.BotTierProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("VexBot bridge static mappings and generated identifiers")
class VexBotBridgeTest {

    @Test
    @DisplayName("Bot tiers map to ordered VexBot difficulty presets")
    void testDifficultyPresets() {
        assertEquals("EASY", VexBotBridge.difficultyPreset(BotTierProfile.LT5));
        assertEquals("EASY", VexBotBridge.difficultyPreset(BotTierProfile.LT4));
        assertEquals("MEDIUM", VexBotBridge.difficultyPreset(BotTierProfile.LT3));
        assertEquals("MEDIUM", VexBotBridge.difficultyPreset(BotTierProfile.LT2));
        assertEquals("HARD", VexBotBridge.difficultyPreset(BotTierProfile.LT1));
        assertEquals("EXPERT", VexBotBridge.difficultyPreset(BotTierProfile.HT1));
        assertEquals("PERFECT", VexBotBridge.difficultyPreset(BotTierProfile.HT2));
        assertEquals("PERFECT", VexBotBridge.difficultyPreset(BotTierProfile.HT5));
    }

    @Test
    @DisplayName("Play styles are chosen per practice kit")
    void testPlayStyles() {
        assertEquals("AGGRESSIVE", VexBotBridge.playStyleForKit("mace"));
        assertEquals("AGGRESSIVE", VexBotBridge.playStyleForKit("crystal"));
        assertEquals("AGGRESSIVE", VexBotBridge.playStyleForKit("spear"));
        assertEquals("AGGRESSIVE", VexBotBridge.playStyleForKit("sword"));
        assertEquals("BALANCED", VexBotBridge.playStyleForKit("smp"));
        assertEquals("AGGRESSIVE", VexBotBridge.playStyleForKit(null));
    }

    @Test
    @DisplayName("Generated bot names are unique and valid for VexBot")
    void testBotNames() {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String name = VexBotBridge.nextBotName("AxolotlBot-with spaces!");
            assertTrue(name.matches("[A-Za-z0-9_]{1,16}"), "invalid bot name: " + name);
            assertTrue(names.add(name), "duplicate bot name: " + name);
        }
    }

    @Test
    @DisplayName("Generated team names are unique, ASCII and bounded")
    void testTeamNames() {
        Set<String> names = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String name = VexBotBridge.nextTeamName("A");
            assertTrue(name.matches("[A-Za-z0-9_]{1,16}"), "invalid team name: " + name);
            assertTrue(names.add(name), "duplicate team name: " + name);
        }
    }
}
