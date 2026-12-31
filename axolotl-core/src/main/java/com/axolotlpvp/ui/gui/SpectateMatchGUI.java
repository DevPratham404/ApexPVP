package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.economy.BettingManager;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.match.MatchState;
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
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Match detail view for a single live match. Shows the teams, the current spectator pool,
 * and lets the player either start spectating or pick a participant to bet on.
 */
public class SpectateMatchGUI implements Listener {

    private static final int[] PARTICIPANT_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public static final class SpectateMatchHolder implements InventoryHolder {
        private final UUID matchId;
        private Inventory inventory;

        public SpectateMatchHolder(@NotNull UUID matchId) {
            this.matchId = Objects.requireNonNull(matchId, "matchId cannot be null");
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
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey targetKey;

    public SpectateMatchGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.actionKey = new NamespacedKey(plugin, "spectate_action");
        this.targetKey = new NamespacedKey(plugin, "spectate_target");
    }

    public void open(@NotNull Player player, @NotNull UUID matchId) {
        Match match = plugin.getMatchManager().getMatchById(matchId);
        if (match == null) {
            TextUtil.sendPrefixed(player, "<red>That match is no longer available.");
            plugin.getLiveMatchesGUI().open(player);
            return;
        }

        SpectateMatchHolder holder = new SpectateMatchHolder(matchId);
        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.parse("<dark_gray>Match » " + match.getKit().getDisplayName()));
        holder.setInventory(inv);

        ItemStack filler = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Component.empty());
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, filler);
        }

        inv.setItem(4, spectateButton(player, match));
        inv.setItem(0, matchInfo(match));

        List<MatchParticipant> participants = match.getParticipants();
        int index = 0;
        for (MatchParticipant participant : participants) {
            if (index >= PARTICIPANT_SLOTS.length) {
                break;
            }
            inv.setItem(PARTICIPANT_SLOTS[index++], participantItem(player, match, participant));
        }

        inv.setItem(45, control(Material.ARROW, "<yellow>« Back to Live Matches</yellow>", "back"));
        inv.setItem(49, control(Material.COMPASS, "<green>Refresh</green>", "refresh"));
        inv.setItem(53, control(Material.BARRIER, "<red>Close</red>", "close"));

        player.openInventory(inv);
    }

    @NotNull
    private ItemStack matchInfo(@NotNull Match match) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>MATCH INFORMATION</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Kit: <yellow>" + match.getKit().getDisplayName() + "</yellow>"));
            lore.add(TextUtil.parse("<gray>Map: <aqua>" + match.getArena().getTemplate().getDisplayName() + "</aqua>"));
            lore.add(TextUtil.parse("<gray>State: " + LiveMatchesGUI.stateBadge(match.getState())));
            lore.add(TextUtil.parse("<gray>Format: <white>" + formatLabel(match) + "</white>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));

            BettingManager betting = plugin.getBettingManager();
            boolean bettingOpen = isBettingOpen(match);
            if (betting != null) {
                BettingManager.MatchBettingPool pool = betting.getPool(match.getMatchId());
                double total = pool != null ? pool.getTotalPot() : 0.0;
                lore.add(TextUtil.parse("<gray>Spectator pool: <gold>" + String.format("%.2f", total) + " coins</gold>"));
            }
            double minBet = betting != null ? betting.getMinBet() : 10.0;
            lore.add(TextUtil.parse("<gray>Minimum bet: <gold>" + String.format("%.2f", minBet) + " coins</gold>"));
            lore.add(TextUtil.parse(bettingOpen
                    ? "<green>Betting is OPEN</green> <gray>— click a player below.</gray>"
                    : "<red>Betting is closed</red> <gray>for this match phase.</gray>"));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @NotNull
    private ItemStack spectateButton(@NotNull Player player, @NotNull Match match) {
        boolean participant = match.isParticipant(player.getUniqueId());
        boolean watching = plugin.getSpectatorManager() != null
                && match.getMatchId().equals(plugin.getSpectatorManager().getSpectatedMatchId(player));
        boolean finished = match.getState() == MatchState.CLEANUP;

        Material material = participant || finished
                ? Material.BARRIER
                : (watching ? Material.LIME_DYE : Material.ENDER_EYE);
        String action = watching ? "leave_spectate" : "spectate";

        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(watching
                    ? "<green><bold>LEAVE SPECTATING</bold></green>"
                    : "<gradient:#00FFAA:#00AAFF><bold>SPECTATE MATCH</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            if (participant) {
                lore.add(TextUtil.parse("<red>You are a combatant in this match.</red>"));
            } else if (finished) {
                lore.add(TextUtil.parse("<red>This match has already finished.</red>"));
            } else if (watching) {
                lore.add(TextUtil.parse("<gray>Return to your previous location.</gray>"));
            } else {
                lore.add(TextUtil.parse("<gray>Watch this match from the arena's</gray>"));
                lore.add(TextUtil.parse("<gray>spectator spawn in spectator mode.</gray>"));
            }
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <gray>» " + (watching ? "Stop watching" : "Start watching") + "</gray>"));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            item.setItemMeta(meta);
        }
        return item;
    }

    @NotNull
    private ItemStack participantItem(@NotNull Player viewer, @NotNull Match match, @NotNull MatchParticipant participant) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = item.getItemMeta();
        if (rawMeta instanceof SkullMeta skullMeta) {
            try {
                skullMeta.setOwningPlayer(Bukkit.getOfflinePlayer(participant.getUuid()));
            } catch (Throwable ignored) {
            }
            item.setItemMeta(skullMeta);
        }

        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String team = teamLabel(match, participant);
            meta.displayName(TextUtil.parse("<gold><bold>" + participant.getName() + "</bold></gold>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Side: <aqua>" + team + "</aqua>"));
            lore.add(TextUtil.parse("<gray>Status: " + (participant.isAlive() ? "<green>Alive</green>" : "<red>Eliminated</red>")));

            BettingManager betting = plugin.getBettingManager();
            if (betting != null) {
                BettingManager.MatchBettingPool pool = betting.getPool(match.getMatchId());
                double onPlayer = pool != null ? pool.getTotalBetsFor(participant.getUuid()) : 0.0;
                lore.add(TextUtil.parse("<gray>Bets on " + participant.getName() + ": <gold>"
                        + String.format("%.2f", onPlayer) + " coins</gold>"));
            }

            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            if (isBettingOpen(match) && !match.isParticipant(viewer.getUniqueId())) {
                lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <gray>» Bet on " + participant.getName() + "</gray>"));
            } else {
                lore.add(TextUtil.parse("<red>Betting is closed for this match.</red>"));
            }
            meta.lore(lore);
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "bet");
            meta.getPersistentDataContainer().set(targetKey, PersistentDataType.STRING, participant.getUuid().toString());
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

    private boolean isBettingOpen(@NotNull Match match) {
        BettingManager betting = plugin.getBettingManager();
        boolean enabled = betting == null || betting.isBettingEnabled();
        return enabled && (match.getState() == MatchState.PREPARING || match.getState() == MatchState.COUNTDOWN);
    }

    @NotNull
    static String formatLabel(@NotNull Match match) {
        Map<Integer, List<String>> teams = new LinkedHashMap<>();
        for (MatchParticipant part : match.getParticipants()) {
            teams.computeIfAbsent(part.getTeamIndex(), k -> new ArrayList<>()).add(part.getName());
        }
        if (teams.size() == 2) {
            List<List<String>> values = new ArrayList<>(teams.values());
            if (values.get(0).size() == 1 && values.get(1).size() == 1) {
                return "1v1 Duel";
            }
            return values.get(0).size() + "v" + values.get(1).size() + " Team Match";
        }
        if (teams.size() > 2) {
            return teams.size() + "-Player FFA";
        }
        return "Custom Match";
    }

    @NotNull
    static String teamLabel(@NotNull Match match, @NotNull MatchParticipant participant) {
        Map<Integer, List<String>> teams = new LinkedHashMap<>();
        for (MatchParticipant part : match.getParticipants()) {
            teams.computeIfAbsent(part.getTeamIndex(), k -> new ArrayList<>()).add(part.getName());
        }
        if (teams.size() <= 1) {
            return "Solo";
        }
        if (teams.size() == 2) {
            return participant.getTeamIndex() == 0 ? "Team 1" : "Team 2";
        }
        return "FFA";
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SpectateMatchHolder holder)) {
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

        Match match = plugin.getMatchManager().getMatchById(holder.getMatchId());
        if (match == null) {
            player.closeInventory();
            TextUtil.sendPrefixed(player, "<red>That match has ended.");
            plugin.getLiveMatchesGUI().open(player);
            return;
        }

        try {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }

        switch (action) {
            case "spectate" -> {
                if (plugin.getSpectatorManager() != null && plugin.getSpectatorManager().spectate(player, match)) {
                    player.closeInventory();
                }
            }
            case "leave_spectate" -> {
                if (plugin.getSpectatorManager() != null) {
                    plugin.getSpectatorManager().leave(player);
                }
                open(player, holder.getMatchId());
            }
            case "bet" -> {
                String rawTarget = meta.getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
                if (rawTarget == null) {
                    return;
                }
                if (!isBettingOpen(match)) {
                    TextUtil.sendPrefixed(player, "<red>Betting is closed for this match.");
                    return;
                }
                if (match.isParticipant(player.getUniqueId())) {
                    TextUtil.sendPrefixed(player, "<red>You cannot bet on a match you are playing in.");
                    return;
                }
                try {
                    UUID targetUuid = UUID.fromString(rawTarget);
                    plugin.getSpectateBetGUI().open(player, holder.getMatchId(), targetUuid);
                } catch (IllegalArgumentException ignored) {
                }
            }
            case "refresh" -> open(player, holder.getMatchId());
            case "back" -> plugin.getLiveMatchesGUI().open(player);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof SpectateMatchHolder) {
            event.setCancelled(true);
        }
    }
}
