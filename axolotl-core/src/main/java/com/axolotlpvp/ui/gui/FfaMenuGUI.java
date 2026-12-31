package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.party.Party;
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

/**
 * Free-For-All hub GUI mirroring the ranked and practice menus:
 * mode (solo queue / party FFA) → kit → queue or match.
 */
public class FfaMenuGUI implements Listener {

    public static final class FfaMenuHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    public static final class FfaKitSelectHolder implements InventoryHolder {
        private final int page;
        private final int totalPages;
        private Inventory inventory;

        public FfaKitSelectHolder() {
            this(0, 1);
        }

        public FfaKitSelectHolder(int page, int totalPages) {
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

        public int getPage() {
            return page;
        }

        public int getTotalPages() {
            return totalPages;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey kitKey;

    public FfaMenuGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.kitKey = new NamespacedKey(plugin, "ffa_kit_id");
    }

    public void open(@NotNull Player player) {
        FfaMenuHolder holder = new FfaMenuHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.parse("<dark_gray>Free-For-All Matchmaking"));
        holder.setInventory(inv);
        fill(inv, 27);

        boolean enabled = ffaEnabled();
        int targetSize = queueSize();
        double fee = entryFee();
        double reward = plugin.getConfig().getDouble("ffa.win-reward", 40.0);

        ItemStack info = new ItemStack(Material.NETHER_STAR);
        ItemMeta infoMeta = info.getItemMeta();
        if (infoMeta != null) {
            infoMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Free-For-All Deathmatch</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Queue for a solo deathmatch or</gray>"));
            lore.add(TextUtil.parse("<gray>launch an all-out party brawl.</gray>"));
            lore.add(TextUtil.parse(""));
            lore.add(TextUtil.parse("<gray>Queue Size: <yellow>" + targetSize + " players</yellow>"));
            lore.add(TextUtil.parse("<gray>Entry Fee: " + feeLabel(fee)));
            lore.add(TextUtil.parse("<gray>Win Reward: <gold>" + String.format("%.2f", reward) + " coins</gold>"));
            lore.add(TextUtil.parse("<gray>Status: " + (enabled ? "<green>Enabled</green>" : "<red>Disabled</red>")));
            if (plugin.getQueueManager().isInFfaQueue(player.getUniqueId())) {
                lore.add(TextUtil.parse(""));
                lore.add(TextUtil.parse("<green>You are waiting in an FFA queue.</green>"));
            }
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            infoMeta.lore(lore);
            info.setItemMeta(infoMeta);
        }
        inv.setItem(4, info);

        ItemStack solo = new ItemStack(Material.IRON_SWORD);
        ItemMeta soloMeta = solo.getItemMeta();
        if (soloMeta != null) {
            soloMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FF5555><bold>Solo FFA Queue</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Pick a kit and wait for</gray>"));
            lore.add(TextUtil.parse("<gray>" + targetSize + " players to fill the lobby.</gray>"));
            lore.add(TextUtil.parse(""));
            lore.add(TextUtil.parse("<gray>Next: <aqua>Choose kit → join queue</aqua>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse(enabled
                    ? "<green><bold>CLICK</bold></green> <yellow>» Select Kit & Queue</yellow>"
                    : "<red>FFA matchmaking is currently disabled.</red>"));
            soloMeta.lore(lore);
            solo.setItemMeta(soloMeta);
        }
        inv.setItem(11, solo);

        ItemStack party = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta partyMeta = party.getItemMeta();
        if (partyMeta != null) {
            partyMeta.displayName(TextUtil.parse("<gradient:#00FF88:#00AAFF><bold>Party FFA (2-16 Players)</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Turn your whole party into an</gray>"));
            lore.add(TextUtil.parse("<gray>all-vs-all deathmatch.</gray>"));
            lore.add(TextUtil.parse(""));
            lore.add(TextUtil.parse("<gray>Requires: <yellow>Party leader</yellow>"));
            lore.add(TextUtil.parse("<gray>Players: <yellow>2 to 16</yellow>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse(enabled
                    ? "<green><bold>CLICK</bold></green> <yellow>» Select Kit & Start Party FFA</yellow>"
                    : "<red>FFA matchmaking is currently disabled.</red>"));
            partyMeta.lore(lore);
            party.setItemMeta(partyMeta);
        }
        inv.setItem(15, party);

        if (plugin.getQueueManager().isInFfaQueue(player.getUniqueId())) {
            ItemStack leave = new ItemStack(Material.BARRIER);
            ItemMeta leaveMeta = leave.getItemMeta();
            if (leaveMeta != null) {
                leaveMeta.displayName(TextUtil.parse("<red><bold>Leave FFA Queue</bold></red>"));
                leaveMeta.lore(List.of(
                        TextUtil.parse("<gray>Stop searching and refund</gray>"),
                        TextUtil.parse("<gray>your FFA entry fee.</gray>"),
                        TextUtil.parse(""),
                        TextUtil.parse("<red><bold>CLICK</bold></red> <gray>» Leave the queue</gray>")));
                leave.setItemMeta(leaveMeta);
            }
            inv.setItem(22, leave);
        } else {
            ItemStack status = new ItemStack(Material.BOOK);
            ItemMeta statusMeta = status.getItemMeta();
            if (statusMeta != null) {
                statusMeta.displayName(TextUtil.parse("<aqua><bold>Queue Status</bold></aqua>"));
                statusMeta.lore(List.of(
                        TextUtil.parse("<gray>Show every kit with players</gray>"),
                        TextUtil.parse("<gray>currently waiting for a match.</gray>"),
                        TextUtil.parse(""),
                        TextUtil.parse("<green><bold>CLICK</bold></green> <gray>» Print queue status</gray>")));
                status.setItemMeta(statusMeta);
            }
            inv.setItem(22, status);
        }

        player.openInventory(inv);
    }

