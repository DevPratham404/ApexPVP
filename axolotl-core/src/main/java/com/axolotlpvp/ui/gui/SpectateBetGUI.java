package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.economy.BettingManager;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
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
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Bet amount picker reached from the match detail GUI. Places a spectator wager on the
 * chosen participant (or their team, via the match payout rules).
 */
public class SpectateBetGUI implements Listener {

    private static final double[] PRESET_AMOUNTS = {10, 25, 50, 100, 250, 500, 1000};
    private static final int[] AMOUNT_SLOTS = {10, 11, 12, 13, 14, 15, 16};

    public static final class SpectateBetHolder implements InventoryHolder {
        private final UUID matchId;
        private final UUID targetUuid;
        private Inventory inventory;

        public SpectateBetHolder(@NotNull UUID matchId, @NotNull UUID targetUuid) {
            this.matchId = Objects.requireNonNull(matchId, "matchId cannot be null");
            this.targetUuid = Objects.requireNonNull(targetUuid, "targetUuid cannot be null");
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @NotNull
        public UUID getMatchId() {
            return matchId;
        }

        @NotNull
        public UUID getTargetUuid() {
            return targetUuid;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey amountKey;

    public SpectateBetGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.actionKey = new NamespacedKey(plugin, "spectate_bet_action");
        this.amountKey = new NamespacedKey(plugin, "spectate_bet_amount");
    }

    public void open(@NotNull Player player, @NotNull UUID matchId, @NotNull UUID targetUuid) {
        Match match = plugin.getMatchManager().getMatchById(matchId);
        if (match == null) {
            TextUtil.sendPrefixed(player, "<red>That match is no longer available.");
            plugin.getLiveMatchesGUI().open(player);
            return;
        }
        BettingManager betting = plugin.getBettingManager();
        if (betting == null || !betting.isBettingEnabled()) {
            TextUtil.sendPrefixed(player, "<red>Spectator betting is disabled on this server.");
            plugin.getSpectateMatchGUI().open(player, matchId);
            return;
        }
        if (match.getState() != MatchState.PREPARING && match.getState() != MatchState.COUNTDOWN) {
            TextUtil.sendPrefixed(player, "<red>Betting is closed for this match.");
            plugin.getSpectateMatchGUI().open(player, matchId);
            return;
        }

        MatchParticipant target = match.getParticipant(targetUuid);
        if (target == null) {
            TextUtil.sendPrefixed(player, "<red>That player is not part of this match.");
            plugin.getSpectateMatchGUI().open(player, matchId);
            return;
        }

        SpectateBetHolder holder = new SpectateBetHolder(matchId, targetUuid);
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.parse("<dark_gray>Bet » " + target.getName()));
        holder.setInventory(inv);

        ItemStack filler = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Component.empty());
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, filler);
        }

        inv.setItem(4, targetItem(match, target));

        Economy economy = plugin.getEconomy();
        double balance = economy != null ? economy.getBalance(player) : 0.0;
        double minBet = betting.getMinBet();
        double maxBet = betting.getMaxBet();
        if (balance < minBet) {
            inv.setItem(22, errorItem("<red>You need at least <gold>"
                    + String.format("%.2f", minBet) + " coins</gold> to bet."));
            player.openInventory(inv);
            return;
        }

        for (int i = 0; i < PRESET_AMOUNTS.length; i++) {
            double amount = PRESET_AMOUNTS[i];
            inv.setItem(AMOUNT_SLOTS[i], amountItem(amount, balance, minBet, maxBet));
        }

        inv.setItem(18, control(Material.ARROW, "<yellow>« Back to Match</yellow>", "back"));
        inv.setItem(26, control(Material.BARRIER, "<red>Close</red>", "close"));

        player.openInventory(inv);
    }

    @NotNull
    private ItemStack targetItem(@NotNull Match match, @NotNull MatchParticipant target) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = item.getItemMeta();
        if (rawMeta instanceof SkullMeta skullMeta) {
            try {
                skullMeta.setOwningPlayer(Bukkit.getOfflinePlayer(target.getUuid()));
            } catch (Throwable ignored) {
            }
            item.setItemMeta(skullMeta);
        }

        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>BET ON " + target.getName().toUpperCase() + "</bold></gold>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Side: <aqua>" + SpectateMatchGUI.teamLabel(match, target) + "</aqua>"));
            lore.add(TextUtil.parse("<gray>Map: <aqua>" + match.getArena().getTemplate().getDisplayName() + "</aqua>"));
            lore.add(TextUtil.parse("<gray>Kit: <yellow>" + match.getKit().getDisplayName() + "</yellow>"));

            BettingManager betting = plugin.getBettingManager();
            if (betting != null) {
                BettingManager.MatchBettingPool pool = betting.getPool(match.getMatchId());
                double onTarget = pool != null ? pool.getTotalBetsFor(target.getUuid()) : 0.0;
                double total = pool != null ? pool.getTotalPot() : 0.0;
                lore.add(TextUtil.parse("<gray>Bets on " + target.getName() + ": <gold>"
                        + String.format("%.2f", onTarget) + "</gold>"));
                lore.add(TextUtil.parse("<gray>Total pool: <gold>" + String.format("%.2f", total) + "</gold>"));
            }
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Pick an amount below. Payout follows the</gray>"));
            lore.add(TextUtil.parse("<gray>match's pari-mutuel rules.</gray>"));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @NotNull
    private ItemStack amountItem(double amount, double balance, double minBet, double maxBet) {
        boolean affordable = balance >= amount;
        boolean withinMax = maxBet <= 0.0 || amount <= maxBet;
        boolean valid = amount >= minBet && withinMax;
        Material material = !valid ? Material.RED_STAINED_GLASS_PANE
                : (affordable ? Material.GOLD_INGOT : Material.GRAY_STAINED_GLASS_PANE);

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>" + String.format("%.0f", amount) + " coins</bold></gold>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Your balance: <gold>" + String.format("%.2f", balance) + "</gold>"));
            if (!valid) {
                if (!withinMax) {
                    lore.add(TextUtil.parse("<red>Above the maximum bet of " + String.format("%.2f", maxBet) + " coins.</red>"));
                } else {
                    lore.add(TextUtil.parse("<red>Below the minimum bet of " + String.format("%.2f", minBet) + " coins.</red>"));
                }
            } else if (!affordable) {
                lore.add(TextUtil.parse("<red>You cannot afford this bet.</red>"));
            } else {
                lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <gray>» Place bet</gray>"));
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "amount");
            meta.getPersistentDataContainer().set(amountKey, PersistentDataType.DOUBLE, amount);
            item.setItemMeta(meta);
        }
        return item;
    }

    @NotNull
    private ItemStack errorItem(@NotNull String message) {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<red><bold>Cannot Bet</bold></red>"));
            meta.lore(List.of(TextUtil.parse(message)));
            item.setItemMeta(meta);
        }
        return item;
    }

    @NotNull
    private ItemStack control(@NotNull Material material, @NotNull String name, @NotNull String action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(name));
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SpectateBetHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        ItemMeta meta = clicked.getItemMeta();
        if (meta == null) {
            return;
        }

        String action = meta.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) {
            return;
        }

        switch (action) {
            case "amount" -> {
                Double amount = meta.getPersistentDataContainer().get(amountKey, PersistentDataType.DOUBLE);
                if (amount == null) {
                    return;
                }
                Match match = plugin.getMatchManager().getMatchById(holder.getMatchId());
                if (match == null) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>That match has ended.");
                    plugin.getLiveMatchesGUI().open(player);
                    return;
                }
                BettingManager betting = plugin.getBettingManager();
                if (betting == null) {
                    TextUtil.sendPrefixed(player, "<red>Betting is currently unavailable.");
                    return;
                }
                boolean placed = betting.placeBet(player, match, holder.getTargetUuid(), amount);
                if (placed) {
                    try {
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
                    } catch (Throwable ignored) {
                    }
                    plugin.getSpectateMatchGUI().open(player, holder.getMatchId());
                }
            }
            case "back" -> plugin.getSpectateMatchGUI().open(player, holder.getMatchId());
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof SpectateBetHolder) {
            event.setCancelled(true);
        }
    }
}
