package com.axolotlpvp.kit;

import com.axolotlpvp.profile.Rank;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A per-player, per-kit armor trim choice (material + pattern).
 *
 * <p>Trims are cosmetic only and are restricted to Iron rank and above. The selection
 * is stored as a compact {@code material:pattern} string in the player profile.</p>
 */
public record ArmorTrimSelection(@NotNull String material, @NotNull String pattern) {

    private static final List<String> FALLBACK_MATERIALS = List.of(
            "amethyst", "copper", "diamond", "emerald", "gold", "iron",
            "lapis", "netherite", "quartz", "redstone", "resin");
    private static final List<String> FALLBACK_PATTERNS = List.of(
            "bolt", "coast", "dune", "eye", "flow", "host", "raiser", "rib",
            "sentry", "shaper", "silence", "snout", "spire", "tide", "vex",
            "ward", "wayfinder", "wild");

    public ArmorTrimSelection {
        material = normalizeKey(material);
        pattern = normalizeKey(pattern);
        if (material.isEmpty() || pattern.isEmpty()) {
            throw new IllegalArgumentException("material and pattern cannot be blank");
        }
    }

    /**
     * Armor trim customization is unlocked at Iron rank (any sub-rank) and above.
     */
    public static boolean canUseTrims(@Nullable Rank rank) {
        return rank != null && rank.isAtLeast(Rank.IRON_1);
    }

