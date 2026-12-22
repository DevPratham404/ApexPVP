package com.apexpvp.ui.gui;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.kit.Kit;
import com.apexpvp.kit.KitRules;
import com.apexpvp.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Responsive chest GUI displaying all competitive kits with mode/rule breakdowns
 * and one-click actions for ranked queuing and practice bot matches.
 *
 * <p>The admin editor mode adds dynamic pagination plus Create Kit, Delete Kit and
 * Enable/Disable controls so large kit rosters never overflow a single page.</p>
 */
public class KitGUI implements Listener {

    public enum EditorMode {
        NORMAL,
        DELETE,
        TOGGLE
    }

    private static final int[] DISPLAY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int PAGE_SIZE = DISPLAY_SLOTS.length;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_PAGE = 49;
    private static final int SLOT_NEXT = 50;
    private static final int SLOT_CREATE = 45;
    private static final int SLOT_DELETE_MODE = 46;
    private static final int SLOT_TOGGLE_MODE = 47;
    private static final int SLOT_BACK = 53;

    public static final class KitGUIHolder implements InventoryHolder {
        private final boolean editorMode;
        private final boolean personalLayoutMode;
        private final int page;
        private final int totalPages;
        private final EditorMode actionMode;
        private Inventory inventory;

        public KitGUIHolder() {
            this(false, false, 0, 1, EditorMode.NORMAL);
        }

        public KitGUIHolder(boolean editorMode) {
            this(editorMode, false, 0, 1, EditorMode.NORMAL);
        }

        public KitGUIHolder(boolean editorMode, boolean personalLayoutMode) {
            this(editorMode, personalLayoutMode, 0, 1, EditorMode.NORMAL);
        }

        public KitGUIHolder(boolean editorMode, boolean personalLayoutMode, int page, int totalPages, EditorMode actionMode) {
            this.editorMode = editorMode;
            this.personalLayoutMode = personalLayoutMode;
            this.page = Math.max(0, page);
            this.totalPages = Math.max(1, totalPages);
            this.actionMode = actionMode != null ? actionMode : EditorMode.NORMAL;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        public boolean isEditorMode() {
            return editorMode;
        }

        /**
         * Personal layout mode is the player-facing "Kit Layout Editor" reached from
         * /kiteditor and the /duels hub. It must always open the personal hotbar
         * editor, even when the player is an admin.
         */
        public boolean isPersonalLayoutMode() {
            return personalLayoutMode;
        }

        public int getPage() {
            return page;
        }

        public int getTotalPages() {
            return totalPages;
        }

        public EditorMode getActionMode() {
            return actionMode;
        }
    }

    private final ApexPvPPlugin plugin;
    private final NamespacedKey kitKey;
    private final Set<UUID> pendingCreations = ConcurrentHashMap.newKeySet();

    public KitGUI(@NotNull ApexPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.kitKey = new NamespacedKey(plugin, "kit_id");
    }

    public void open(@NotNull Player player) {
        open(player, false);
    }

    /**
     * Player-facing personal layout picker. Left-clicking a kit always opens the
     * per-player hotbar editor, regardless of admin permissions.
     */
    public void openLayoutEditor(@NotNull Player player) {
        openInternal(player, true, true, 0, EditorMode.NORMAL);
    }

    public void open(@NotNull Player player, boolean editorMode) {
        openInternal(player, editorMode, false, 0, EditorMode.NORMAL);
    }

    private void openInternal(@NotNull Player player, boolean editorMode, boolean personalLayoutMode,
                              int requestedPage, @NotNull EditorMode actionMode) {
        boolean adminEditor = editorMode && !personalLayoutMode;
        List<Kit> allKits = new ArrayList<>(adminEditor
                ? plugin.getKitManager().getAllKits()
                : plugin.getKitManager().getEnabledKits());
        allKits.sort(Comparator.comparing(Kit::getId));

        int totalPages = totalPagesFor(allKits.size());
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));

