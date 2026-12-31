package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.bot.skills.CombatSkillId;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Locks episode reward math and bounded-queue CSV output. */
class SkillEpisodeRecorderTest {

    @Test
    void rewardFormulaMatchesSpec() {
        // 4*1.5 - 2*1.2 + 2.0 + 1.5 - 0.25 = 6.85
        assertEquals(6.85,
                SkillEpisodeRecorder.computeReward(4.0, 2.0, 2.0, 1.5, 0.25), 1e-9);
        assertEquals(0.0,
                SkillEpisodeRecorder.computeReward(0.0, 0.0, 0.0, 0.0, 0.0), 1e-9);
        assertEquals(-1.2,
                SkillEpisodeRecorder.computeReward(0.0, 1.0, 0.0, 0.0, 0.0), 1e-9);
    }

    @Test
    void wastePenaltyIsCappedAndHealBonusRewardsHpGain() {
        assertEquals(-SkillEpisodeRecorder.MAX_WASTE_PENALTY,
                SkillEpisodeRecorder.computeReward(0.0, 0.0, 0.0, 0.0, 51.0), 1e-9);
        assertEquals(-4.0,
                SkillEpisodeRecorder.computeReward(0.0, 0.0, 0.0, 0.0, 4.0), 1e-9);
        assertEquals(1.5,
                SkillEpisodeRecorder.computeReward(0.0, 0.0, 0.0, 0.0, 1.5, 0.0), 1e-9);
        assertEquals(1.25, SkillEpisodeRecorder.healBonusForHpGain(2.5), 1e-9);
        assertEquals(2.0, SkillEpisodeRecorder.healBonusForHpGain(20.0), 1e-9);
        assertEquals(0.0, SkillEpisodeRecorder.healBonusForHpGain(0.0), 1e-9);
    }

    @Test
    void recordWritesAsyncRow() throws Exception {
        Path dir = Files.createTempDirectory("skill-episodes-test");
        Path csv = dir.resolve("skill_episodes.csv");
        SkillEpisodeRecorder recorder = new SkillEpisodeRecorder(csv);
        try {
            boolean[] mask = new boolean[CombatSkillId.ORDERED.length];
            mask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
            mask[CombatSkillId.CREATE_SPACE.ordinal()] = true;
            assertTrue(recorder.record("mace", "HT1", "close_grounded_clear",
                    "dx:0;dz:2", CombatSkillId.WIND_LAUNCH_SMASH, mask,
                    6.85, 4.0, 2.0, 2.0, 1.5, 0.0, 0.25, 12));
        } finally {
            recorder.close();
        }
        String content = Files.readString(csv, StandardCharsets.UTF_8);
        assertTrue(content.startsWith(SkillEpisodeRecorder.HEADER));
        assertTrue(content.contains("WIND_LAUNCH_SMASH|CREATE_SPACE"));
        assertTrue(content.contains(",6.8500,"));
        assertTrue(content.contains("mace,HT1,close_grounded_clear"));
    }
}
