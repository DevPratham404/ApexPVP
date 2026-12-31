package com.axolotlpvp.ui.gui.admin;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Admin Arenas List GUI.
 * Shows all arenas with visual status (Enabled vs Maintenance), allowing admins to pick an arena to edit.
 */
public class AdminArenaListGUI implements Listener {

    public static final class ArenaListHolder implements InventoryHolder {
        private final boolean deleteMode;
        private Inventory inventory;

        public ArenaListHolder(boolean deleteMode) {
            this.deleteMode = deleteMode;
        }

        public boolean isDeleteMode() {
            return deleteMode;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey arenaKey;

    public AdminArenaListGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.arenaKey = new NamespacedKey(plugin, "admin_arena_id");
    }

    public void open(@NotNull Player player) {
        open(player, false);
    }

    public void open(@NotNull Player player, boolean deleteMode) {
        if (!player.hasPermission("axolotlpvp.arena.admin")) {
            TextUtil.sendPrefixed(player, "<red>You lack permissions to configure arenas.");
            return;
        }

        if (Bukkit.getServer() == null) return;

        ArenaListHolder holder = new ArenaListHolder(deleteMode);
        String menuTitle = deleteMode
                ? "<dark_red>Admin Editor » Delete Arenas"
                : "<dark_gray>Admin Editor » Manage Arenas";
        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.parse(menuTitle));
        holder.setInventory(inv);

        // Fill border
        ItemStack border = new ItemStack(deleteMode ? Material.RED_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta bMeta = border.getItemMeta();
        if (bMeta != null) {
            bMeta.displayName(Component.empty());
            border.setItemMeta(bMeta);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, border);
        }

        int slot = 0;
        for (ArenaTemplate template : plugin.getArenaManager().getAllTemplates()) {
            if (slot >= 45) break;

            boolean enabled = template.isEnabled();
            Material mat = null;
            if (template.getIconMaterial() != null) {
                mat = Material.matchMaterial(template.getIconMaterial());
            }
            if (mat == null) {
                mat = getArenaIcon(template.getId());
            }

            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse("<gold><bold>" + template.getDisplayName() + "</bold></gold> <dark_gray>(" + template.getId() + ")</dark_gray>"));
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                String typeBadge = template.isPrebuilt()
                        ? "<gradient:#FFAA00:#FF5555>[Prebuilt Arena]</gradient>"
                        : "<gradient:#00FFAA:#00AAFF>[Custom Map]</gradient>";
                lore.add(TextUtil.parse("<gray>Type: " + typeBadge));
                lore.add(TextUtil.parse("<gray>Status: " + (enabled ? "<green><bold>✔ ENABLED</bold></green>" : "<red><bold>✖ MAINTENANCE</bold></red>")));
                int width = template.getRelativeBounds().getMaxX() - template.getRelativeBounds().getMinX();
                int length = template.getRelativeBounds().getMaxZ() - template.getRelativeBounds().getMinZ();
                lore.add(TextUtil.parse("<gray>Dimensions: <white>" + width + "x" + length + " blocks</white>"));
                lore.add(TextUtil.parse("<gray>Regeneration: " + (template.isRegeneration() ? "<green>ACTIVE</green>" : "<red>DISABLED</red>")));
                String modes = template.getAllowedModes().isEmpty() ? "ALL MODES" : String.join(", ", template.getAllowedModes());
                lore.add(TextUtil.parse("<gray>Allowed Modes: <yellow>" + modes + "</yellow>"));
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                if (deleteMode) {
                    lore.add(TextUtil.parse("<red><bold>DELETE MODE</bold></red>"));
                    lore.add(TextUtil.parse("<gray>Shift-Click to permanently remove this arena.</gray>"));
                    if (template.isPrebuilt()) {
                        lore.add(TextUtil.parse("<dark_red>Prebuilt arena — removed from arenas.yml.</dark_red>"));
                    } else {
                        lore.add(TextUtil.parse("<dark_red>Imported arena — schematic file is kept.</dark_red>"));
                    }
                } else {
                    lore.add(TextUtil.parse("<yellow>▶ Left-Click:</yellow> <white>Open Detailed Editor</white>"));
                    lore.add(TextUtil.parse("<gold>▶ Right-Click:</gold> <yellow>Quick-Toggle Active/Maintenance</yellow>"));
                }
                meta.lore(lore);

                if (enabled && !deleteMode) {
                    meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                    meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
                }

