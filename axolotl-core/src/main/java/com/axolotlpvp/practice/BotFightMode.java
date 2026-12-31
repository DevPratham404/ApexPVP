package com.axolotlpvp.practice;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Selectable team shapes for practice bot fights.
 */
public enum BotFightMode {
    SOLO("Solo (1v1)", "solo", 1, 0, Material.DIAMOND_SWORD),
    ONE_V_TWO("1v2", "1v2", 2, 0, Material.IRON_SWORD),
    TWO_V_TWO("2v2", "2v2", 2, 1, Material.DIAMOND_SWORD),
    THREE_V_THREE("3v3", "3v3", 3, 2, Material.NETHERITE_SWORD);

    private final String displayName;
    private final String id;
    private final int enemyBots;
    private final int allyBots;
    private final Material icon;

    BotFightMode(String displayName, String id, int enemyBots, int allyBots, Material icon) {
        this.displayName = displayName;
        this.id = id;
        this.enemyBots = enemyBots;
        this.allyBots = allyBots;
        this.icon = icon;
    }

    @NotNull public String displayName() { return displayName; }
    @NotNull public String id() { return id; }
    public int enemyBots() { return enemyBots; }
    public int allyBots() { return allyBots; }
    @NotNull public Material icon() { return icon; }
    public boolean isTeam() { return this != SOLO; }

    @Nullable
    public static BotFightMode fromId(@Nullable String raw) {
        if (raw == null) return null;
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (BotFightMode mode : values()) {
            if (mode.id.equals(normalized) || mode.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return mode;
            }
        }
        return null;
    }
}
