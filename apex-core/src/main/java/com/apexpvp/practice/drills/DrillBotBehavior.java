package com.apexpvp.practice.drills;

/**
 * Deterministic, scenario-specific drill bot routines. These are intentionally
 * much simpler than the live ONNX bot: each drill needs a reproducible partner,
 * not a full duelist.
 */
public enum DrillBotBehavior {
    /** Holds a shield up and strafes side to side. */
    HOLD_SHIELD_STRAFE,
    /** Strafes around the player without attacking. */
    PASSIVE_STRAFE,
    /** Runs directly away from the player. */
    RETREAT_RUNNER,
    /** Runs away and periodically throws ender pearls. */
    ESCAPE_PEARL_THROWER,
    /** Walks into range and swings an axe on a fixed cadence. */
    AXE_PRESSURE
}
