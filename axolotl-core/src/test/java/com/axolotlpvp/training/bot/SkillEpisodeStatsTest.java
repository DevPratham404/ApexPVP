package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.bot.skills.CombatSkillId;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Locks defensive skill_episodes.csv aggregation used by {@code /axelbot episodes}. */
class SkillEpisodeStatsTest {

    private static final String HEADER = String.join(",", SkillEpisodeStats.EXPECTED_HEADER);

    private static String row(String kit, String tier, String bucket, String skill,
                              double reward, double waste) {
        return String.join(",", kit, tier, bucket,
                "dx:1.00;dy:0.00;dz:1.00;dist:1.41",
                skill, "MELEE_NEUTRAL|" + skill,
                Double.toString(reward), "1.000", "0.500", "0.000", "0.000",
                "0.000", Double.toString(waste), "10");
    }

    @Test
    void missingFileIsSafeAndReported() {
        SkillEpisodeStats.Result result = SkillEpisodeStats.read(
                Path.of("/tmp/definitely-missing-axolotl-skill-episodes.csv"), null);
        assertFalse(result.filePresent());
        assertEquals(0, result.totalRows());
        assertTrue(result.skills().isEmpty());
        assertFalse(result.warnings().isEmpty());
        assertTrue(result.warnings().get(0).contains("not found"));
    }

    @Test
    void emptyAndHeaderOnlyFilesAreSafe() throws Exception {
        Path dir = Files.createTempDirectory("axolotl-episode-stats");
        Path empty = dir.resolve("empty.csv");
        Files.writeString(empty, "");
        SkillEpisodeStats.Result emptyResult = SkillEpisodeStats.read(empty, null);
        assertTrue(emptyResult.filePresent());
        assertEquals(0, emptyResult.totalRows());
        assertEquals(0, emptyResult.malformedRows());
        assertTrue(emptyResult.skills().isEmpty());

        Path headerOnly = dir.resolve("header.csv");
        Files.writeString(headerOnly, HEADER + "\n\n");
        SkillEpisodeStats.Result headerResult = SkillEpisodeStats.read(headerOnly, null);
        assertTrue(headerResult.filePresent());
        assertEquals(0, headerResult.totalRows());
        assertEquals(0, headerResult.malformedRows());
        assertTrue(headerResult.skills().isEmpty());
    }

    @Test
    void malformedAndNonFiniteRowsAreCountedAndSkipped() {
        String csv = String.join("\n",
                HEADER,
                row("mace", "HT1", "close_grounded_clear", "MELEE_NEUTRAL", -0.25, 0.25),
                "mace,HT1,too,few,columns",
                "mace,HT1,close_grounded_clear,state,MELEE_NEUTRAL,mask,notanumber,0,0,0,0,0,5",
                "mace,HT1,close_grounded_clear,state,MELEE_NEUTRAL,mask,NaN,0,0,0,0,0,5",
                "mace,HT1,close_grounded_clear,state,MELEE_NEUTRAL,mask,1.0,Infinity,0,0,0,0,5",
                "mace,HT1,close_grounded_clear,state,MELEE_NEUTRAL,mask,0.5,0,0,0,0,0,badticks",
                "mace,HT1,close_grounded_clear,state,WIND_LAUNCH_SMASH,mask,3.5,1.0,0,0,0,0.5,20");
        SkillEpisodeStats.Result result = SkillEpisodeStats.aggregateText(csv, null);
        assertEquals(2, result.totalRows());
        assertEquals(3, result.malformedRows());
        assertEquals(2, result.nonFiniteRows());
        assertEquals(2, result.skills().size());
        // Rewards: -0.25 and 3.5 -> mean 1.625; one positive of two -> 50%.
        assertEquals(1.625, result.avgReward(), 1e-9);
        assertEquals(1, result.positiveRows());
        assertEquals(1, result.negativeRows());
        assertEquals(0, result.zeroRows());

        SkillEpisodeStats.SkillSummary wind = result.skills().stream()
                .filter(s -> s.skill().equals("WIND_LAUNCH_SMASH")).findFirst().orElseThrow();
        assertEquals(1, wind.count());
        assertEquals(3.5, wind.avgReward(), 1e-9);
        assertEquals(3.5, wind.minReward(), 1e-9);
        assertEquals(3.5, wind.maxReward(), 1e-9);
        assertEquals(100.0, wind.positivePercent(), 1e-9);
        assertEquals(0.5, wind.avgWastePenalty(), 1e-9);
        assertEquals(50.0, wind.sharePercent(), 1e-9);
    }

