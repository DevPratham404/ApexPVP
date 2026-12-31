package com.axolotlpvp.practice.drills;

/**
 * Deterministic, scenario-specific drill bot routines. These are intentionally
 * much simpler than the live ONNX bot: each drill needs a reproducible partner,
 * not a full duelist.
 */
public enum DrillBotBehavior {
    /** Stands still with a genuinely raised shield until it is broken by an axe. */
    HOLD_SHIELD_STRAFE,
    /** Stands still as a stable target and only faces the player. */
    PASSIVE_STRAFE,
    /** Runs directly away from the player. */
    RETREAT_RUNNER,
    /** Stands still until it pearls sideways, then waits at the landing spot. */
    ESCAPE_PEARL_THROWER,
    /** Walks into range and swings an axe on a fixed cadence. */
    AXE_PRESSURE,
    /** Walks toward the player (used for web/lava traps) without attacking. */
    ADVANCE,
    /** Walks steadily toward the player, pushing a placed minecart along the floor. */
    CART_PUSHER
}
