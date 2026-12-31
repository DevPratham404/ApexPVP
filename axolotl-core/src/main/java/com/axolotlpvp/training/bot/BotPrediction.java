package com.axolotlpvp.training.bot;

import org.jetbrains.annotations.NotNull;

/**
 * Decoded bot action plus the raw model probabilities that produced it.
 * Used by the temporary per-second diagnostics in {@link OnnxBotController}
 * and by unit tests around deterministic decoding.
 */
public record BotPrediction(
        @NotNull BotAction action,
        float[] forwardProbabilities,
        float[] strafeProbabilities,
        float[] hotbarProbabilities,
        float attackProbability,
        float temperature
) {
    public BotPrediction {
        forwardProbabilities = forwardProbabilities.clone();
        strafeProbabilities = strafeProbabilities.clone();
        hotbarProbabilities = hotbarProbabilities.clone();
    }

    @Override
    public float[] forwardProbabilities() {
        return forwardProbabilities.clone();
    }

    @Override
    public float[] strafeProbabilities() {
        return strafeProbabilities.clone();
    }

    @Override
    public float[] hotbarProbabilities() {
        return hotbarProbabilities.clone();
    }
}