    public void openKitSelector(@NotNull Player player) {
        openKitSelector(player, 0);
    }

    private void openKitSelector(@NotNull Player player, int requestedPage) {
        if (!ffaEnabled()) {
            TextUtil.sendPrefixed(player, "<red>FFA matchmaking is currently disabled on this server.");
            return;
        }

        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(plugin.getKitManager().getEnabledKits());
        int pageIndex = KitMenuLayout.clampPage(requestedPage, pages);
        KitMenuLayout.Page page = pages.get(pageIndex);
        int size = 54;

        FfaKitSelectHolder holder = new FfaKitSelectHolder(pageIndex, pages.size());
        String title = "<dark_gray>FFA » Select Kit » " + page.categoryTitle();
        Inventory inv = Bukkit.createInventory(holder, size, TextUtil.parse(title));
        holder.setInventory(inv);
        fill(inv, size);
        KitMenuLayout.placeNavigation(inv, pages, pageIndex);

        int targetSize = queueSize();
        int slotIdx = 0;
        for (Kit kit : page.getKits()) {
            if (slotIdx >= KitMenuLayout.DISPLAY_SLOTS.length) break;
            int targetSlot = KitMenuLayout.DISPLAY_SLOTS[slotIdx++];

            ItemStack item = kit.getIcon().clone();
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(kit.getDisplayName()));
                int waiting = plugin.getQueueManager().getFfaQueueCount(kit.getId());
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<gray>Category: <gold>" + page.categoryDisplayName() + "</gold>"));
                lore.add(TextUtil.parse("<gray>Queue: <yellow>" + waiting + "/" + targetSize + " players</yellow>"));
                lore.add(TextUtil.parse("<gray>Entry Fee: " + feeLabel(entryFee())));
                lore.add(TextUtil.parse("<gray>Win Reward: <gold>" + String.format("%.2f",
                        plugin.getConfig().getDouble("ffa.win-reward", 40.0)) + " coins</gold>"));
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Join this FFA queue</yellow>"));
                meta.lore(lore);
                meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, kit.getId());
                item.setItemMeta(meta);
            }
            inv.setItem(targetSlot, item);
        }

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(TextUtil.parse("<yellow><bold>Back to FFA Hub</bold></yellow>"));
            backMeta.lore(List.of(TextUtil.parse("<gray>Return to the FFA hub.</gray>")));
            back.setItemMeta(backMeta);
        }
        inv.setItem(45, back);

        player.openInventory(inv);
    }

    private boolean ffaEnabled() {
        try {
            return plugin.getConfig().getBoolean("ffa.enabled", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private int queueSize() {
        return Math.max(2, plugin.getConfig().getInt("ffa.queue-size", 4));
    }

    private double entryFee() {
        return Math.max(0.0, plugin.getConfig().getDouble("ffa.entry-fee", 10.0));
    }

    private String feeLabel(double fee) {
        return fee > 0.0 && plugin.getEconomy() != null
                ? "<gold>" + String.format("%.2f", fee) + " coins</gold>"
                : "<green>Free</green>";
    }

    private void fill(@NotNull Inventory inv, int size) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            filler.setItemMeta(meta);
        }
        for (int i = 0; i < size; i++) {
            inv.setItem(i, filler);
        }
    }

    private void sendQueueStatus(@NotNull Player player) {
        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>FFA QUEUE STATUS</bold></gradient>");
        int targetSize = queueSize();
        boolean any = false;
        for (Kit kit : plugin.getKitManager().getEnabledKits()) {
            int count = plugin.getQueueManager().getFfaQueueCount(kit.getId());
            if (count > 0) {
                any = true;
                player.sendMessage(TextUtil.parse("<gray>• <yellow>" + kit.getDisplayName() + "</yellow>: <gold>"
                        + count + "/" + targetSize + " players</gold>"));
            }
        }
        if (!any) {
            player.sendMessage(TextUtil.parse("<gray>No players are currently waiting in FFA queues. Join one from the FFA menu!"));
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof FfaMenuHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;

            int slot = event.getRawSlot();
            if (slot == 11) {
                if (!ffaEnabled()) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>FFA matchmaking is currently disabled on this server.");
                    return;
                }
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                openKitSelector(player);
            } else if (slot == 15) {
                if (!ffaEnabled()) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>FFA matchmaking is currently disabled on this server.");
                    return;
                }
                Party party = plugin.getPartyManager().getParty(player);
                if (party == null || !party.isLeader(player.getUniqueId())) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>Only a party leader can start a Party FFA. Create a team with <yellow>/party create</yellow>.");
                    return;
                }
                if (party.getSize() < 2) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>You need at least 2 party members to start a Party FFA.");
                    return;
                }
                if (party.getSize() > 16) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>Party FFA supports up to 16 players. Your party has " + party.getSize() + " members.");
                    return;
                }
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                plugin.getPartyKitSelectGUI().open(player, PartyKitSelectGUI.PartyMatchType.FFA);
            } else if (slot == 22) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                if (plugin.getQueueManager().isInFfaQueue(player.getUniqueId())) {
                    player.closeInventory();
                    plugin.getQueueManager().leaveFfaQueue(player);
                } else {
                    sendQueueStatus(player);
                    open(player);
                }
            }
        } else if (event.getInventory().getHolder() instanceof FfaKitSelectHolder kitHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;

            int slot = event.getRawSlot();
            if (slot == 45) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                open(player);
                return;
            }
            if (slot == KitMenuLayout.SLOT_PREV) {
                if (kitHolder.getPage() > 0) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                    openKitSelector(player, kitHolder.getPage() - 1);
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_NEXT) {
                if (kitHolder.getPage() < kitHolder.getTotalPages() - 1) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                    openKitSelector(player, kitHolder.getPage() + 1);
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_INFO) return;

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

            ItemMeta meta = clicked.getItemMeta();
            if (meta == null) return;

            String kitId = meta.getPersistentDataContainer().get(kitKey, PersistentDataType.STRING);
            if (kitId == null) return;

            Kit kit = plugin.getKitManager().getKit(kitId);
            if (kit == null) return;

            player.closeInventory();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            plugin.getQueueManager().queueFfaPlayer(player, kit);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof FfaMenuHolder ||
            event.getInventory().getHolder() instanceof FfaKitSelectHolder) {
            event.setCancelled(true);
        }
    }
}
