package com.apexpvp.training.bot;

import com.apexpvp.training.RecorderSchema;
import com.apexpvp.training.bot.skills.BotContext;
import com.apexpvp.training.bot.skills.CombatSkillId;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Locks skill selector metadata parsing, masking, softmax and rule fallback. */
class SkillSelectorTest {

    private static String metadataJson() {
        JsonObject root = new JsonObject();
        root.addProperty("kit", "mace");
        JsonArray cols = new JsonArray();
        for (String c : RecorderSchema.OBSERVATION_COLUMNS) {
            cols.add(c);
        }
        root.add("input_columns", cols);
        JsonObject scaler = new JsonObject();
        JsonArray mean = new JsonArray();
        JsonArray std = new JsonArray();
        for (int i = 0; i < RecorderSchema.OBSERVATION_COUNT; i++) {
            mean.add(i == 0 ? 2.0 : 0.0);
            std.add(i == 0 ? 2.0 : 1.0);
        }
        scaler.add("mean", mean);
        scaler.add("std", std);
        root.add("scaler", scaler);
        JsonObject output = new JsonObject();
        output.addProperty("total_dim", CombatSkillId.ORDERED.length);
        JsonArray classes = new JsonArray();
        for (CombatSkillId id : CombatSkillId.ORDERED) {
            classes.add(id.name());
        }
        output.add("classes", classes);
        root.add("output", output);
        return root.toString();
    }

    @Test
    void parsesSkillMetadataAndNormalizesLikeRecorder() {
        SkillSelector.SkillModelMetadata meta =
                SkillSelector.SkillModelMetadata.parseJson(metadataJson());
        assertEquals("mace", meta.kit());
        assertEquals(9, meta.outputDim());
        assertEquals(CombatSkillId.ORDERED.length, meta.classes().size());
        float[] raw = new float[RecorderSchema.OBSERVATION_COUNT];
        raw[0] = 6.0f;
        float[] norm = meta.normalize(raw);
        assertEquals(2.0f, norm[0], 1e-5f); // (6 - 2) / 2
        assertEquals(0.0f, norm[1], 1e-6f);
    }

    @Test
    void maskingSetsInvalidLogitsToNegativeInfinity() {
        float[] logits = {1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f};
        boolean[] mask = new boolean[9];
        mask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
        mask[CombatSkillId.CREATE_SPACE.ordinal()] = true;
        float[] masked = SkillSelector.applyMask(logits, mask);

        assertEquals(1f, masked[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()]);
        assertEquals(6f, masked[CombatSkillId.CREATE_SPACE.ordinal()]);
        assertEquals(Float.NEGATIVE_INFINITY,
                masked[CombatSkillId.MELEE_NEUTRAL.ordinal()]);
        float[] probs = SkillSelector.softmax(masked, 0.85f);
        assertEquals(1.0f, probs[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()]
                + probs[CombatSkillId.CREATE_SPACE.ordinal()], 1e-5f);
        assertEquals(0.0f, probs[CombatSkillId.MELEE_NEUTRAL.ordinal()], 1e-6f);
        assertTrue(probs[CombatSkillId.CREATE_SPACE.ordinal()]
                > probs[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()]);
    }

    @Test
    void ruleFallbackRespectsValidMask() {
        SkillSelector selector = new SkillSelector("mace", null,
                BotTierProfile.HT1, new Random(1), null);
        assertFalse(selector.isModelAvailable());
        BotContext ctx = mock(BotContext.class);
        when(ctx.tick()).thenReturn(5L);

        boolean[] mask = new boolean[9];
        mask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
        mask[CombatSkillId.CREATE_SPACE.ordinal()] = true;
        mask[CombatSkillId.MELEE_NEUTRAL.ordinal()] = true;
        SkillSelector.Selection selection =
                selector.select(new float[RecorderSchema.OBSERVATION_COUNT], mask, ctx);
        assertTrue(selection.validMask()[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()]);
        assertFalse(selection.validMask()[CombatSkillId.CRYSTAL_COMBO.ordinal()]);
        // HT1 temperature is deterministic; WIND_LAUNCH_SMASH outranks CREATE_SPACE.
        assertEquals(CombatSkillId.WIND_LAUNCH_SMASH, selection.skillId());
        assertEquals("rule", selection.source());
    }
}
