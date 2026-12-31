package com.axolotlpvp.kit;

import com.axolotlpvp.profile.PlayerProfile;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Per-player, per-kit armor trim choices, one optional trim per armor piece.
 *
 * <p>Serialized in the profile as {@code helmet=gold:vex;chestplate=iron:ward}.
 * Legacy single-trim values such as {@code gold:vex} are decoded as that trim
 * applied to all four pieces so existing rows keep working.</p>
 */
public final class KitArmorTrims {

    public enum ArmorPiece {
        HELMET("helmet", "Helmet", 3),
        CHESTPLATE("chestplate", "Chestplate", 2),
        LEGGINGS("leggings", "Leggings", 1),
        BOOTS("boots", "Boots", 0);

        private final String key;
        private final String displayName;
        private final int armorSlot;

        ArmorPiece(@NotNull String key, @NotNull String displayName, int armorSlot) {
            this.key = key;
            this.displayName = displayName;
            this.armorSlot = armorSlot;
        }

        @NotNull
        public String getKey() {
            return key;
        }

        @NotNull
        public String getDisplayName() {
            return displayName;
        }

        /**
         * Index in Bukkit's armor contents array: boots, leggings, chestplate, helmet.
         */
        public int getArmorSlot() {
            return armorSlot;
        }

        @Nullable
        public static ArmorPiece parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            for (ArmorPiece piece : values()) {
                if (piece.key.equals(normalized) || piece.name().equalsIgnoreCase(normalized)) {
                    return piece;
                }
            }
            return switch (normalized) {
                case "helm", "head" -> HELMET;
                case "chest", "chestplate", "body" -> CHESTPLATE;
                case "legs", "leggings", "pants" -> LEGGINGS;
                case "boot", "boots", "feet" -> BOOTS;
                default -> null;
            };
        }
    }

    private final Map<ArmorPiece, ArmorTrimSelection> selections;

    public KitArmorTrims() {
        this.selections = new EnumMap<>(ArmorPiece.class);
    }

    public KitArmorTrims(@Nullable Map<ArmorPiece, ArmorTrimSelection> source) {
        this.selections = new EnumMap<>(ArmorPiece.class);
        if (source != null) {
            for (Map.Entry<ArmorPiece, ArmorTrimSelection> entry : source.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    this.selections.put(entry.getKey(), entry.getValue());
                }
            }
        }
    }

    @NotNull
    public static KitArmorTrims empty() {
        return new KitArmorTrims();
    }

    public boolean isEmpty() {
        return selections.isEmpty();
    }

    public int size() {
        return selections.size();
    }

    @Nullable
    public ArmorTrimSelection get(@Nullable ArmorPiece piece) {
        return piece == null ? null : selections.get(piece);
    }

    @NotNull
    public KitArmorTrims with(@NotNull ArmorPiece piece, @NotNull ArmorTrimSelection selection) {
        Map<ArmorPiece, ArmorTrimSelection> copy = new EnumMap<>(ArmorPiece.class);
        copy.putAll(selections);
        copy.put(piece, selection);
        return new KitArmorTrims(copy);
    }

    @NotNull
    public KitArmorTrims without(@NotNull ArmorPiece piece) {
        Map<ArmorPiece, ArmorTrimSelection> copy = new EnumMap<>(ArmorPiece.class);
        copy.putAll(selections);
        copy.remove(piece);
        return new KitArmorTrims(copy);
    }

    @NotNull
    public Map<ArmorPiece, ArmorTrimSelection> asMap() {
        return Collections.unmodifiableMap(new EnumMap<>(selections));
    }

    @NotNull
    public String serialize() {
        StringBuilder sb = new StringBuilder();
        for (ArmorPiece piece : ArmorPiece.values()) {
            ArmorTrimSelection selection = selections.get(piece);
            if (selection == null) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(piece.getKey()).append('=').append(selection.serialize());
        }
        return sb.toString();
    }

    @NotNull
    public static KitArmorTrims deserialize(@Nullable String raw) {
        KitArmorTrims result = new KitArmorTrims();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        String trimmed = raw.trim();
        if (trimmed.indexOf('=') < 0) {
            // Legacy single-trim value: apply it to every piece.
            ArmorTrimSelection legacy = ArmorTrimSelection.decode(trimmed);
            if (legacy != null) {
                for (ArmorPiece piece : ArmorPiece.values()) {
                    result.selections.put(piece, legacy);
                }
            }
            return result;
        }
        for (String token : trimmed.split(";")) {
            int eq = token.indexOf('=');
            if (eq <= 0 || eq >= token.length() - 1) continue;
            ArmorPiece piece = ArmorPiece.parse(token.substring(0, eq));
            if (piece == null) continue;
            ArmorTrimSelection selection = ArmorTrimSelection.decode(token.substring(eq + 1));
            if (selection != null) {
                result.selections.put(piece, selection);
            }
        }
        return result;
    }

    /**
     * Resolves the trims a profile is allowed to use for a kit, enforcing the Iron+ gate.
     * Returns {@code null} when no trims should be applied.
     */
    @Nullable
    public static KitArmorTrims forProfile(@Nullable PlayerProfile profile, @NotNull String kitId) {
        if (profile == null || !ArmorTrimSelection.canUseTrims(profile.getRank())) {
            return null;
        }
        KitArmorTrims decoded = deserialize(profile.getArmorTrim(kitId));
        return decoded.isEmpty() ? null : decoded;
    }

    /**
     * Returns a cloned 4-slot armor array with each piece's chosen trim applied.
     */
    @NotNull
    public ItemStack[] applyToArmor(@Nullable ItemStack[] armor) {
        ItemStack[] result = new ItemStack[4];
        if (armor == null) return result;
        for (int i = 0; i < 4 && i < armor.length; i++) {
            if (armor[i] != null) {
                result[i] = armor[i].clone();
            }
        }
        for (Map.Entry<ArmorPiece, ArmorTrimSelection> entry : selections.entrySet()) {
            int slot = entry.getKey().getArmorSlot();
            if (slot >= 0 && slot < result.length && result[slot] != null) {
                ItemStack trimmed = ArmorTrimSelection.applyToItem(result[slot], entry.getValue());
                if (trimmed != null) {
                    result[slot] = trimmed;
                }
            }
        }
        return result;
    }

    /**
     * Lightweight map view used by the trim picker draft holder.
     */
    @NotNull
    public Map<String, String> describePieces() {
        Map<String, String> out = new LinkedHashMap<>();
        for (ArmorPiece piece : ArmorPiece.values()) {
            ArmorTrimSelection selection = selections.get(piece);
            if (selection != null) {
                out.put(piece.getKey(), selection.serialize());
            }
        }
        return out;
    }
}
