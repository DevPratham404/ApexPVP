package com.axolotlpvp.practice.drills;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Refills the vanilla attack-charge ticker used by modern Paper/vanilla combat.
 *
 * <p>Since 1.21.2 the server silently drops an attack packet when the held
 * weapon has not finished charging ({@code Player#cannotAttackWithItem}). Every
 * item change (including the drill loadout being written or the player swapping
 * from an axe to a mace mid-combo) resets that ticker, which made valid drill
 * clicks vanish for the first ~0.75s after a swap. Drills should grade the
 * input the player actually performed, so the ticker is topped up right after
 * a controlled loadout write or a hotbar swap.</p>
 *
 * <p>All access is reflective and fail-safe: if the field cannot be resolved
 * the helper quietly does nothing.</p>
 */
public final class AttackCharge {

    /** Comfortably above the slowest weapon delay (axe ~1.0s = 20 ticks). */
    private static final int FULL_CHARGE_TICKS = 200;

    private static volatile boolean resolved;
    private static volatile Field tickerField;
    private static volatile Method getHandleMethod;

    private AttackCharge() {
    }

    /**
     * Tops up the attack-charge ticker of the given player. Safe to call from
     * any thread and with mocks/offline players (it simply no-ops).
     */
    public static void refill(@Nullable Player player) {
        if (player == null) {
            return;
        }
        try {
            Field field = tickerField;
            Method handleMethod = getHandleMethod;
            if (!resolved || field == null || handleMethod == null) {
                resolve(player);
                field = tickerField;
                handleMethod = getHandleMethod;
            }
            if (field == null || handleMethod == null) {
                return;
            }
            Object handle = handleMethod.invoke(player);
            if (handle != null && field.getDeclaringClass().isInstance(handle)) {
                field.setInt(handle, Math.max(field.getInt(handle), FULL_CHARGE_TICKS));
            }
        } catch (Throwable ignored) {
            // Best effort only; drills still work when the field is unavailable.
        }
    }

    private static synchronized void resolve(@Nullable Player player) {
        if (resolved) {
            return;
        }
        resolved = true;
        if (player == null) {
            return;
        }
        try {
            Method handle = null;
            for (Method candidate : player.getClass().getMethods()) {
                if (candidate.getName().equals("getHandle") && candidate.getParameterCount() == 0) {
                    handle = candidate;
                    handle.setAccessible(true);
                    break;
                }
            }
            if (handle == null) {
                return;
            }
            Object nmsPlayer = handle.invoke(player);
            if (nmsPlayer == null) {
                return;
            }
            for (Class<?> type = nmsPlayer.getClass(); type != null; type = type.getSuperclass()) {
                try {
                    Field f = type.getDeclaredField("attackStrengthTicker");
                    f.setAccessible(true);
                    tickerField = f;
                    getHandleMethod = handle;
                    return;
                } catch (NoSuchFieldException ignored) {
                    // Keep walking up the hierarchy.
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
