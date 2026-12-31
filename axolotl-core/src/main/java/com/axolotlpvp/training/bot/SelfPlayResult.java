package com.axolotlpvp.training.bot;

import org.jetbrains.annotations.NotNull;

/** Summary of one automated bot-vs-bot self-play duel. */
public record SelfPlayResult(
        @NotNull String kit,
        @NotNull BotTierProfile tierA,
        @NotNull BotTierProfile tierB,
        int winnerTeam,
        int ticks,
        double damageDealtA,
        double damageTakenA,
        double damageDealtB,
        double damageTakenB,
        long episodes,
        @NotNull String reason) {

    public boolean isDraw() {
        return winnerTeam != 0 && winnerTeam != 1;
    }

    @NotNull
    public String winnerLabel() {
        return switch (winnerTeam) {
            case 0 -> "botA";
            case 1 -> "botB";
            default -> "draw";
        };
    }
}