        KitGUIHolder holder = new KitGUIHolder(editorMode, personalLayoutMode, page, totalPages, actionMode);
        String title;
        if (personalLayoutMode) {
            title = "<gradient:#AA00FF:#FF55FF><bold>Select Kit to Customize</bold></gradient>";
        } else if (editorMode) {
            title = "<gradient:#AA00FF:#FF55FF><bold>Select Kit to Configure</bold></gradient> <gray>(" + (page + 1) + "/" + totalPages + ")</gray>";
        } else {
            title = "<dark_gray>Select a Combat Kit";
        }
        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.parse(title));
        holder.setInventory(inv);

        fill(inv, 54);

        if (editorMode) {
            ItemStack back = new ItemStack(Material.ARROW);
            ItemMeta backMeta = back.getItemMeta();
            if (backMeta != null) {
                if (personalLayoutMode) {
                    backMeta.displayName(TextUtil.parse("<yellow>« Back to Dueling Hub</yellow>"));
                    backMeta.lore(List.of(TextUtil.parse("<gray>Return to the /duels menu.</gray>")));
                } else {
                    backMeta.displayName(TextUtil.parse("<yellow>« Back to Admin Editor</yellow>"));
                    backMeta.lore(List.of(TextUtil.parse("<gray>Return to the ApexPvP editor menu.</gray>")));
                }
                back.setItemMeta(backMeta);
            }
            inv.setItem(SLOT_BACK, back);
        }

        // Dynamic pagination controls
        if (page > 0) {
            inv.setItem(SLOT_PREV, button(Material.ARROW, "<yellow>« Previous Page</yellow>",
                    List.of(TextUtil.parse("<gray>Go to page " + page + " of " + totalPages + ".</gray>"))));
        }
        inv.setItem(SLOT_PAGE, button(Material.PAPER, "<gold><bold>Page " + (page + 1) + " / " + totalPages + "</bold></gold>",
                List.of(
                        TextUtil.parse("<gray>Showing kits " + (allKits.isEmpty() ? 0 : page * PAGE_SIZE + 1)
                                + "-" + Math.min(allKits.size(), (page + 1) * PAGE_SIZE)
                                + " of " + allKits.size() + "</gray>"),
                        TextUtil.parse("<dark_gray>Pages are created dynamically as kits grow.</dark_gray>"))));
        if (page < totalPages - 1) {
            inv.setItem(SLOT_NEXT, button(Material.ARROW, "<yellow>Next Page »</yellow>",
                    List.of(TextUtil.parse("<gray>Go to page " + (page + 2) + " of " + totalPages + ".</gray>"))));
        }

        if (adminEditor && player.hasPermission("apexpvp.kit.admin")) {
            inv.setItem(SLOT_CREATE, button(Material.EMERALD_BLOCK, "<green><bold>Create Kit</bold></green>",
                    List.of(
                            TextUtil.parse("<gray>Creates a new kit from your current</gray>"),
                            TextUtil.parse("<gray>inventory, armor and offhand.</gray>"),
                            TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"),
                            TextUtil.parse("<green>CLICK</green> <yellow>» Type id + display name in chat</yellow>"))));

            boolean deleteMode = actionMode == EditorMode.DELETE;
            inv.setItem(SLOT_DELETE_MODE, button(deleteMode ? Material.BARRIER : Material.LAVA_BUCKET,
                    deleteMode ? "<red><bold>Delete Mode: ON</bold></red>" : "<dark_red><bold>Delete Kit</bold></dark_red>",
                    List.of(
                            TextUtil.parse("<gray>Toggle delete mode, then click a kit</gray>"),
                            TextUtil.parse("<gray>to permanently remove it (with confirm).</gray>"),
                            TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"),
                            TextUtil.parse(deleteMode ? "<red>CLICK</red> <gray>» Cancel delete mode</gray>"
                                    : "<red>CLICK</red> <gray>» Enable delete mode</gray>"))));

            boolean toggleMode = actionMode == EditorMode.TOGGLE;
            inv.setItem(SLOT_TOGGLE_MODE, button(toggleMode ? Material.LIME_DYE : Material.GRAY_DYE,
                    toggleMode ? "<green><bold>Enable/Disable Mode: ON</bold></green>" : "<gold><bold>Enable / Disable Kit</bold></gold>",
                    List.of(
                            TextUtil.parse("<gray>Toggle enable mode, then click a kit</gray>"),
                            TextUtil.parse("<gray>to hide/show it for players.</gray>"),
                            TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"),
                            TextUtil.parse(toggleMode ? "<green>CLICK</green> <gray>» Cancel toggle mode</gray>"
                                    : "<yellow>CLICK</yellow> <gray>» Enable toggle mode</gray>"))));
        }

        int start = page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < allKits.size(); i++) {
            Kit kit = allKits.get(start + i);
            int targetSlot = DISPLAY_SLOTS[i];

            ItemStack item = kit.getIcon().clone();
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(kit.getDisplayName()));

                List<Component> lore = new ArrayList<>();
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<gray>Kit ID: <yellow>" + kit.getId() + "</yellow>"));
                lore.add(TextUtil.parse("<gray>Status: " + (kit.isEnabled()
                        ? "<green>ENABLED</green>" : "<red>DISABLED</red> <dark_gray>(hidden from players)</dark_gray>")));

                KitRules rules = kit.getRules();
                String modeName = rules.sumoMode() ? "<gradient:#FF55FF:#FFAAFF>Sumo Mode</gradient>"
                        : (rules.comboMode() ? "<gradient:#00FFAA:#00AAFF>Combo (1.8 No-Delay)</gradient>"
                        : "<yellow>Standard PvP</yellow>");
                lore.add(TextUtil.parse("<gray>Combat Style: " + modeName));

                String buildStatus = rules.allowBuild() ? "<green>Enabled</green>" : "<red>Disabled</red>";
                lore.add(TextUtil.parse("<gray>Block Placement: " + buildStatus));

                String hungerStatus = rules.allowHunger() ? "<green>Active</green>" : "<red>Disabled</red>";
                lore.add(TextUtil.parse("<gray>Hunger Depletion: " + hungerStatus));

                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                if (adminEditor) {
                    if (actionMode == EditorMode.DELETE) {
                        lore.add(TextUtil.parse("<red><bold>DELETE MODE</bold></red> <gray>» Click to delete this kit</gray>"));
                    } else if (actionMode == EditorMode.TOGGLE) {
                        lore.add(TextUtil.parse("<gold><bold>TOGGLE MODE</bold></gold> <yellow>» Click to "
                                + (kit.isEnabled() ? "disable" : "enable") + " this kit</yellow>"));
                    } else {
                        lore.add(TextUtil.parse("<gold><bold>LEFT-CLICK</bold></gold> <yellow>» Open Kit Settings & Toggles</yellow>"));
                        lore.add(TextUtil.parse("<dark_red><bold>RIGHT-CLICK</bold></dark_red> <gray>» Delete Kit</gray>"));
                        lore.add(TextUtil.parse("<green><bold>SHIFT-LEFT</bold></green> <gray>» Quick Enable / Disable</gray>"));
                    }
                } else if (editorMode) {
                    lore.add(TextUtil.parse("<gold><bold>CLICK</bold></gold> <yellow>» Customize Your Hotbar Layout</yellow>"));
                } else {
                    lore.add(TextUtil.parse("<gold><bold>LEFT-CLICK</bold></gold> <yellow>» Customize Hotbar Layout</yellow>"));
                    lore.add(TextUtil.parse("<aqua><bold>RIGHT-CLICK</bold></aqua> <yellow>» Solo Bot Practice</yellow>"));
                    lore.add(TextUtil.parse("<yellow><bold>SHIFT-CLICK</bold></yellow> <gray>» Queue Ranked Match</gray>"));
                }

                if (player.hasPermission("apexpvp.kit.admin") && (!adminEditor || actionMode == EditorMode.NORMAL)) {
                    lore.add(TextUtil.parse("<dark_purple><bold>MIDDLE-CLICK / SHIFT-RIGHT</bold></dark_purple> <light_purple>» Set Icon to Held Item</light_purple>"));
                }

                meta.lore(lore);
                meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, kit.getId());
                item.setItemMeta(meta);
            }

            inv.setItem(targetSlot, item);
        }

        player.openInventory(inv);
    }

    /** Dynamic page count so large kit rosters grow across as many pages as needed. */
    static int totalPagesFor(int kitCount) {
        return Math.max(1, (int) Math.ceil(Math.max(0, kitCount) / (double) PAGE_SIZE));
    }

    static int pageSize() {
        return PAGE_SIZE;
    }

    private static void fill(@NotNull Inventory inv, int size) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Component.empty());
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < size; i++) {
            inv.setItem(i, filler);
        }
    }

    private static ItemStack button(@NotNull Material material, @NotNull String name, @NotNull List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(name));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * Starts the chat-driven Create Kit flow. The admin types
     * {@code <id> [display name]} and the kit is built from their current inventory.
     */
    public void startCreatePrompt(@NotNull Player player) {
        if (!player.hasPermission("apexpvp.kit.admin")) {
            TextUtil.sendPrefixed(player, "<red>You lack permission to create kits.");
            return;
        }
        pendingCreations.add(player.getUniqueId());
        player.closeInventory();
        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>CREATE KIT</bold></gradient>");
        TextUtil.sendPrefixed(player, "<gray>Type <yellow><id> [display name]</yellow> in chat (for example: <yellow>mykit My Kit</yellow>).</gray>");
        TextUtil.sendPrefixed(player, "<gray>The new kit will copy your current inventory, armor and offhand. Type <red>cancel</red> to abort.</gray>");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!pendingCreations.contains(player.getUniqueId())) return;

        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (message.startsWith("/")) return;

        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> handleCreateInput(player, message));
    }

    private void handleCreateInput(@NotNull Player player, @NotNull String input) {
        if (!pendingCreations.contains(player.getUniqueId())) return;
        String lower = input.toLowerCase();
        if (lower.equals("cancel") || lower.equals("stop") || lower.equals("exit")) {
            pendingCreations.remove(player.getUniqueId());
            TextUtil.sendPrefixed(player, "<yellow>Kit creation cancelled.");
            open(player, true);
            return;
        }

        String[] parts = input.split("\\s+", 2);
        String id = parts[0].toLowerCase().replaceAll("[^a-z0-9_-]", "");
        if (id.isEmpty()) {
            TextUtil.sendPrefixed(player, "<red>Invalid kit id. Use letters, numbers, underscores or dashes. Try again or type <yellow>cancel</yellow>.");
            return;
        }
        if (plugin.getKitManager().getKit(id) != null) {
            TextUtil.sendPrefixed(player, "<red>Kit '" + id + "' already exists. Choose another id or type <yellow>cancel</yellow>.");
            return;
        }

        String displayName = parts.length >= 2 && !parts[1].isBlank()
                ? parts[1].trim()
                : "<gradient:#FFAA00:#FF5555>" + id.substring(0, 1).toUpperCase() + id.substring(1) + "</gradient>";

        pendingCreations.remove(player.getUniqueId());
        boolean created = plugin.getKitManager().createKitFromPlayer(id, displayName, player);
        if (created) {
            try {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            } catch (Throwable ignored) {}
            TextUtil.sendPrefixed(player, "<green>Kit <yellow>" + id + "</yellow> created from your inventory and saved to <gold>kits.yml</gold>!");
        } else {
            TextUtil.sendPrefixed(player, "<red>Failed to create kit <yellow>" + id + "</yellow>.");
        }
        open(player, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingCreations.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof KitGUIHolder holder) {
            event.setCancelled(true);

            if (!(event.getWhoClicked() instanceof Player player)) {
                return;
            }

            boolean adminEditor = holder.isEditorMode() && !holder.isPersonalLayoutMode();

            if (holder.isEditorMode() && event.getRawSlot() == SLOT_BACK) {
                player.closeInventory();
                if (holder.isPersonalLayoutMode()) {
                    plugin.getDuelsMenuGUI().open(player);
                } else {
                    plugin.getAdminEditorGUI().open(player);
                }
                return;
            }

            // Pagination
            if (event.getRawSlot() == SLOT_PREV && holder.getPage() > 0) {
                openInternal(player, holder.isEditorMode(), holder.isPersonalLayoutMode(),
                        holder.getPage() - 1, holder.getActionMode());
                return;
            }
            if (event.getRawSlot() == SLOT_NEXT && holder.getPage() < holder.getTotalPages() - 1) {
                openInternal(player, holder.isEditorMode(), holder.isPersonalLayoutMode(),
                        holder.getPage() + 1, holder.getActionMode());
                return;
            }

            // Admin editor controls
            if (adminEditor && player.hasPermission("apexpvp.kit.admin")) {
                int slot = event.getRawSlot();
                if (slot == SLOT_CREATE) {
                    startCreatePrompt(player);
                    return;
                }
                if (slot == SLOT_DELETE_MODE) {
                    EditorMode next = holder.getActionMode() == EditorMode.DELETE ? EditorMode.NORMAL : EditorMode.DELETE;
                    openInternal(player, true, false, holder.getPage(), next);
                    return;
                }
                if (slot == SLOT_TOGGLE_MODE) {
                    EditorMode next = holder.getActionMode() == EditorMode.TOGGLE ? EditorMode.NORMAL : EditorMode.TOGGLE;
                    openInternal(player, true, false, holder.getPage(), next);
                    return;
                }
            }

            if (event.getRawSlot() == SLOT_PAGE) {
                return;
            }

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR || clicked.getType() == Material.CAVE_AIR || clicked.getType() == Material.VOID_AIR) {
                return;
            }

            ItemMeta meta = clicked.getItemMeta();
            if (meta == null) {
                return;
            }

            String kitId = meta.getPersistentDataContainer().get(kitKey, PersistentDataType.STRING);
            if (kitId == null) {
                return;
            }

            Kit kit = plugin.getKitManager().getKit(kitId);
            if (kit == null) {
                return;
            }

            // Admin editor mode actions take priority over player queue/practice actions.
            if (adminEditor && player.hasPermission("apexpvp.kit.admin")) {
                if (holder.getActionMode() == EditorMode.DELETE) {
                    player.closeInventory();
                    plugin.getAdminKitRulesGUI().openDeleteConfirm(player, kit);
                    return;
                }
                if (holder.getActionMode() == EditorMode.TOGGLE) {
                    boolean newState = !kit.isEnabled();
                    plugin.getKitManager().setKitEnabled(kit.getId(), newState);
                    try {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, newState ? 1.5f : 0.8f);
                    } catch (Throwable ignored) {}
                    TextUtil.sendPrefixed(player, newState
                            ? "<green>Enabled kit <yellow>" + kit.getId() + "</yellow>."
                            : "<red>Disabled kit <yellow>" + kit.getId() + "</yellow>. It is now hidden from players.");
                    openInternal(player, true, false, holder.getPage(), EditorMode.NORMAL);
                    return;
                }
                if (event.getClick() == ClickType.RIGHT) {
                    player.closeInventory();
                    plugin.getAdminKitRulesGUI().openDeleteConfirm(player, kit);
                    return;
                }
                if (event.getClick() == ClickType.SHIFT_LEFT) {
                    boolean newState = !kit.isEnabled();
                    plugin.getKitManager().setKitEnabled(kit.getId(), newState);
                    try {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, newState ? 1.5f : 0.8f);
                    } catch (Throwable ignored) {}
                    TextUtil.sendPrefixed(player, newState
                            ? "<green>Enabled kit <yellow>" + kit.getId() + "</yellow>."
                            : "<red>Disabled kit <yellow>" + kit.getId() + "</yellow>. It is now hidden from players.");
                    openInternal(player, true, false, holder.getPage(), EditorMode.NORMAL);
                    return;
                }
                if (event.getClick() == ClickType.MIDDLE) {
                    setIconFromHand(player, kit, true, holder.getPage());
                    return;
                }
                player.closeInventory();
                plugin.getAdminKitRulesGUI().open(player, kit);
                return;
            }

            // Admin Quick Icon Customization from Held Item
            if (player.hasPermission("apexpvp.kit.admin") && (event.getClick() == ClickType.MIDDLE || (event.isShiftClick() && event.isRightClick()))) {
                boolean editorMode = holder.isEditorMode();
                int page = holder.getPage();
                setIconFromHand(player, kit, editorMode, page);
                return;
            }

            if (event.isRightClick()) {
                player.closeInventory();
                player.performCommand("practice " + kit.getId());
                return;
            }

            if (event.isShiftClick()) {
                player.closeInventory();
                player.performCommand("queue " + kit.getId());
                return;
            }

            // Normal Left-Click:
            player.closeInventory();
            if (holder.isEditorMode() && !holder.isPersonalLayoutMode()
                    && player.hasPermission("apexpvp.kit.admin")) {
                // Admin editor: configure global kit rules first.
                plugin.getAdminKitRulesGUI().open(player, kit);
            } else {
                // Showcase + personal layout editor always open the per-player editor.
                plugin.getKitEditorGUI().open(player, kit);
            }
        }
    }

    private void setIconFromHand(@NotNull Player player, @NotNull Kit kit, boolean editorMode, int page) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() != Material.AIR) {
            plugin.getKitManager().setKitIcon(kit.getId(), hand.clone());
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.5f);
            TextUtil.sendPrefixed(player, "<green>Customized icon of kit <yellow>" + kit.getId() + "</yellow> to held item <gold>" + hand.getType().name() + "</gold>!");
            if (editorMode) {
                openInternal(player, true, false, page, EditorMode.NORMAL);
            } else {
                open(player, editorMode);
            }
        } else {
            TextUtil.sendPrefixed(player, "<red>Hold the item you want as the icon in your hand, then Middle-Click or Shift-Right-Click!");
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof KitGUIHolder) {
            event.setCancelled(true);
        }
    }
}
