package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.RecorderSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks the ONNX {@code .meta.json} contract and the exact 58-column order
 * shared by the recorder and the live bot.
 */
class BotModelMetadataTest {

    private static String fixtureJson() throws Exception {
        try (InputStream in = BotModelMetadataTest.class.getResourceAsStream(
                "/com/axolotlpvp/training/bot/crystal_base.meta.json")) {
            assertNotNull(in, "missing crystal_base.meta.json test fixture");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void parsesTrainedMetadataAndOutputLayout(@TempDir Path tempDir) throws Exception {
        Path metaFile = tempDir.resolve("crystal_base.meta.json");
        Files.writeString(metaFile, fixtureJson(), StandardCharsets.UTF_8);

        BotModelMetadata meta = BotModelMetadata.parse(metaFile);

        assertEquals(1, meta.schemaVersion());
        assertEquals("crystal", meta.kit());
        assertEquals("base", meta.tier());
        assertEquals(RecorderSchema.OBSERVATION_COUNT, meta.inputDim());
        assertEquals(58, meta.inputColumns().size());
        assertEquals(List.of(RecorderSchema.OBSERVATION_COLUMNS), meta.inputColumns());
        assertTrue(meta.matchesRecorderSchema());
        assertEquals(58, meta.mean().length);
        assertEquals(58, meta.std().length);

        BotOutputLayout layout = meta.outputLayout();
        assertEquals(52, layout.totalDim());
        assertEquals(0, layout.continuousStart());
        assertEquals(7, layout.continuousEnd());
        assertEquals(7, layout.binaryStart());
        assertEquals(14, layout.binaryEnd());

        assertHead(layout.forward(), 14, new int[]{-1, 0, 1});
        assertHead(layout.strafe(), 17, new int[]{-1, 0, 1});
        assertHead(layout.hotbarSlot(), 20, new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8});
        assertHead(layout.useTargetFace(), 29, new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8});
        assertHead(layout.useTargetBlockType(), 38, new int[]{0, 1, 2, 3, 4, 5, 6, 7});
        assertHead(layout.useActionType(), 46, new int[]{0, 1, 2, 3, 4, 5});
    }

    @Test
    void normalizesInExactRecorderSchemaColumnOrder() throws Exception {
        BotModelMetadata meta = BotModelMetadata.parseJson(fixtureJson());
        String[] columns = RecorderSchema.OBSERVATION_COLUMNS;
        assertEquals(58, columns.length);

        // Build a raw observation keyed by column name so the vector's meaning
        // is anchored to RecorderSchema, not to a hand-maintained index list.
        float[] rawByColumn = new float[columns.length];
        for (int i = 0; i < columns.length; i++) {
            rawByColumn[i] = (i - 23) * 1.25f;
        }
        float[] raw = new float[58];
        for (int i = 0; i < columns.length; i++) {
            raw[java.util.Arrays.asList(columns).indexOf(meta.inputColumns().get(i))] = rawByColumn[i];
        }

        float[] normalized = meta.normalize(raw);
        float[] mean = meta.mean();
        float[] std = meta.std();
        float[] expected = new float[58];
        for (int i = 0; i < 58; i++) {
            // Same double-precision math as BotModelMetadata#normalize, cast to float.
            expected[i] = (float) (((double) raw[i] - (double) mean[i]) / (double) std[i]);
        }
        assertArrayEquals(expected, normalized, 1e-6f);

        // Continuous columns are standardized; binary/categorical columns use
        // the identity scaler and must pass through untouched in order.
        int selfGround = java.util.Arrays.asList(columns).indexOf("selfGround");
        assertEquals(17, selfGround);
        float[] passthrough = new float[58];
        passthrough[selfGround] = 1f;
        int mainItem = java.util.Arrays.asList(columns).indexOf("selfMainItem");
        passthrough[mainItem] = 4f;
        int enemyVisible = java.util.Arrays.asList(columns).indexOf("enemyVisible");
        passthrough[enemyVisible] = 1f;
        float[] normalizedPassthrough = meta.normalize(passthrough);
        assertEquals(1f, normalizedPassthrough[selfGround], 1e-6f);
        assertEquals(4f, normalizedPassthrough[mainItem], 1e-6f);
        assertEquals(1f, normalizedPassthrough[enemyVisible], 1e-6f);
        assertEquals((0f - mean[0]) / std[0], normalizedPassthrough[0], 1e-5f);
    }

