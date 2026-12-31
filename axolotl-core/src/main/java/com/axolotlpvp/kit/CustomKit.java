package com.axolotlpvp.kit;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A player-owned personal kit captured from their inventory.
 *
 * <p>Custom kits are stored per profile in {@code axolotl_player_custom_kits}, are
 * capped at {@link #MAX_CUSTOM_KITS} per player, and must never reuse an
 * official kit id. They are intentionally kept out of {@link KitManager}'s
 * official roster so ranked queues and drills stay on the official kits.</p>
 */
public final class CustomKit {

    public static final int MAX_CUSTOM_KITS = 5;
    private static final int MAIN_SIZE = 36;
    private static final int ARMOR_SIZE = 4;
    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]{1,16}");
    private static final String FORMAT_VERSION = "v1";

    private final String id;
    private final String displayName;
    private final ItemStack[] mainContents;
    private final ItemStack[] armorContents;
    private final ItemStack offHand;

    public CustomKit(@NotNull String id,
                     @NotNull String displayName,
                     @NotNull ItemStack[] mainContents,
                     @NotNull ItemStack[] armorContents,
                     @Nullable ItemStack offHand) {
        this.id = Objects.requireNonNull(id, "id cannot be null").toLowerCase(Locale.ROOT);
        this.displayName = Objects.requireNonNull(displayName, "displayName cannot be null");
        this.mainContents = copyItems(mainContents, MAIN_SIZE);
        this.armorContents = copyItems(armorContents, ARMOR_SIZE);
        this.offHand = normalize(offHand);
    }

    public static boolean isValidId(@Nullable String raw) {
        return raw != null && VALID_ID.matcher(raw).matches();
    }

    /**
     * Strips MiniMessage/legacy formatting characters and trims to a safe display
     * label so player-authored names cannot inject clickable/hover components.
     */
    @NotNull
    public static String sanitizeDisplayName(@Nullable String raw, @NotNull String fallbackId) {
        String cleaned = raw == null ? "" : raw.replaceAll("<[^>]*>", "")
                .replace('\u00A7', ' ').replace('&', ' ').trim();
        cleaned = cleaned.replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) {
            cleaned = fallbackId;
        }
        if (cleaned.length() > 32) {
            cleaned = cleaned.substring(0, 32).trim();
        }
        if (cleaned.isEmpty()) {
            cleaned = "custom";
        }
        return cleaned;
    }

    @NotNull
    public static CustomKit fromPlayer(@NotNull String id,
                                       @NotNull String displayName,
                                       @NotNull Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        ItemStack[] main = new ItemStack[MAIN_SIZE];
        if (contents != null) {
            System.arraycopy(contents, 0, main, 0, Math.min(contents.length, MAIN_SIZE));
        }
        return new CustomKit(id, displayName, main,
                player.getInventory().getArmorContents(),
                player.getInventory().getItemInOffHand());
    }

    @NotNull
    public String getId() {
        return id;
    }

    @NotNull
    public String getDisplayName() {
        return displayName;
    }

    public boolean isEmpty() {
        for (ItemStack stack : mainContents) {
            if (stack != null) return false;
        }
        for (ItemStack stack : armorContents) {
            if (stack != null) return false;
        }
        return offHand == null;
    }

    @NotNull
    public CustomKit withDisplayName(@NotNull String newDisplayName) {
        return new CustomKit(id, newDisplayName, mainContents, armorContents, offHand);
    }

    @NotNull
    public Kit toKit() {
        ItemStack icon = mainContents[0] != null ? mainContents[0].clone() : new ItemStack(Material.DIAMOND_SWORD);
        KitRules rules = new KitRules(false, true, false, false);
        return new Kit(id, displayName, icon, mainContents, armorContents, offHand,
                Collections.emptyList(), rules, true, null);
    }

    /**
     * Serializes this kit into a single TEXT column value:
     * {@code v1|main|armor|offhand}, each slot encoded as base64 of
     * {@link ItemStack#serializeAsBytes()} (empty token for an empty slot).
     */
    @NotNull
    public String serialize() {
        return FORMAT_VERSION + "|" + encodeArray(mainContents) + "|" + encodeArray(armorContents)
                + "|" + encodeItem(offHand);
    }

    @Nullable
    public static CustomKit deserialize(@NotNull String id,
                                        @NotNull String displayName,
                                        @Nullable String serialized) {
        if (serialized == null || serialized.isBlank()) return null;
        String[] parts = serialized.split("\\|", -1);
        if (parts.length != 4 || !FORMAT_VERSION.equals(parts[0])) return null;
        try {
            ItemStack[] main = decodeArray(parts[1], MAIN_SIZE);
            ItemStack[] armor = decodeArray(parts[2], ARMOR_SIZE);
            ItemStack offHand = decodeItem(parts[3]);
            return new CustomKit(id, displayName, main, armor, offHand);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String encodeArray(ItemStack[] items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(encodeItem(items[i]));
        }
        return sb.toString();
    }

    private static String encodeItem(@Nullable ItemStack item) {
        ItemStack normalized = normalize(item);
        if (normalized == null) return "";
        return Base64.getEncoder().encodeToString(normalized.serializeAsBytes());
    }

    private static ItemStack[] decodeArray(String raw, int size) {
        ItemStack[] result = new ItemStack[size];
        if (raw == null || raw.isEmpty()) return result;
        String[] tokens = raw.split(",", -1);
        for (int i = 0; i < size && i < tokens.length; i++) {
            result[i] = decodeItem(tokens[i]);
        }
        return result;
    }

    @Nullable
    private static ItemStack decodeItem(@Nullable String token) {
        if (token == null || token.isEmpty()) return null;
        byte[] bytes = Base64.getDecoder().decode(token);
        if (bytes.length == 0) return null;
        return normalize(ItemStack.deserializeBytes(bytes));
    }

    private static ItemStack[] copyItems(@Nullable ItemStack[] source, int size) {
        ItemStack[] result = new ItemStack[size];
        if (source == null) return result;
        for (int i = 0; i < size && i < source.length; i++) {
            result[i] = normalize(source[i]);
        }
        return result;
    }

    @Nullable
    private static ItemStack normalize(@Nullable ItemStack item) {
        if (item == null) return null;
        if (item.getType() == null || item.getType().isAir()) return null;
        return item.clone();
    }
}