                meta.getPersistentDataContainer().set(arenaKey, PersistentDataType.STRING, template.getId());
                item.setItemMeta(meta);
            }
            inv.setItem(slot++, item);
        }

        // Slot 45: Back
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(TextUtil.parse("<yellow>« Back to Admin Menu</yellow>"));
            back.setItemMeta(backMeta);
        }
        inv.setItem(45, back);

        // Slot 47: Toggle Prebuilt Arenas
        boolean prebuiltActive = plugin.getArenaManager().arePrebuiltArenasEnabled();
        ItemStack prebuiltToggle = new ItemStack(Material.CHISELED_STONE_BRICKS);
        ItemMeta pMeta = prebuiltToggle.getItemMeta();
        if (pMeta != null) {
            pMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FF5555><bold>Prebuilt Arenas</bold></gradient>"));
            List<Component> pLore = new ArrayList<>();
            pLore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            pLore.add(TextUtil.parse("<gray>Status: " + (prebuiltActive ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>")));
            pLore.add(TextUtil.parse("<gray>Enable or disable every built-in</gray>"));
            pLore.add(TextUtil.parse("<gray>plugin arena at once.</gray>"));
            pLore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            pLore.add(TextUtil.parse("<yellow><bold>CLICK</bold></yellow> <white>» Toggle prebuilt arenas</white>"));
            pMeta.lore(pLore);
            if (prebuiltActive) {
                pMeta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                pMeta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }
            prebuiltToggle.setItemMeta(pMeta);
        }
        inv.setItem(47, prebuiltToggle);

        // Slot 49: Create Arena
        ItemStack create = new ItemStack(Material.NETHER_STAR);
        ItemMeta cMeta = create.getItemMeta();
        if (cMeta != null) {
            cMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>+ Create New Arena</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <white>» Start guided arena wizard</white>"));
            lore.add(TextUtil.parse("<gray>Area → Team 1-4 → Spectator → Name → Features.</gray>"));
            lore.add(TextUtil.parse("<dark_gray>Builds a brand-new arena from scratch.</dark_gray>"));
            cMeta.lore(lore);
            create.setItemMeta(cMeta);
        }
        inv.setItem(49, create);

        // Slot 48: Import Arena from schematic
        ItemStack importItem = new ItemStack(Material.FILLED_MAP);
        ItemMeta iMeta = importItem.getItemMeta();
        if (iMeta != null) {
            iMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FF5555><bold>⇩ Import Arena</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Browse schematics in the maps and</gray>"));
            lore.add(TextUtil.parse("<gray>schematics folders.</gray>"));
            lore.add(TextUtil.parse("<dark_gray>Import, delete, reload, or inspect files.</dark_gray>"));
            lore.add(TextUtil.parse("<gold><bold>CLICK</bold></gold> <white>» Open schematic browser</white>"));
            iMeta.lore(lore);
            importItem.setItemMeta(iMeta);
        }
        inv.setItem(48, importItem);

        // Slot 50: Delete Arena mode
        ItemStack deleteModeItem = new ItemStack(deleteMode ? Material.ARROW : Material.BARRIER);
        ItemMeta dmMeta = deleteModeItem.getItemMeta();
        if (dmMeta != null) {
            if (deleteMode) {
                dmMeta.displayName(TextUtil.parse("<yellow><bold>Exit Delete Mode</bold></yellow>"));
                dmMeta.lore(List.of(
                        TextUtil.parse("<gray>Return to the normal arena manager.</gray>"),
                        Component.empty(),
                        TextUtil.parse("<yellow><bold>CLICK</bold></yellow> <white>» Cancel deletion</white>")));
            } else {
                dmMeta.displayName(TextUtil.parse("<red><bold>Delete Arena</bold></red>"));
                dmMeta.lore(List.of(
                        TextUtil.parse("<gray>Permanently remove any arena —</gray>"),
                        TextUtil.parse("<gray>prebuilt or imported.</gray>"),
                        TextUtil.parse("<dark_gray>Imported schematic files are kept.</dark_gray>"),
                        Component.empty(),
                        TextUtil.parse("<red><bold>CLICK</bold></red> <white>» Choose an arena to delete</white>")));
            }
            deleteModeItem.setItemMeta(dmMeta);
        }
        inv.setItem(50, deleteModeItem);

        // Slot 51: Reload Arenas
        ItemStack reload = new ItemStack(Material.REDSTONE);
        ItemMeta rMeta = reload.getItemMeta();
        if (rMeta != null) {
            rMeta.displayName(TextUtil.parse("<green><bold>Reload Arenas Configuration</bold></green>"));
            List<Component> rLore = new ArrayList<>();
            rLore.add(TextUtil.parse("<gray>Reloads arenas.yml from disk and</gray>"));
            rLore.add(TextUtil.parse("<gray>refreshes active template instances.</gray>"));
            rLore.add(TextUtil.parse("<yellow><bold>CLICK</bold></yellow> <white>» Reload configuration</white>"));
            rMeta.lore(rLore);
            reload.setItemMeta(rMeta);
        }
        inv.setItem(51, reload);

        player.openInventory(inv);
        try {
            player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.8f, 1.2f);
        } catch (Throwable ignored) {}
    }

    private Material getArenaIcon(@NotNull String id) {
        return switch (id.toLowerCase()) {
            case "colosseum" -> Material.CRACKED_STONE_BRICKS;
            case "temple" -> Material.QUARTZ_PILLAR;
            case "netherforge" -> Material.POLISHED_BLACKSTONE_BRICKS;
            case "cybervoid" -> Material.CRYING_OBSIDIAN;
            case "desertdune" -> Material.SMOOTH_SANDSTONE;
            case "frostpeak" -> Material.BLUE_ICE;
            case "sumo" -> Material.SLIME_BLOCK;
            case "celestial" -> Material.GOLD_BLOCK;
            case "glaciem" -> Material.PACKED_ICE;
            case "spiritual" -> Material.AMETHYST_BLOCK;
            default -> Material.STONE_BRICKS;
        };
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ArenaListHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack item = event.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot == 45) {
            // Back to Admin Hub
            plugin.getAdminEditorGUI().open(player);
            return;
        }

        if (rawSlot == 47) {
            // Toggle Prebuilt Arenas
            boolean newState = plugin.getArenaManager().togglePrebuiltArenas();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
            TextUtil.sendPrefixed(player, newState
                    ? "<green>All prebuilt plugin arenas have been <bold>ENABLED</bold>."
                    : "<yellow>All prebuilt plugin arenas have been <bold>DISABLED (MAINTENANCE)</bold>.");
            open(player, holder.isDeleteMode());
            return;
        }

        if (rawSlot == 48) {
            player.closeInventory();
            plugin.getArenaImportGUI().open(player);
            return;
        }

        if (rawSlot == 49) {
            player.closeInventory();
            plugin.getArenaWizard().start(player);
            return;
        }

        if (rawSlot == 50) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
            open(player, !holder.isDeleteMode());
            return;
        }

        if (rawSlot == 51) {
            plugin.getArenaManager().reloadTemplates();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
            TextUtil.sendPrefixed(player, "<green>Reloaded arena templates from arenas.yml!");
            open(player, holder.isDeleteMode());
            return;
        }

        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.getPersistentDataContainer().has(arenaKey, PersistentDataType.STRING)) {
            String arenaId = meta.getPersistentDataContainer().get(arenaKey, PersistentDataType.STRING);
            if (arenaId != null) {
                if (holder.isDeleteMode()) {
                    if (!event.isShiftClick()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                        TextUtil.sendPrefixed(player, "<red>Shift-Click <gold>" + arenaId + "</gold> to permanently delete it.");
                        return;
                    }
                    ArenaTemplate template = plugin.getArenaManager().getTemplate(arenaId);
                    boolean deleted = plugin.getArenaManager().deleteArena(arenaId);
                    if (deleted) {
                        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
                        TextUtil.sendPrefixed(player, "<red>Arena '<gold>" + arenaId + "</gold>' was permanently deleted."
                                + (template != null && template.getSchematicFile() != null
                                ? " <gray>(schematic file kept)</gray>" : ""));
                    } else {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                        TextUtil.sendPrefixed(player, "<red>Could not delete arena '<gold>" + arenaId + "</gold>'.");
                    }
                    open(player, true);
                    return;
                }
                if (event.isRightClick()) {
                    boolean next = plugin.getArenaManager().toggleArenaEnabled(arenaId);
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
                    TextUtil.sendPrefixed(player, next
                            ? "<green>Arena '<gold>" + arenaId + "</gold>' is now <bold>ENABLED</bold>."
                            : "<yellow>Arena '<gold>" + arenaId + "</gold>' is now in <bold>MAINTENANCE</bold>.");
                    open(player);
                } else {
                    plugin.getArenaDetailEditorGUI().open(player, arenaId);
                }
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof ArenaListHolder) {
            event.setCancelled(true);
        }
    }
}
