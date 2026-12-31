package com.axolotlpvp.practice.drills;

/**
 * Atomic, event-derived actions a drill can grade. The listener translates real
 * Bukkit events into these signals; the session never guesses based on ticks.
 */
public enum DrillSignal {
    /** A generic melee hit landed on the drill bot. */
    PLAYER_HIT,
    /** An axe hit landed while the drill bot was holding a shield. */
    PLAYER_AXE_HIT_SHIELD,
    /** A mace hit landed while the player was falling. */
    PLAYER_MACE_SMASH,
    /** A mace hit landed while the player was airborne or gliding. */
    PLAYER_MACE_HIT,
    /** A wind charge fired by the player damaged the drill bot. */
    PLAYER_WIND_CHARGE_HIT,
    /** The player's own wind charge burst beside them and launched them upward. */
    PLAYER_WIND_LAUNCHED,
    /** The player started gliding with an elytra. */
    PLAYER_ELYTRA_GLIDE,
    /** The player threw an ender pearl. */
    PLAYER_PEARL_THROWN,
    /** The player landed from an ender pearl at least eight blocks from the bot. */
    PLAYER_SAFE_PEARL_LANDING,
    /** The player placed an end crystal. */
    PLAYER_CRYSTAL_PLACED,
    /** The player damaged an end crystal. */
    PLAYER_CRYSTAL_HIT,
    /** An explosion damaged the drill bot. */
    BOT_CRYSTAL_DAMAGE,
    /** The player placed a respawn anchor. */
    PLAYER_ANCHOR_PLACED,
    /** The player charged a respawn anchor with glowstone. */
    PLAYER_ANCHOR_CHARGED,
    /** A respawn anchor detonated. */
    PLAYER_ANCHOR_DETONATED,
    /** The player placed a minecart. */
    PLAYER_CART_PLACED,
    /** A minecart or its TNT payload detonated. */
    PLAYER_CART_DETONATED,
    /** The player shot a minecart with a projectile. */
    PLAYER_CART_SHOT,
    /** The player used a riptide/lunge dash. */
    PLAYER_RIPTIDE,
    /** The player placed a cobweb. */
    PLAYER_WEB_PLACED,
    /** The player placed lava. */
    PLAYER_LAVA_PLACED,
    /** The drill bot took fire damage. */
    BOT_FIRE_DAMAGE,
    /** The player moved more than four blocks away from the bot. */
    PLAYER_SPACED_OUT,
    /** The drill bot threw an ender pearl. */
    BOT_PEARL_THROWN,
    /** The drill bot swung an axe at the player. */
    BOT_AXE_SWING
}