    @NotNull
    private static String normalizeKey(@Nullable String raw) {
        if (raw == null) return "";
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("minecraft:")) {
            key = key.substring("minecraft:".length());
        }
        return key;
    }

    @NotNull
    public String serialize() {
        return material + ":" + pattern;
    }

    /**
     * Resolves the trim a profile is allowed to use for a kit, enforcing the Iron+ gate.
     */
    @Nullable
    public static ArmorTrimSelection forProfile(@Nullable com.axolotlpvp.profile.PlayerProfile profile,
                                                @NotNull String kitId) {
        if (profile == null || !canUseTrims(profile.getRank())) {
            return null;
        }
        return decode(profile.getArmorTrim(kitId));
    }

    @Nullable
    public static ArmorTrimSelection decode(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.trim().split(":");
        if (parts.length != 2) return null;
        String material = normalizeKey(parts[0]);
        String pattern = normalizeKey(parts[1]);
        if (material.isEmpty() || pattern.isEmpty()) return null;
        return new ArmorTrimSelection(material, pattern);
    }

    public boolean isValid() {
        return availableMaterials().contains(material) && availablePatterns().contains(pattern);
    }

    @NotNull
    public static List<String> availableMaterials() {
        try {
            List<String> keys = new ArrayList<>();
            Registry.TRIM_MATERIAL.keyStream().forEach(k -> keys.add(k.getKey()));
            if (!keys.isEmpty()) {
                Collections.sort(keys);
                return Collections.unmodifiableList(keys);
            }
        } catch (Throwable ignored) {
        }
        return FALLBACK_MATERIALS;
    }

    @NotNull
    public static List<String> availablePatterns() {
        try {
            List<String> keys = new ArrayList<>();
            Registry.TRIM_PATTERN.keyStream().forEach(k -> keys.add(k.getKey()));
            if (!keys.isEmpty()) {
                Collections.sort(keys);
                return Collections.unmodifiableList(keys);
            }
        } catch (Throwable ignored) {
        }
        return FALLBACK_PATTERNS;
    }

    @Nullable
    public TrimMaterial resolveMaterial() {
        return resolveMaterial(material);
    }

    @Nullable
    public TrimPattern resolvePattern() {
        return resolvePattern(pattern);
    }

    @Nullable
    public static TrimMaterial resolveMaterial(@Nullable String raw) {
        String key = normalizeKey(raw);
        if (key.isEmpty()) return null;
        try {
            TrimMaterial found = Registry.TRIM_MATERIAL.get(NamespacedKey.minecraft(key));
            if (found != null) return found;
        } catch (Throwable ignored) {
        }
        try {
            return switch (key) {
                case "amethyst" -> TrimMaterial.AMETHYST;
                case "copper" -> TrimMaterial.COPPER;
                case "diamond" -> TrimMaterial.DIAMOND;
                case "emerald" -> TrimMaterial.EMERALD;
                case "gold" -> TrimMaterial.GOLD;
                case "iron" -> TrimMaterial.IRON;
                case "lapis" -> TrimMaterial.LAPIS;
                case "netherite" -> TrimMaterial.NETHERITE;
                case "quartz" -> TrimMaterial.QUARTZ;
                case "redstone" -> TrimMaterial.REDSTONE;
                case "resin" -> TrimMaterial.RESIN;
                default -> null;
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static TrimPattern resolvePattern(@Nullable String raw) {
        String key = normalizeKey(raw);
        if (key.isEmpty()) return null;
        try {
            TrimPattern found = Registry.TRIM_PATTERN.get(NamespacedKey.minecraft(key));
            if (found != null) return found;
        } catch (Throwable ignored) {
        }
        try {
            return switch (key) {
                case "bolt" -> TrimPattern.BOLT;
                case "coast" -> TrimPattern.COAST;
                case "dune" -> TrimPattern.DUNE;
                case "eye" -> TrimPattern.EYE;
                case "flow" -> TrimPattern.FLOW;
                case "host" -> TrimPattern.HOST;
                case "raiser" -> TrimPattern.RAISER;
                case "rib" -> TrimPattern.RIB;
                case "sentry" -> TrimPattern.SENTRY;
                case "shaper" -> TrimPattern.SHAPER;
                case "silence" -> TrimPattern.SILENCE;
                case "snout" -> TrimPattern.SNOUT;
                case "spire" -> TrimPattern.SPIRE;
                case "tide" -> TrimPattern.TIDE;
                case "vex" -> TrimPattern.VEX;
                case "ward" -> TrimPattern.WARD;
                case "wayfinder" -> TrimPattern.WAYFINDER;
                case "wild" -> TrimPattern.WILD;
                default -> null;
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Clones one item and applies this trim when the item has armor meta.
     * Returns {@code null} when {@code source} is {@code null}.
     */
    @Nullable
    public static ItemStack applyToItem(@Nullable ItemStack source, @Nullable ArmorTrimSelection selection) {
        if (source == null) return null;
        ItemStack item = source.clone();
        if (selection == null) return item;
        TrimMaterial material = selection.resolveMaterial();
        TrimPattern pattern = selection.resolvePattern();
        if (material == null || pattern == null) return item;
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta instanceof ArmorMeta armorMeta) {
                armorMeta.setTrim(new ArmorTrim(material, pattern));
                item.setItemMeta(armorMeta);
            }
        } catch (Throwable ignored) {
        }
        return item;
    }

    /**
     * Applies the resolved trim to every trimmable armor piece in a cloned array.
     * Non-armor items and items without {@link ArmorMeta} are left untouched.
     */
    @NotNull
    public static ItemStack[] applyToArmor(@Nullable ItemStack[] armor,
                                           @Nullable TrimMaterial material,
                                           @Nullable TrimPattern pattern) {
        ItemStack[] result = new ItemStack[4];
        if (armor == null) return result;
        ArmorTrim trim = (material != null && pattern != null) ? new ArmorTrim(material, pattern) : null;
        for (int i = 0; i < 4 && i < armor.length; i++) {
            if (armor[i] == null) continue;
            ItemStack item = armor[i].clone();
            if (trim != null) {
                try {
                    ItemMeta meta = item.getItemMeta();
                    if (meta instanceof ArmorMeta armorMeta) {
                        armorMeta.setTrim(trim);
                        item.setItemMeta(armorMeta);
                    }
                } catch (Throwable ignored) {
                }
            }
            result[i] = item;
        }
        return result;
    }
}
