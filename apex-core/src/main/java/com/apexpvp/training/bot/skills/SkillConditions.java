package com.apexpvp.training.bot.skills;

import com.apexpvp.training.RecorderSchema;
import org.jetbrains.annotations.NotNull;

/** Pure skill predicate / bucket helpers shared by skills, selector and tests. */
public final class SkillConditions {

    private SkillConditions() {
    }

    /**
     * Grounded Mace hits are suppressed whenever the bot has Wind Charges (or a
     * Sword/Axe available). In that state the selector must pick a macro skill
     * such as {@code WIND_LAUNCH_SMASH} or {@code CREATE_SPACE} instead of
     * standing on the ground spamming Mace swings.
     */
    public static boolean maceMeleeSuppressed(boolean maceKit,
                                              boolean grounded,
                                              double dist,
                                              boolean hasWindCharge,
                                              boolean hasSwordOrAxe) {
        return maceKit && grounded && dist < 4.0 && (hasWindCharge || hasSwordOrAxe);
    }

    /**
     * Context bucket used by the online bandit bias. Observation indices follow
     * the 58-column {@link RecorderSchema} contract.
     */
    @NotNull
    public static String bucketFor(@NotNull float[] obs) {
        if (obs == null || obs.length < 58) {
            return "mid_grounded_clear";
        }
        double dx = obs[0];
        double dz = obs[2];
        double dist = Math.sqrt(dx * dx + dz * dz);
        String range = dist < 4.0 ? "close" : (dist <= 7.0 ? "mid" : "far");
        String air = obs[18] > 0.5f ? "grounded" : "airborne";
        String block = obs[33] > 0.5f ? "blocking" : "clear";
        return range + "_" + air + "_" + block;
    }
}