    @Test
    void rejectsReorderedOrIncompleteColumns() throws Exception {
        String json = fixtureJson();
        List<String> columns = new ArrayList<>(List.of(RecorderSchema.OBSERVATION_COLUMNS));
        java.util.Collections.swap(columns, 0, 1);
        StringBuilder inputArray = new StringBuilder("[");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) inputArray.append(',');
            inputArray.append('"').append(columns.get(i)).append('"');
        }
        inputArray.append(']');

        int start = json.indexOf("\"input_columns\"");
        int arrayStart = json.indexOf('[', start);
        int arrayEnd = json.indexOf(']', arrayStart);
        String swapped = json.substring(0, arrayStart) + inputArray + json.substring(arrayEnd + 1);

        BotModelMetadata meta = BotModelMetadata.parseJson(swapped);
        assertEquals(58, meta.inputDim());
        assertFalse(meta.matchesRecorderSchema());

        BotModelMetadata valid = BotModelMetadata.parseJson(json);
        assertThrows(IllegalArgumentException.class, () -> valid.normalize(new float[57]));
    }


    @Test
    void weakTierTemperatureNeverRandomizesDiscreteMovementOrHotbar() throws Exception {
        BotModelMetadata meta = BotModelMetadata.parseJson(fixtureJson());
        BotOutputLayout layout = meta.outputLayout();
        float[] raw = new float[layout.totalDim()];
        // Clear argmax classes: forward=+1, strafe=0, hotbar=4.
        raw[layout.forward().start() + 2] = 2.5f;   // value +1
        raw[layout.forward().start() + 1] = 0.2f;   // value 0
        raw[layout.strafe().start() + 1] = 2.0f;    // value 0
        raw[layout.strafe().start() + 0] = 0.1f;
        raw[layout.hotbarSlot().start() + 4] = 1.8f; // value 4
        raw[layout.hotbarSlot().start() + 7] = 0.9f; // value 7

        BotPrediction lowSamples = new BotPrediction(
                BotAction.decode(raw, layout, 1.80f, new java.util.Random(12345L)),
                BotAction.softmax(raw, layout.forward()),
                BotAction.softmax(raw, layout.strafe()),
                BotAction.softmax(raw, layout.hotbarSlot()),
                BotAction.sigmoid(raw[layout.binaryStart() + 3]), 1.80f);
        BotAction action = lowSamples.action();

        // Even at LT5 temperature, discrete heads must be deterministic argmax.
        assertEquals(1, action.forward());
        assertEquals(0, action.strafe());
        assertEquals(4, action.hotbarSlot());
        assertTrue(lowSamples.forwardProbabilities()[2] > 0.80f);
        assertTrue(lowSamples.hotbarProbabilities()[4] > lowSamples.hotbarProbabilities()[7]);
    }

    @Test
    void attackUsesCalibratedThresholdAndExposesRawProbability() throws Exception {
        BotModelMetadata meta = BotModelMetadata.parseJson(fixtureJson());
        BotOutputLayout layout = meta.outputLayout();
        int attackLogit = layout.binaryStart() + 3;

        float[] aboveThreshold = new float[layout.totalDim()];
        aboveThreshold[attackLogit] = (float) Math.log(0.15 / 0.85); // p = 0.15
        BotAction above = BotAction.decode(aboveThreshold, layout, 1.0f, new java.util.Random(1L));
        assertTrue(above.attack(), "p=0.15 should pass the 0.10 attack threshold");
        assertEquals(0.15f, BotAction.sigmoid(aboveThreshold[attackLogit]), 1e-4f);

        float[] belowThreshold = new float[layout.totalDim()];
        belowThreshold[attackLogit] = (float) Math.log(0.05 / 0.95); // p = 0.05
        BotAction below = BotAction.decode(belowThreshold, layout, 1.0f, new java.util.Random(1L));
        assertFalse(below.attack(), "p=0.05 should stay below the 0.10 attack threshold");
    }

    private static void assertHead(BotOutputLayout.DiscreteHead head, int start, int[] values) {
        assertEquals(start, head.start());
        assertEquals(values.length, head.count());
        assertEquals(start + values.length, head.end());
        assertArrayEquals(values, head.values());
    }
}
