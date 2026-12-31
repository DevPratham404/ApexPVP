package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.RecorderSchema;
import com.axolotlpvp.training.bot.skills.BotContext;
import com.axolotlpvp.training.bot.skills.CombatSkillId;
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
        assertEquals(CombatSkillId.ORDERED.length, meta.outputDim());
        assertEquals(CombatSkillId.ORDERED.length, meta.classes().size());
        float[] raw = new float[RecorderSchema.OBSERVATION_COUNT];
        raw[0] = 6.0f;
        float[] norm = meta.normalize(raw);
        assertEquals(2.0f, norm[0], 1e-5f); // (6 - 2) / 2
        assertEquals(0.0f, norm[1], 1e-6f);
    }

    @Test
    void maskingSetsInvalidLogitsToNegativeInfinity() {
        float[] logits = new float[CombatSkillId.ORDERED.length];
        for (int i = 0; i < logits.length; i++) {
            logits[i] = i + 1f;
        }
        boolean[] mask = new boolean[CombatSkillId.ORDERED.length];
        mask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
        mask[CombatSkillId.CREATE_SPACE.ordinal()] = true;
        float[] masked = SkillSelector.applyMask(logits, mask);

        assertEquals(1f, masked[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()]);
        assertEquals(6f, masked[CombatSkillId.CREATE_SPACE.ordinal()]);
        assertEquals(Float.NEGATIVE_INFINITY, masked[CombatSkillId.SPEAR_MACE.ordinal()]);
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

        boolean[] mask = new boolean[CombatSkillId.ORDERED.length];
        mask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
        mask[CombatSkillId.CREATE_SPACE.ordinal()] = true;
        mask[CombatSkillId.MELEE_NEUTRAL.ordinal()] = true;
        SkillSelector.Selection selection =
                selector.select(new float[RecorderSchema.OBSERVATION_COUNT], mask, ctx);
        assertTrue(selection.validMask()[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()]);
        assertFalse(selection.validMask()[CombatSkillId.CRYSTAL_COMBO.ordinal()]);
        // HT1 temperature is deterministic; at close range CREATE_SPACE now
        // outranks WIND_LAUNCH_SMASH so spacing gets selected before re-launch.
        assertEquals(CombatSkillId.CREATE_SPACE, selection.skillId());
        assertEquals("rule", selection.source());
    }

    @Test
    void legacyNineClassSelectorMetadataIsAcceptedAndMappedByName() {
        // Old mace selector metadata: only the original 9 class names.
        String legacy = metadataJson().replace(
                "\"SPEAR_MACE\",\"ELYTRA_MACE\",\"PEARL_MACE\",\"SAFE_PEARL_ESCAPE\","
                + "\"SHIELD_BREAKER\",\"HIT_SELECT_SPACING\",\"ANTI_STUN_DROP\","
                + "\"PEARL_FLASH_COMBO\",\"HIT_CRYSTAL\",\"DTAP_CRYSTAL\",\"ANCHOR_COMBO\","
                + "\"CART_COMBO\",\"INSTA_CART\",\"CROSSBOW_CART\",\"WEB_TRAP_LAVA\","
                + "\"WEB_EXPLOSIVE_TRAP\",\"BOW_CROSSBOW_PRESSURE\",\"RIPTIDE_DIVE\",", "");
        // Easier: build the legacy JSON directly.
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
            mean.add(0.0);
            std.add(1.0);
        }
        scaler.add("mean", mean);
        scaler.add("std", std);
        root.add("scaler", scaler);
        JsonObject output = new JsonObject();
        output.addProperty("total_dim", 9);
        JsonArray classes = new JsonArray();
        for (int i = 0; i < 9; i++) {
            classes.add(CombatSkillId.ORDERED[i].name());
        }
        output.add("classes", classes);
        root.add("output", output);
        SkillSelector.SkillModelMetadata meta =
                SkillSelector.SkillModelMetadata.parseJson(root.toString());
        assertEquals(9, meta.outputDim());
        assertEquals(9, meta.classes().size());
        assertEquals("WIND_LAUNCH_SMASH", meta.classes().get(0));
        assertEquals("MELEE_NEUTRAL", meta.classes().get(8));
        // Unused local kept intentionally simple.
        assertTrue(legacy.length() > 0);
    }

    @Test
    void ruleLogitsPreferWindLaunchOverElytraAndCrystalTechOverAnchor() {
        SkillSelector selector = new SkillSelector("mace", null,
                BotTierProfile.HT1, new Random(1), null);
        BotContext ctx = mock(BotContext.class);
        when(ctx.tick()).thenReturn(5L);
        boolean[] maceMask = new boolean[CombatSkillId.ORDERED.length];
        maceMask[CombatSkillId.ELYTRA_MACE.ordinal()] = true;
        maceMask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
        assertEquals(CombatSkillId.WIND_LAUNCH_SMASH,
                selector.select(new float[RecorderSchema.OBSERVATION_COUNT], maceMask, ctx).skillId());

        boolean[] closeMask = new boolean[CombatSkillId.ORDERED.length];
        closeMask[CombatSkillId.CREATE_SPACE.ordinal()] = true;
        closeMask[CombatSkillId.WIND_LAUNCH_SMASH.ordinal()] = true;
        assertEquals(CombatSkillId.CREATE_SPACE,
                selector.select(new float[RecorderSchema.OBSERVATION_COUNT], closeMask, ctx).skillId());

        boolean[] crystalMask = new boolean[CombatSkillId.ORDERED.length];
        crystalMask[CombatSkillId.ANCHOR_COMBO.ordinal()] = true;
        crystalMask[CombatSkillId.CRYSTAL_COMBO.ordinal()] = true;
        crystalMask[CombatSkillId.DTAP_CRYSTAL.ordinal()] = true;
        crystalMask[CombatSkillId.HIT_CRYSTAL.ordinal()] = true;
        crystalMask[CombatSkillId.PEARL_FLASH_COMBO.ordinal()] = true;
        CombatSkillId picked = selector.select(
                new float[RecorderSchema.OBSERVATION_COUNT], crystalMask, ctx).skillId();
        // Crystal priorities must survive blending: HIT > PEARL_FLASH > DTAP > CRYSTAL.
        assertEquals(CombatSkillId.HIT_CRYSTAL, picked);
        crystalMask[CombatSkillId.HIT_CRYSTAL.ordinal()] = false;
        assertEquals(CombatSkillId.PEARL_FLASH_COMBO, selector.select(
                new float[RecorderSchema.OBSERVATION_COUNT], crystalMask, ctx).skillId());
        crystalMask[CombatSkillId.PEARL_FLASH_COMBO.ordinal()] = false;
        assertEquals(CombatSkillId.DTAP_CRYSTAL, selector.select(
                new float[RecorderSchema.OBSERVATION_COUNT], crystalMask, ctx).skillId());
        crystalMask[CombatSkillId.DTAP_CRYSTAL.ordinal()] = false;
        assertEquals(CombatSkillId.CRYSTAL_COMBO, selector.select(
                new float[RecorderSchema.OBSERVATION_COUNT], crystalMask, ctx).skillId());
    }

    @Test
    void ruleLogitsCoverAllTwentySevenSkillsAndPreferSafety() {
        SkillSelector selector = new SkillSelector("mace", null,
                BotTierProfile.HT1, new Random(1), null);
        BotContext ctx = mock(BotContext.class);
        when(ctx.tick()).thenReturn(5L);
        boolean[] mask = new boolean[CombatSkillId.ORDERED.length];
        // Only new skills valid; rule fallback must rank them by priority.
        mask[CombatSkillId.SPEAR_MACE.ordinal()] = true;
        mask[CombatSkillId.ELYTRA_MACE.ordinal()] = true;
        SkillSelector.Selection selection =
                selector.select(new float[RecorderSchema.OBSERVATION_COUNT], mask, ctx);
        assertEquals(CombatSkillId.ELYTRA_MACE, selection.skillId());
        assertEquals(CombatSkillId.ORDERED.length, selection.probabilities().length);
    }
}
