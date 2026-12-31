package com.axolotlpvp.training;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Documents the yaw conventions the behavior-cloning model was trained on.
 *
 * <p>Minecraft yaw is {@code toDegrees(atan2(-dx, dz))}: South (+Z) is 0,
 * West (-X) is 90, North (-Z) is +/-180, East (+X) is -90. A bot aiming at a
 * target has a near-zero delta between its own yaw and that bearing.
 *
 * <p>{@code ObservationExtractor#targetYawDelta} is a different quantity: it
 * is the enemy's facing minus the bot's facing, wrapped to [-180, 180]. Two
 * players facing each other head-on therefore produce ~180 degrees even when
 * both are aimed perfectly at one another. Existing CSV data and ONNX models
 * were recorded with this meaning, so it must not be "fixed" to a bearing
 * without re-recording/retraining.
 */
class ObservationYawConventionTest {

    private static final double EPS = 1e-3;

    private static Location at(double x, double z) {
        return new Location(null, x, 64.0, z);
    }

    @Test
    void aimTowardUsesMinecraftCardinalYawConvention() {
        Location self = at(0, 0);

        // Target due North (-Z): Minecraft yaw 180 (or -180).
        assertEquals(180.0, Math.abs(HybridCombatRuntime.aimToward(self, at(0, -1))[0]), EPS);
        // Target due South (+Z): yaw 0.
        assertEquals(0.0, HybridCombatRuntime.aimToward(self, at(0, 1))[0], EPS);
        // Target due East (+X): yaw -90.
        assertEquals(-90.0, HybridCombatRuntime.aimToward(self, at(1, 0))[0], EPS);
        // Target due West (-X): yaw 90.
        assertEquals(90.0, HybridCombatRuntime.aimToward(self, at(-1, 0))[0], EPS);
    }

    @Test
    void aimDeltaIsZeroWhenBotYawMatchesTargetBearing() {
        Location self = at(0, 0);
        Location[] targets = {at(0, -1), at(0, 1), at(1, 0), at(-1, 0)};
        double[] selfYaws = {180.0, 0.0, -90.0, 90.0};

        for (int i = 0; i < targets.length; i++) {
            float desiredYaw = HybridCombatRuntime.aimToward(self, targets[i])[0];
            double aimDelta = ObservationExtractor.wrapDegrees(desiredYaw - selfYaws[i]);
            assertEquals(0.0, aimDelta, EPS,
                    "aim delta should be ~0 for cardinal target " + i);
        }
    }

    @Test
    void targetYawDeltaIsEnemyFacingMinusSelfFacing() {
        // Head-on along the Z axis: bot faces North (180), enemy faces South (0).
        // This is the value observed in BOTDBG logs and is expected (~+/-180),
        // not a sign flip in ObservationExtractor.
        assertEquals(-180.0,
                ObservationExtractor.wrapDegrees(0.0 - 180.0), EPS);
        assertEquals(180.0, Math.abs(
                ObservationExtractor.wrapDegrees(179.8 - (-0.2))), EPS);

        // Head-on along the X axis: bot faces East (-90), enemy faces West (90).
        assertEquals(180.0, Math.abs(
                ObservationExtractor.wrapDegrees(90.0 - (-90.0))), EPS);

        // Both facing the same direction: delta 0.
        assertEquals(0.0,
                ObservationExtractor.wrapDegrees(45.0 - 45.0), EPS);

        // Enemy 90 degrees to the bot's right: delta +90.
        assertEquals(90.0,
                ObservationExtractor.wrapDegrees(90.0 - 0.0), EPS);
    }
}