    @Test
    void aggregatesPerKitPerSkillAndWarnsOnDominanceLowSampleAndMissingSkills() {
        List<String> lines = new java.util.ArrayList<>();
        lines.add(HEADER);
        // 8 mace rows dominated by MELEE_NEUTRAL; 2 crystal rows split across skills.
        for (int i = 0; i < 7; i++) {
            lines.add(row("mace", "HT1", "close_grounded_clear", "MELEE_NEUTRAL", -0.25, 0.25));
        }
        lines.add(row("mace", "HT1", "mid_grounded_clear", "WIND_LAUNCH_SMASH", 2.0, 0.75));
        lines.add(row("crystal", "HT3", "close_airborne_clear", "CRYSTAL_COMBO", 4.0, 0.0));
        lines.add(row("crystal", "HT3", "far_airborne_blocking", "RETREAT_HEAL", -1.0, 1.0));
        SkillEpisodeStats.Result result = SkillEpisodeStats.aggregate(lines, null);

        assertEquals(10, result.totalRows());
        assertEquals(8L, result.kitCounts().get("mace"));
        assertEquals(2L, result.kitCounts().get("crystal"));
        assertEquals(8L, result.tierCounts().get("HT1"));
        assertEquals(2L, result.tierCounts().get("HT3"));
        assertEquals(4, result.bucketCounts().size());
        assertEquals(4, result.skills().size());
        // Sorted by count descending.
        assertEquals("MELEE_NEUTRAL", result.skills().get(0).skill());
        assertEquals(7, result.skills().get(0).count());
        assertEquals(70.0, result.skills().get(0).sharePercent(), 1e-9);
        assertFalse(result.skills().get(0).isDominant()); // exactly 70% is not >70%
        assertEquals(1, result.topSkills(1).size());

        assertTrue(result.warnings().stream().anyMatch(w -> w.startsWith("Low sample: MELEE_NEUTRAL")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.startsWith("Missing expected skills")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("CRYSTAL_COMBO")));
        assertFalse(result.warnings().stream().anyMatch(w -> w.startsWith("Dominance:")));

        SkillEpisodeStats.Result filtered = SkillEpisodeStats.aggregate(lines, "CRYSTAL");
        assertEquals(2, filtered.totalRows());
        assertEquals(2L, filtered.kitCounts().get("crystal"));
        assertFalse(filtered.kitCounts().containsKey("mace"));
        assertEquals(2, filtered.skills().size());
        // 1 negative of 2 -> 50% positive.
        SkillEpisodeStats.SkillSummary crystalCombo = filtered.skills().stream()
                .filter(s -> s.skill().equals("CRYSTAL_COMBO")).findFirst().orElseThrow();
        assertEquals(100.0, crystalCombo.positivePercent(), 1e-9);
        SkillEpisodeStats.SkillSummary retreat = filtered.skills().stream()
                .filter(s -> s.skill().equals("RETREAT_HEAL")).findFirst().orElseThrow();
        assertEquals(0.0, retreat.positivePercent(), 1e-9);

        SkillEpisodeStats.Result unknownFilter = SkillEpisodeStats.aggregate(lines, "smp");
        assertEquals(0, unknownFilter.totalRows());
        assertTrue(unknownFilter.warnings().stream()
                .anyMatch(w -> w.contains("No valid episode rows found for kit 'smp'")));
    }

    @Test
    void dominanceWarnsAboveSeventyPercentAndUnknownSkillsAreFlagged() {
        List<String> lines = new java.util.ArrayList<>();
        lines.add(HEADER);
        for (int i = 0; i < 8; i++) {
            lines.add(row("mace", "HT1", "close_grounded_clear", "MELEE_NEUTRAL", 1.0, 0.0));
        }
        lines.add(row("mace", "HT1", "close_grounded_clear", "MY_CUSTOM_SKILL", 1.0, 0.0));
        lines.add(row("mace", "HT1", "close_grounded_clear", "MY_CUSTOM_SKILL", 1.0, 0.0));
        SkillEpisodeStats.Result result = SkillEpisodeStats.aggregate(lines, null);
        assertEquals(10, result.totalRows());
        SkillEpisodeStats.SkillSummary top = result.skills().get(0);
        assertEquals("MELEE_NEUTRAL", top.skill());
        assertEquals(80.0, top.sharePercent(), 1e-9);
        assertTrue(top.isDominant());
        assertTrue(result.warnings().stream().anyMatch(w -> w.startsWith("Dominance:")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.startsWith("Unknown skill labels")));
        assertEquals(27, CombatSkillId.ORDERED.length);
    }

    @Test
    void csvSplittingKeepsQuotedCommasAndEscapedQuotes() {
        List<String> fields = SkillEpisodeStats.splitCsv("a,\"b,c\",\"d\"\"e\",");
        assertEquals(List.of("a", "b,c", "d\"e", ""), fields);
    }
}
