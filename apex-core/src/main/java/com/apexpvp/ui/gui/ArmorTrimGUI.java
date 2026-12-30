package com.apexpvp.ui.gui;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.kit.ArmorTrimSelection;
import com.apexpvp.kit.Kit;
import com.apexpvp.profile.PlayerProfile;
import com.apexpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Two-step per-player armor trim picker (material → pattern) opened from the
 * personal kit layout editor or {@code /kit trim <kit>}. Iron rank or above is
 * required both to open the picker and to save a selection.
 */
public class ArmorTrimGUI implements Listener {

    public enum Stage { MATERIAL, PATTERN }

    public static final class ArmorTrimGUIHolder implements InventoryHolder {
        private final String kitId;
        private final Stage stage;
        private final String pendingMaterial;
        private final Map<Integer, String> slotKeys;
        private Inventory inventory;

        public ArmorTrimGUIHolder(@NotNull String kitId, @NotNull Stage stage,
                                  @Nullable String pendingMaterial, @NotNull Map<Integer, String> slotKeys) {
            this.kitId = Objects.requireNonNull(kitId, "kitId cannot be null");
            this.stage = Objects.requireNonNull(stage, "stage cannot be null");
            this.pendingMaterial = pendingMaterial;
            this.slotKeys = new HashMap<>(slotKeys);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @NotNull
        public String getKitId() {
            return kitId;
        }

        @NotNull
        public Stage getStage() {
            return stage;
        }

        @Nullable
        public String getPendingMaterial() {
            return pendingMaterial;
        }

        @Nullable
        public String keyAt(int slot) {
            return slotKeys.get(slot);
        }
    }

