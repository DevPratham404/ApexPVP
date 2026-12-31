package com.axolotlpvp.practice.drills;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.axolotlpvp.practice.drills.DrillSignal.*;

/**
 * Canonical first-wave drill catalog. Every entry grades a real ordered
 * sequence of gameplay signals and is playable against a deterministic bot.
 */
public final class DrillRegistry {

    private static final Map<String, DrillDefinition> BY_ID;
    private static final Map<DrillCategory, List<DrillDefinition>> BY_CATEGORY;
    private static final List<DrillDefinition> ALL;

    static {
        List<DrillDefinition> all = new ArrayList<>();

        // ── Mace ──────────────────────────────────────────────────────────
        all.add(def("STUN_SLAM", "Stun Slam", "You start falling with an axe and mace. Break the bot's raised shield with the axe, then land a falling mace smash.",
                DrillCategory.MACE, "mace", Material.MACE, DrillBotBehavior.HOLD_SHIELD_STRAFE,
                List.of(PLAYER_AXE_HIT_SHIELD, PLAYER_MACE_SMASH), 5, 8_000L));
        all.add(def("WIND_LAUNCH_SMASH", "Wind Launch Smash", "Wind charge your own feet to launch into the air, then land a falling mace smash on the bot.",
                DrillCategory.MACE, "mace", Material.WIND_CHARGE, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_WIND_LAUNCHED, PLAYER_MACE_SMASH), 5, 10_000L));
        all.add(def("WIND_BURST_CHAIN", "Wind Burst Chain", "Land a falling mace smash on the bot, bounce back up with Wind Burst, and smash again.",
                DrillCategory.MACE, "mace", Material.WIND_CHARGE, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_MACE_SMASH, PLAYER_MACE_SMASH), 5, 12_000L));
        all.add(def("ELYTRA_MACE", "Elytra Mace", "You start airborne with an elytra and mace. Take off and land a mace hit while gliding.",
                DrillCategory.MACE, "elytra-mace", Material.ELYTRA, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_ELYTRA_GLIDE, PLAYER_MACE_HIT), 5, 10_000L));
        all.add(def("PEARL_MACE", "Pearl Mace", "Throw an ender pearl, then land a mace hit after teleporting in.",
                DrillCategory.MACE, "mace", Material.ENDER_PEARL, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_PEARL_THROWN, PLAYER_MACE_HIT), 5, 8_000L));

        // ── Crystal & Anchor ──────────────────────────────────────────────
        all.add(def("HIT_CRYSTAL", "Hit Crystal", "Damage your placed end crystal and catch the bot in the explosion.",
                DrillCategory.CRYSTAL_ANCHOR, "crystal", Material.END_CRYSTAL, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_CRYSTAL_HIT, BOT_CRYSTAL_DAMAGE), 5, 8_000L));
        all.add(def("DTAP_CRYSTAL", "Double-Tap Crystal", "Place and hit two end crystals in sequence.",
                DrillCategory.CRYSTAL_ANCHOR, "crystal", Material.OBSIDIAN, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_CRYSTAL_PLACED, PLAYER_CRYSTAL_HIT, PLAYER_CRYSTAL_PLACED, PLAYER_CRYSTAL_HIT), 5, 10_000L));
        all.add(def("ANCHOR_COMBO", "Anchor Combo", "Place a respawn anchor, charge it with glowstone, detonate it on the bot, then land a follow-up hit.",
                DrillCategory.CRYSTAL_ANCHOR, "crystal", Material.RESPAWN_ANCHOR, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_ANCHOR_PLACED, PLAYER_ANCHOR_CHARGED, PLAYER_ANCHOR_DETONATED, BOT_CRYSTAL_DAMAGE, PLAYER_HIT), 5, 12_000L));
        all.add(def("PEARL_FLASH_COMBO", "Pearl Flash Combo", "Pearl toward the bot, place and hit a crystal, then land a melee hit.",
                DrillCategory.CRYSTAL_ANCHOR, "crystal", Material.ENDER_PEARL, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_PEARL_THROWN, PLAYER_CRYSTAL_PLACED, PLAYER_CRYSTAL_HIT, PLAYER_HIT), 5, 12_000L));

        // ── Cart & Spear ──────────────────────────────────────────────────
        all.add(def("LUNGE_SWAP", "Lunge Swap", "Lunge with the spear to close the gap, then swap to the mace and land a hit.",
                DrillCategory.CART_SPEAR, "spear-mace", Material.NETHERITE_SPEAR, DrillBotBehavior.RETREAT_RUNNER,
                List.of(PLAYER_RIPTIDE, PLAYER_MACE_HIT), 5, 10_000L));
        all.add(def("INSTA_CART", "Insta Cart", "Place a rail and TNT minecart in front of the advancing bot, then hit the moving cart with your sword to prime it right next to the bot.",
                DrillCategory.CART_SPEAR, "cart", Material.TNT_MINECART, DrillBotBehavior.CART_PUSHER,
                List.of(PLAYER_CART_PLACED, PLAYER_CART_DETONATED, BOT_CRYSTAL_DAMAGE), 5, 10_000L));
        all.add(def("CROSSBOW_CART", "Crossbow Cart", "Load your crossbow, place a rail and TNT minecart in front of the advancing bot, then shoot the moving cart to prime it right next to the bot.",
                DrillCategory.CART_SPEAR, "cart", Material.CROSSBOW, DrillBotBehavior.CART_PUSHER,
                List.of(PLAYER_CART_PLACED, PLAYER_CART_SHOT, BOT_CRYSTAL_DAMAGE), 5, 10_000L));

        // ── Sword & Shield ────────────────────────────────────────────────
        all.add(def("SHIELD_BREAKER", "Shield Breaker", "Break the bot's raised shield with an axe and follow up with a hit.",
                DrillCategory.SWORD_SHIELD, "sword", Material.NETHERITE_AXE, DrillBotBehavior.HOLD_SHIELD_STRAFE,
                List.of(PLAYER_AXE_HIT_SHIELD, PLAYER_HIT), 5, 8_000L));
        all.add(def("ANTI_STUN_DROP", "Anti-Stun Drop", "Keep your shield down through the bot's axe swing — blocking into the stun fails the rep — then land a counter-hit.",
                DrillCategory.SWORD_SHIELD, "sword", Material.SHIELD, DrillBotBehavior.AXE_PRESSURE,
                List.of(BOT_AXE_SWING, PLAYER_HIT), 5, 8_000L));
        all.add(def("HIT_SELECT_SPACING", "Hit-Select Spacing", "Hit the bot, create more than four blocks of space, then re-enter and hit again.",
                DrillCategory.SWORD_SHIELD, "sword", Material.DIAMOND_SWORD, DrillBotBehavior.PASSIVE_STRAFE,
                List.of(PLAYER_HIT, PLAYER_SPACED_OUT, PLAYER_HIT), 5, 10_000L));

        // ── Movement & Utility ────────────────────────────────────────────
        all.add(def("PEARL_CATCH", "Pearl Catch", "The bot pearls away. Catch up with your pearl and wind charge, then land a hit.",
                DrillCategory.MOVEMENT_UTILITY, "mace", Material.ENDER_PEARL, DrillBotBehavior.ESCAPE_PEARL_THROWER,
                List.of(BOT_PEARL_THROWN, PLAYER_PEARL_THROWN, PLAYER_HIT), 5, 10_000L));
        all.add(def("WEB_TRAP_LAVA", "Web Trap Lava", "Trap the advancing bot in a cobweb, pour lava, and burn it.",
                DrillCategory.MOVEMENT_UTILITY, "smp", Material.COBWEB, DrillBotBehavior.ADVANCE,
                List.of(PLAYER_WEB_PLACED, PLAYER_LAVA_PLACED, BOT_FIRE_DAMAGE), 5, 12_000L));
        all.add(def("SAFE_PEARL_ESCAPE", "Safe Pearl Escape", "Escape the axe pressure with an ender pearl and land safely at distance.",
                DrillCategory.MOVEMENT_UTILITY, "mace", Material.ENDER_PEARL, DrillBotBehavior.AXE_PRESSURE,
                List.of(PLAYER_PEARL_THROWN, PLAYER_SAFE_PEARL_LANDING), 5, 10_000L));

        Map<String, DrillDefinition> byId = new LinkedHashMap<>();
        Map<DrillCategory, List<DrillDefinition>> byCategory = new EnumMap<>(DrillCategory.class);
        for (DrillCategory category : DrillCategory.values()) {
            byCategory.put(category, new ArrayList<>());
        }
        for (DrillDefinition definition : all) {
            if (byId.put(definition.id(), definition) != null) {
                throw new IllegalStateException("Duplicate drill id " + definition.id());
            }
            byCategory.get(definition.category()).add(definition);
        }
        BY_ID = Collections.unmodifiableMap(byId);
        Map<DrillCategory, List<DrillDefinition>> immutableCategories = new EnumMap<>(DrillCategory.class);
        for (Map.Entry<DrillCategory, List<DrillDefinition>> entry : byCategory.entrySet()) {
            immutableCategories.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        BY_CATEGORY = Collections.unmodifiableMap(immutableCategories);
        ALL = List.copyOf(all);
    }

    private DrillRegistry() {
    }

    private static DrillDefinition def(String id, String displayName, String description,
                                       DrillCategory category, String kitId, Material icon,
                                       DrillBotBehavior behavior, List<DrillSignal> sequence,
                                       int reps, long timeoutMillis) {
        return new DrillDefinition(id, displayName, description, category, kitId, icon, behavior, sequence, reps, timeoutMillis);
    }

    @NotNull
    public static List<DrillDefinition> all() {
        return ALL;
    }

    @NotNull
    public static List<DrillDefinition> byCategory(@NotNull DrillCategory category) {
        return BY_CATEGORY.getOrDefault(category, List.of());
    }

    @Nullable
    public static DrillDefinition byId(@Nullable String id) {
        if (id == null) {
            return null;
        }
        return BY_ID.get(id.trim().toUpperCase(Locale.ROOT));
    }

    @NotNull
    public static List<String> ids() {
        return List.copyOf(BY_ID.keySet());
    }
}
