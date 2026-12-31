package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.RecorderSchema;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Pure skill predicate / bucket helpers shared by skills, selector and tests. */
public final class SkillConditions {

    /** Minimum ticks between any two intentional Wind Charge throws. */
    public static final int WIND_CHARGE_MIN_INTERVAL_TICKS = 24;
    /** Window after a launch/smash during which the bot counts as busy airborne. */
    public static final int WIND_CHARGE_RECENT_LAUNCH_TICKS = 50;

    private SkillConditions() {
    }

    /**
     * Shared Wind Charge gate: only throw while grounded and stationary enough
     * for a purposeful launch/reset, never during the item cooldown or the
     * minimum re-throw interval, never after this attempt already threw one,
     * and never while rising/airborne from a recent launch/Wind Burst or while
     * another wind-skill cooldown is active.
     */
    public static boolean canThrowWindCharge(boolean grounded,
                                             boolean gliding,
                                             float fallDistance,
                                             long ticksSinceLastThrow,
                                             int tierCooldownTicks,
                                             int vanillaItemCooldownTicks,
                                             boolean alreadyThrownThisAttempt,
                                             boolean recentLaunchOrBurstAirborne,
                                             boolean otherSkillCooldownActive) {
        if (!grounded || gliding || fallDistance > 0.05f) {
            return false;
        }
        if (alreadyThrownThisAttempt || recentLaunchOrBurstAirborne
                || otherSkillCooldownActive) {
            return false;
        }
        int interval = Math.max(WIND_CHARGE_MIN_INTERVAL_TICKS,
                Math.max(1, tierCooldownTicks));
        if (ticksSinceLastThrow >= 0L && ticksSinceLastThrow < interval) {
            return false;
        }
        return vanillaItemCooldownTicks <= 0;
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
     * Central melee guard: items that may only be used/placed/thrown, never
     * used for a standard melee swing. Bow/Crossbow are allowed to shoot via
     * the ranged skills but never to melee.
     */
    public static boolean blocksMeleeSwing(@Nullable Material type) {
        if (type == null || type.isAir()) {
            return false;
        }
        return switch (type) {
            case GOLDEN_APPLE, ENCHANTED_GOLDEN_APPLE, WIND_CHARGE, ENDER_PEARL,
                 POTION, SPLASH_POTION, LINGERING_POTION, MUSHROOM_STEW,
                 RABBIT_STEW, BEETROOT_SOUP, OBSIDIAN, CRYING_OBSIDIAN, END_CRYSTAL,
                 RESPAWN_ANCHOR, GLOWSTONE, TOTEM_OF_UNDYING, FIREWORK_ROCKET,
                 RAIL, POWERED_RAIL, DETECTOR_RAIL, ACTIVATOR_RAIL, TNT_MINECART,
                 FLINT_AND_STEEL, FIRE_CHARGE, COBWEB, LAVA_BUCKET, WATER_BUCKET,
                 BUCKET, BOW, CROSSBOW, SHIELD, ELYTRA -> true;
            default -> type.name().endsWith("_RAIL");
        };
    }

    /** Weapon priority index: airborne MACE, then SWORD > AXE > SPEAR/TRIDENT. */
    public static int weaponPriority(@Nullable Material type, boolean airborne) {
        if (type == null || type.isAir()) return -1;
        if (type == Material.MACE) return airborne ? 100 : 25;
        if (type.name().endsWith("_SWORD")) return 90;
        if (type.name().endsWith("_AXE")) return 80;
        if (type == Material.TRIDENT || type.name().endsWith("_SPEAR")) return 70;
        return -1;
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
        return bucketFor(obs[0], obs[2], obs[18] > 0.5f, obs[33] > 0.5f);
    }

    /**
     * Explicit bucket helper shared with episode logging so the recorded bucket
     * always matches the rounded state_features stored in the same row.
     */
    @NotNull
    public static String bucketFor(double dx, double dz,
                                   boolean enemyGround, boolean enemyBlocking) {
        double dist = Math.sqrt(dx * dx + dz * dz);
        String range = dist < 4.0 ? "close" : (dist <= 7.0 ? "mid" : "far");
        String air = enemyGround ? "grounded" : "airborne";
        String block = enemyBlocking ? "blocking" : "clear";
        return range + "_" + air + "_" + block;
    }
}