    private static final int[] MATERIAL_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22};
    private static final int[] PATTERN_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31};
    private static final int SLOT_BACK = 45;
    private static final int SLOT_RESET = 48;
    private static final int SLOT_CLOSE = 49;

    private final ApexPvPPlugin plugin;

    public ArmorTrimGUI(@NotNull ApexPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    public void open(@NotNull Player player, @NotNull Kit kit) {
        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(player, "<red>Profile data not loaded.");
            return;
        }
        if (!ArmorTrimSelection.canUseTrims(profile.getRank())) {
            TextUtil.sendPrefixed(player, "<red>Armor trims are only available to <gold>Iron</gold> rank and above.");
            return;
        }
        openMaterial(player, kit);
    }

    private void openMaterial(@NotNull Player player, @NotNull Kit kit) {
        List<String> materials = ArmorTrimSelection.availableMaterials();
        Map<Integer, String> slotKeys = new HashMap<>();
        ArmorTrimGUIHolder holder = new ArmorTrimGUIHolder(kit.getId(), Stage.MATERIAL, null, slotKeys);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.parse("<dark_gray>Armor Trim » <yellow>Material</yellow> » " + kit.getDisplayName()));
        holder.setInventory(inv);
        fill(inv);

        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        ArmorTrimSelection current = profile != null ? ArmorTrimSelection.decode(profile.getArmorTrim(kit.getId())) : null;

        for (int i = 0; i < materials.size() && i < MATERIAL_SLOTS.length; i++) {
            String key = materials.get(i);
            int slot = MATERIAL_SLOTS[i];
            slotKeys.put(slot, key);
            inv.setItem(slot, materialButton(key, current));
        }

        if (current != null) {
            inv.setItem(SLOT_BACK, navButton(Material.LIME_DYE, "<green>Current: <yellow>"
                    + capitalize(current.material()) + " / " + capitalize(current.pattern()) + "</yellow>",
                    List.of(TextUtil.parse("<gray>Pick a material to change it.</gray>"))));
        } else {
            inv.setItem(SLOT_BACK, navButton(Material.GRAY_DYE, "<gray>No trim selected for this kit</gray>",
                    List.of(TextUtil.parse("<gray>Pick a material to begin.</gray>"))));
        }
        inv.setItem(SLOT_RESET, navButton(Material.BARRIER, "<red><bold>REMOVE TRIM</bold></red>",
                List.of(TextUtil.parse("<gray>Click to clear your trim for this kit.</gray>"))));
        inv.setItem(SLOT_CLOSE, navButton(Material.ARROW, "<yellow>Close</yellow>",
                List.of(TextUtil.parse("<gray>Return without changing.</gray>"))));
        player.openInventory(inv);
    }

    private void openPattern(@NotNull Player player, @NotNull Kit kit, @NotNull String material) {
        List<String> patterns = ArmorTrimSelection.availablePatterns();
        Map<Integer, String> slotKeys = new HashMap<>();
        ArmorTrimGUIHolder holder = new ArmorTrimGUIHolder(kit.getId(), Stage.PATTERN, material, slotKeys);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.parse("<dark_gray>Armor Trim » <yellow>Pattern</yellow> » " + kit.getDisplayName()));
        holder.setInventory(inv);
        fill(inv);

        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        ArmorTrimSelection current = profile != null ? ArmorTrimSelection.decode(profile.getArmorTrim(kit.getId())) : null;

        for (int i = 0; i < patterns.size() && i < PATTERN_SLOTS.length; i++) {
            String key = patterns.get(i);
            int slot = PATTERN_SLOTS[i];
            slotKeys.put(slot, key);
            inv.setItem(slot, patternButton(key, material, current));
        }
        inv.setItem(SLOT_BACK, navButton(Material.ARROW, "<yellow>« Back to Materials</yellow>",
                List.of(TextUtil.parse("<gray>Material selected: <gold>" + capitalize(material) + "</gold>"))));
        inv.setItem(SLOT_RESET, navButton(Material.BARRIER, "<red><bold>REMOVE TRIM</bold></red>",
                List.of(TextUtil.parse("<gray>Click to clear your trim for this kit.</gray>"))));
        inv.setItem(SLOT_CLOSE, navButton(Material.BARRIER, "<yellow>Cancel</yellow>",
                List.of(TextUtil.parse("<gray>Close without saving.</gray>"))));
        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ArmorTrimGUIHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        Kit kit = plugin.getKitManager().getKit(holder.getKitId());
        if (kit == null) {
            player.closeInventory();
            return;
        }

        if (slot == SLOT_CLOSE) {
            player.closeInventory();
            return;
        }
        if (slot == SLOT_RESET) {
            plugin.getProfileManager().resetArmorTrim(player.getUniqueId(), kit.getId());
            try {
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.2f);
            } catch (Throwable ignored) {}
            TextUtil.sendPrefixed(player, "<yellow>Armor trim removed for <gold>" + kit.getDisplayName() + "</gold>.");
            player.closeInventory();
            return;
        }
        if (slot == SLOT_BACK) {
            if (holder.getStage() == Stage.PATTERN) {
                openMaterial(player, kit);
            } else {
                player.closeInventory();
            }
            return;
        }

        String key = holder.keyAt(slot);
        if (key == null) return;

        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null || !ArmorTrimSelection.canUseTrims(profile.getRank())) {
            TextUtil.sendPrefixed(player, "<red>Armor trims are only available to <gold>Iron</gold> rank and above.");
            player.closeInventory();
            return;
        }

        if (holder.getStage() == Stage.MATERIAL) {
            try {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
            } catch (Throwable ignored) {}
            openPattern(player, kit, key);
            return;
        }

        String material = holder.getPendingMaterial();
        if (material == null) {
            openMaterial(player, kit);
            return;
        }
        ArmorTrimSelection selection = new ArmorTrimSelection(material, key);
        if (!selection.isValid()) {
            TextUtil.sendPrefixed(player, "<red>That trim combination is not available.");
            return;
        }
        profile.setArmorTrim(kit.getId(), selection.serialize());
        plugin.getProfileManager().saveProfile(profile);
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        } catch (Throwable ignored) {}
        TextUtil.sendPrefixed(player, "<green>Armor trim saved for <gold>" + kit.getDisplayName()
                + "</gold>: <yellow>" + capitalize(selection.material()) + "</yellow> / <yellow>"
                + capitalize(selection.pattern()) + "</yellow>.");
        player.closeInventory();
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof ArmorTrimGUIHolder) {
            event.setCancelled(true);
        }
    }

    private static ItemStack materialButton(@NotNull String key, @Nullable ArmorTrimSelection current) {
        Material icon = switch (key) {
            case "amethyst" -> Material.AMETHYST_SHARD;
            case "copper" -> Material.COPPER_INGOT;
            case "diamond" -> Material.DIAMOND;
            case "emerald" -> Material.EMERALD;
            case "gold" -> Material.GOLD_INGOT;
            case "iron" -> Material.IRON_INGOT;
            case "lapis" -> Material.LAPIS_LAZULI;
            case "netherite" -> Material.NETHERITE_INGOT;
            case "quartz" -> Material.QUARTZ;
            case "redstone" -> Material.REDSTONE;
            case "resin" -> Material.RESIN_BRICK;
            default -> Material.PAPER;
        };
        List<Component> lore = new ArrayList<>();
        if (current != null && current.material().equals(key)) {
            lore.add(TextUtil.parse("<green>Currently selected material</green>"));
        }
        lore.add(TextUtil.parse("<gray>Click to choose a pattern.</gray>"));
        return item(icon, "<yellow><bold>" + capitalize(key) + "</bold></yellow>", lore);
    }

    private static ItemStack patternButton(@NotNull String key, @NotNull String material, @Nullable ArmorTrimSelection current) {
        Material icon = Material.matchMaterial(key.toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE");
        if (icon == null) icon = Material.PAPER;
        List<Component> lore = new ArrayList<>();
        lore.add(TextUtil.parse("<gray>Material: <gold>" + capitalize(material) + "</gold>"));
        if (current != null && current.material().equals(material) && current.pattern().equals(key)) {
            lore.add(TextUtil.parse("<green>Currently selected pattern</green>"));
        }
        lore.add(TextUtil.parse("<green>Click to apply this trim.</green>"));
        return item(icon, "<yellow><bold>" + capitalize(key) + "</bold></yellow>", lore);
    }

    private static ItemStack navButton(Material material, String name, List<Component> lore) {
        return item(material, name, lore);
    }

    private static ItemStack item(Material material, String name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(name));
            meta.lore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static void fill(Inventory inv) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }

    private static String capitalize(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }
}
