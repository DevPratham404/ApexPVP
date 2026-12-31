package com.axolotlpvp.training.bot;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Locks {@code /axelbot selfplay start} argument parsing and defaults. */
class SelfPlayConfigTest {

    private static final List<String> KNOWN = List.of("mace", "crystal", "spear", "smp");

    @Test
    void allExpandsToEveryKnownKitWithDefaults() {
        SelfPlayConfig config = SelfPlayConfig.parseStartArgs(new String[]{"all"}, KNOWN);
        assertEquals(List.of("mace", "crystal", "spear", "smp"), config.kits());
        assertEquals(20, config.matchesPerKit());
        assertEquals(1200, config.maxTicks());
        assertEquals(80, config.totalMatches());
        assertFalse(config.tierPair().isMixed());
        assertEquals("HT1:HT1", config.tierPair().label());
        assertEquals(BotTierProfile.HT1, config.tierPair().pairFor(0).first());
        assertEquals(BotTierProfile.HT1, config.tierPair().pairFor(7).second());
    }

    @Test
    void kitListIsTrimmedCanonicalizedAndDeduplicated() {
        SelfPlayConfig config = SelfPlayConfig.parseStartArgs(
                new String[]{"Mace, crystal ,mace", "100", "HT1:HT3", "600"}, KNOWN);
        assertEquals(List.of("mace", "crystal"), config.kits());
        assertEquals(100, config.matchesPerKit());
        assertEquals(200, config.totalMatches());
        assertEquals(600, config.maxTicks());
        assertEquals("HT1:HT3", config.tierPair().label());
        SelfPlayConfig.TierPair pair = config.tierPair().pairFor(13);
        assertEquals(BotTierProfile.HT1, pair.first());
        assertEquals(BotTierProfile.HT3, pair.second());
    }

    @Test
    void defaultsApplyWhenTrailingArgsAreOmittedOrBlank() {
        SelfPlayConfig config = SelfPlayConfig.parseStartArgs(
                new String[]{"mace", "5", "", "300"}, KNOWN);
        assertEquals(5, config.matchesPerKit());
        assertEquals("HT1:HT1", config.tierPair().label());
        assertEquals(300, config.maxTicks());
    }

    @Test
    void mixedTierPairRotatesAcrossVariedTiersWithoutDuplicates() {
        SelfPlayConfig config = SelfPlayConfig.parseStartArgs(
                new String[]{"mace", "3", "mixed", "900"}, KNOWN);
        assertTrue(config.tierPair().isMixed());
        assertEquals("mixed", config.tierPair().label());
        assertEquals("HT1:HT1", config.tierPair().pairFor(5).label());
        assertEquals("LT3:HT1", config.tierPair().pairFor(10).label());
        assertEquals("LT5:HT1", config.tierPair().pairFor(14).label());
        assertEquals("HT1:HT5", config.tierPair().pairFor(15).label());
        assertEquals("LT5:LT5", config.tierPair().pairFor(16).label());
        // Rotation starts over deterministically and has no duplicate pairs.
        assertEquals(config.tierPair().pairFor(0).label(), config.tierPair().pairFor(16).label());
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < 16; i++) {
            assertTrue(seen.add(config.tierPair().pairFor(i).label()), "duplicate tier pair at " + i);
        }
        // Mixed mirror tiers cover all ten tiers.
        java.util.Set<String> tiers = new java.util.HashSet<>();
        for (int i = 0; i < 10; i++) {
            SelfPlayConfig.TierPair pair = config.tierPair().pairFor(i);
            assertEquals(pair.first(), pair.second());
            tiers.add(pair.first().id());
        }
        assertEquals(10, tiers.size());
    }

    @Test
    void invalidInputsAreRejectedWithHelpfulMessages() {
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"unknown"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace,"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "0"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "-2"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "many"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "5", "HT1"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "5", "HT1:"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "5", "HT9:HT1"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "5", ":HT1"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "5", "HT1:HT1", "0"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"mace", "5", "HT1:HT1", "abc"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(
                        new String[]{"mace", "5", "HT1:HT1", "600", "extra"}, KNOWN));
        assertThrows(IllegalArgumentException.class,
                () -> SelfPlayConfig.parseStartArgs(new String[]{"all"}, List.of()));
    }
}
