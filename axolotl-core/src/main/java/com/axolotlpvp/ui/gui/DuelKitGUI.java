package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitRules;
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
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Interactive chest GUI presented when initiating a /duel <target> challenge,
 * allowing the player to visually select which kit to duel with.
 */
public class DuelKitGUI implements Listener {

    public static final class DuelKitGUIHolder implements InventoryHolder {
        private final UUID targetUuid;
        private final String targetName;
        private final double stake;
        private final int page;
        private final int totalPages;
        private Inventory inventory;

        public DuelKitGUIHolder(@NotNull UUID targetUuid, @NotNull String targetName, double stake) {
            this(targetUuid, targetName, stake, 0, 1);
        }

        public DuelKitGUIHolder(@NotNull UUID targetUuid, @NotNull String targetName,
                                double stake, int page, int totalPages) {
            this.targetUuid = Objects.requireNonNull(targetUuid, "targetUuid cannot be null");
            this.targetName = Objects.requireNonNull(targetName, "targetName cannot be null");
            this.stake = stake;
            this.page = Math.max(0, page);
            this.totalPages = Math.max(1, totalPages);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @NotNull
        public UUID getTargetUuid() {
            return targetUuid;
        }

        @NotNull
        public String getTargetName() {
            return targetName;
        }

        public double getStake() {
            return stake;
        }

        public int getPage() {
            return page;
        }

        public int getTotalPages() {
            return totalPages;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey kitKey;

    public DuelKitGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.kitKey = new NamespacedKey(plugin, "duel_kit_id");
    }

    public void open(@NotNull Player challenger, @NotNull Player target) {
        open(challenger, target, 0.0);
    }

    public void open(@NotNull Player challenger, @NotNull Player target, double stake) {
        open(challenger, target, stake, 0);
    }

    private void open(@NotNull Player challenger, @NotNull Player target, double stake, int requestedPage) {
        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(plugin.getKitManager().getEnabledKits());
        int pageIndex = KitMenuLayout.clampPage(requestedPage, pages);
        KitMenuLayout.Page page = pages.get(pageIndex);
        int size = 54;

        DuelKitGUIHolder holder = new DuelKitGUIHolder(target.getUniqueId(), target.getName(), stake, pageIndex, pages.size());
        String title = "<dark_gray>Duel <gold>" + target.getName() + "</gold> » " + page.categoryTitle();
        Inventory inv = Bukkit.createInventory(holder, size, TextUtil.parse(title));
        holder.setInventory(inv);

        // Fill background with subtle dark gray stained glass panes
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Component.empty());
            filler.setItemMeta(fillerMeta);
        }

        for (int i = 0; i < size; i++) {
            inv.setItem(i, filler);
        }
        KitMenuLayout.placeNavigation(inv, pages, pageIndex);

        int slotIdx = 0;
        for (Kit kit : page.getKits()) {
            if (slotIdx >= KitMenuLayout.DISPLAY_SLOTS.length) break;
            int targetSlot = KitMenuLayout.DISPLAY_SLOTS[slotIdx++];

            ItemStack item = kit.getIcon().clone();
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(kit.getDisplayName()));

                List<Component> lore = new ArrayList<>();
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<gray>Category: <gold>" + page.categoryDisplayName() + "</gold>"));

                KitRules rules = kit.getRules();
                String modeName = rules.sumoMode() ? "<gradient:#FFAA00:#FF5555>Sumo Mode</gradient>"
                        : (rules.comboMode() ? "<gradient:#00FFAA:#00AAFF>Combo (1.8 No-Delay)</gradient>"
                        : "<yellow>Standard PvP</yellow>");
                lore.add(TextUtil.parse("<gray>Combat Style: " + modeName));

                String buildStatus = rules.allowBuild() ? "<green>Enabled</green>" : "<red>Disabled</red>";
                lore.add(TextUtil.parse("<gray>Block Placement: " + buildStatus));

                String hungerStatus = rules.allowHunger() ? "<green>Active</green>" : "<red>Disabled</red>";
                lore.add(TextUtil.parse("<gray>Hunger Depletion: " + hungerStatus));

                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Challenge with this Kit</yellow>"));

                meta.lore(lore);
                meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, kit.getId());
                item.setItemMeta(meta);
            }

            inv.setItem(targetSlot, item);
        }

        challenger.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof DuelKitGUIHolder holder) {
            event.setCancelled(true);

            if (!(event.getWhoClicked() instanceof Player challenger)) {
                return;
            }

            int slot = event.getRawSlot();
            if (slot == KitMenuLayout.SLOT_PREV) {
                if (holder.getPage() > 0) {
                    Player t = Bukkit.getPlayer(holder.getTargetUuid());
                    if (t != null && t.isOnline()) {
                        challenger.playSound(challenger.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                        open(challenger, t, holder.getStake(), holder.getPage() - 1);
                    }
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_NEXT) {
                if (holder.getPage() < holder.getTotalPages() - 1) {
                    Player t = Bukkit.getPlayer(holder.getTargetUuid());
                    if (t != null && t.isOnline()) {
                        challenger.playSound(challenger.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                        open(challenger, t, holder.getStake(), holder.getPage() + 1);
                    }
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_INFO) return;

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

            challenger.closeInventory();

            Player target = Bukkit.getPlayer(holder.getTargetUuid());
            if (target == null || !target.isOnline()) {
                TextUtil.sendPrefixed(challenger, "<red>Player is no longer online.");
                return;
            }

            challenger.playSound(challenger.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            plugin.getDuelArenaGUI().open(challenger, target, kit, holder.getStake());
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof DuelKitGUIHolder) {
            event.setCancelled(true);
        }
    }
}
