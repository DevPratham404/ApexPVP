package com.axolotlpvp.training.bot;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Random;

/**
 * Decoded 52-float behavior-cloning model output.
 *
 * <p>Continuous values are raw regressions, binary flags come from sigmoid
 * logits, and discrete heads come from softmax logits mapped back to the
 * schema label values (e.g. forward -1/0/1, hotbarSlot 0..8).</p>
 */
public record BotAction(
        float outDeltaYaw,
        float outDeltaPitch,
        float useTargetDx,
        float useTargetDy,
        float useTargetDz,
        float damageDealt,
        float damageTaken,
        boolean jump,
        boolean sprint,
        boolean sneak,
        boolean attack,
        boolean useItemOrPlace,
        boolean hit,
        boolean crit,
        int forward,
        int strafe,
        int hotbarSlot,
        int useTargetFace,
        int useTargetBlockType,
        int useActionType
) {

    /** Expected output width of every trained base model. */
    public static final int OUTPUT_DIM = 52;

    /**
     * Binarised attack probability threshold. The attack label is very rare
     * (~2% of ticks), so the calibrated sigmoid sits well below 0.5 even when
     * the model is confident relative to its base rate. A 0.5 threshold made
     * the bot never attack; 0.10 restores useful recall without spamming.
     */
    public static final float ATTACK_SIGMOID_THRESHOLD = 0.10f;

    /**
     * Decodes a raw ONNX output row using metadata offsets.
     *
     * <p>Discrete heads ({@code forward}, {@code strafe}, {@code hotbarSlot},
     * etc.) are ALWAYS decoded by argmax. Temperature-based sampling of these
     * heads made weak tiers walk and swap hotbar slots randomly every tick,
     * even though the highest-probability class was sensible. Only binary
     * flags still use {@code Bernoulli(sigmoid(logit / temperature))} when
     * {@code temperature > 1} and a RNG is supplied.</p>
     */
    @NotNull
    public static BotAction decode(@NotNull float[] raw,
                                   @NotNull BotOutputLayout layout,
                                   float temperature,
                                   @Nullable Random random) {
        if (raw == null || raw.length < layout.totalDim()) {
            throw new IllegalArgumentException("Expected at least " + layout.totalDim()
                    + " ONNX outputs, got " + (raw == null ? "null" : raw.length));
        }
        float temp = (Float.isFinite(temperature) && temperature > 0.05f) ? temperature : 1.0f;
        boolean stochastic = random != null && temp > 1.0001f;

        int c = layout.continuousStart();
        float outDeltaYaw = finiteOrZero(raw[c]);
        float outDeltaPitch = finiteOrZero(raw[c + 1]);
        float useTargetDx = finiteOrZero(raw[c + 2]);
        float useTargetDy = finiteOrZero(raw[c + 3]);
        float useTargetDz = finiteOrZero(raw[c + 4]);
        float damageDealt = finiteOrZero(raw[c + 5]);
        float damageTaken = finiteOrZero(raw[c + 6]);

        int b = layout.binaryStart();
        boolean jump = decodeBinary(raw[b], temp, random, stochastic, 0.5);
        boolean sprint = decodeBinary(raw[b + 1], temp, random, stochastic, 0.5);
        boolean sneak = decodeBinary(raw[b + 2], temp, random, stochastic, 0.5);
        boolean attack = decodeBinary(raw[b + 3], temp, random, stochastic, ATTACK_SIGMOID_THRESHOLD);
        boolean useItemOrPlace = decodeBinary(raw[b + 4], temp, random, stochastic, 0.5);
        boolean hit = decodeBinary(raw[b + 5], temp, random, stochastic, 0.5);
        boolean crit = decodeBinary(raw[b + 6], temp, random, stochastic, 0.5);

        int forward = decodeDiscrete(raw, layout.forward());
        int strafe = decodeDiscrete(raw, layout.strafe());
        int hotbarSlot = decodeDiscrete(raw, layout.hotbarSlot());
        int useTargetFace = decodeDiscrete(raw, layout.useTargetFace());
        int useTargetBlockType = decodeDiscrete(raw, layout.useTargetBlockType());
        int useActionType = decodeDiscrete(raw, layout.useActionType());

        return new BotAction(
                outDeltaYaw, outDeltaPitch, useTargetDx, useTargetDy, useTargetDz,
                damageDealt, damageTaken,
                jump, sprint, sneak, attack, useItemOrPlace, hit, crit,
                forward, strafe, hotbarSlot, useTargetFace, useTargetBlockType, useActionType);
    }

    @NotNull
    public static BotAction decode(@NotNull float[] raw, @NotNull BotOutputLayout layout) {
        return decode(raw, layout, 1.0f, null);
    }

    private static boolean decodeBinary(float rawLogit, float temperature,
                                        @Nullable Random random, boolean stochastic,
                                        double threshold) {
        double logit = finiteOrZero(rawLogit) / temperature;
        if (!Double.isFinite(logit)) {
            logit = 0.0;
        }
        logit = Math.max(-30.0, Math.min(30.0, logit));
        double p = 1.0 / (1.0 + Math.exp(-logit));
        if (stochastic && random != null) {
            return random.nextDouble() < p;
        }
        return p >= threshold;
    }

    /** Deterministic argmax over a discrete softmax head's raw logits. */
    private static int decodeDiscrete(float[] raw, BotOutputLayout.DiscreteHead head) {
        int start = head.start();
        int count = head.count();
        int bestIndex = 0;
        float best = finiteOrZero(raw[start]);
        for (int i = 1; i < count; i++) {
            float value = finiteOrZero(raw[start + i]);
            if (value > best) {
                best = value;
                bestIndex = i;
            }
        }
        return head.valueAt(bestIndex);
    }

    /** Raw softmax probabilities (temperature 1.0) for diagnostics/tests. */
    @NotNull
    public static float[] softmax(float[] raw, BotOutputLayout.DiscreteHead head) {
        int start = head.start();
        int count = head.count();
        double max = Double.NEGATIVE_INFINITY;
        double[] scaled = new double[count];
        for (int i = 0; i < count; i++) {
            double logit = finiteOrZero(raw[start + i]);
            scaled[i] = logit;
            if (logit > max) {
                max = logit;
            }
        }
        double sum = 0.0;
        for (int i = 0; i < count; i++) {
            double e = Math.exp(scaled[i] - max);
            scaled[i] = e;
            sum += e;
        }
        float[] probabilities = new float[count];
        for (int i = 0; i < count; i++) {
            probabilities[i] = (float) (scaled[i] / sum);
        }
        return probabilities;
    }

    /** Raw sigmoid probability (temperature 1.0) for diagnostics/tests. */
    public static float sigmoid(float rawLogit) {
        double logit = finiteOrZero(rawLogit);
        logit = Math.max(-30.0, Math.min(30.0, logit));
        return (float) (1.0 / (1.0 + Math.exp(-logit)));
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0f;
    }
}
