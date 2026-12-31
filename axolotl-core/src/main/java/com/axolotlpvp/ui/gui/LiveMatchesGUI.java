package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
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
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Live match browser. Lists every match that is preparing, counting down, or in combat,
 * and lets the player open a match detail view to spectate or bet.
 */
public class LiveMatchesGUI implements Listener {

    private static final int PAGE_SIZE = 21;
    private static final int[] MATCH_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    public static final class LiveMatchesHolder implements InventoryHolder {
        private final int page;
        private Inventory inventory;

        public LiveMatchesHolder(int page) {
            this.page = Math.max(0, page);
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
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey matchKey;

    public LiveMatchesGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.actionKey = new NamespacedKey(plugin, "live_matches_action");
        this.matchKey = new NamespacedKey(plugin, "live_matches_match");
    }

    public void open(@NotNull Player player) {
        openPage(player, 0);
    }

    private void openPage(@NotNull Player player, int requestedPage) {
        List<Match> matches = liveMatches();
        int totalPages = Math.max(1, (int) Math.ceil(matches.size() / (double) PAGE_SIZE));
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));

        LiveMatchesHolder holder = new LiveMatchesHolder(page);
        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.parse("<dark_gray>Live Matches » Spectate & Bet"));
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

        inv.setItem(4, headerItem(matches.size(), page + 1, totalPages));

        int start = page * PAGE_SIZE;
        int end = Math.min(matches.size(), start + PAGE_SIZE);
        int slotIndex = 0;
        for (int i = start; i < end; i++) {
            inv.setItem(MATCH_SLOTS[slotIndex++], matchItem(matches.get(i)));
        }

        if (matches.isEmpty()) {
            inv.setItem(22, emptyItem());
        }

        if (page > 0) {
            inv.setItem(45, control(Material.ARROW, "<yellow>« Previous Page</yellow>", "prev"));
        }
        inv.setItem(49, control(Material.BARRIER, "<red>Close</red>", "close"));
        if (page < totalPages - 1) {
            inv.setItem(53, control(Material.ARROW, "<yellow>Next Page »</yellow>", "next"));
        }

        player.openInventory(inv);
    }

    @NotNull
    private List<Match> liveMatches() {
        List<Match> matches = new ArrayList<>();
        for (Match match : plugin.getMatchManager().getActiveMatches()) {
            MatchState state = match.getState();
            if (state != MatchState.ENDING && state != MatchState.CLEANUP) {
                matches.add(match);
            }
        }
        matches.sort(Comparator
                .comparingInt((Match m) -> m.getState().ordinal())
                .thenComparing(m -> m.getKit().getId()));
        return matches;
    }

    @NotNull
    private ItemStack headerItem(int count, int page, int totalPages) {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>LIVE MATCHES</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Matches available to watch: <yellow>" + count + "</yellow>"));
            lore.add(TextUtil.parse("<gray>Page <yellow>" + page + "</yellow>/<yellow>" + totalPages + "</yellow>"));
            lore.add(Component.empty());
            lore.add(TextUtil.parse("<green>Click a match</green> <gray>to spectate or bet.</gray>"));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    @NotNull
    private ItemStack matchItem(@NotNull Match match) {
        ItemStack base = match.getKit().getIcon();
        if (base == null || base.getType().isAir()) {
            base = new ItemStack(Material.DIAMOND_SWORD);
        } else {
            base = base.clone();
        }
        ItemMeta meta = base.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>" + match.getKit().getDisplayName() + "</bold></gold>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Map: <aqua>" + match.getArena().getTemplate().getDisplayName() + "</aqua>"));
            lore.add(TextUtil.parse("<gray>State: " + stateBadge(match.getState())));
            lore.add(TextUtil.parse("<gray>" + participantSummary(match)));
            int spectators = plugin.getSpectatorManager() != null
                    ? plugin.getSpectatorManager().getSpectatorCount(match.getMatchId()) : 0;
            lore.add(TextUtil.parse("<gray>Spectators: <yellow>" + spectators + "</yellow>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <gray>» Open match</gray>"));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "match");
            meta.getPersistentDataContainer().set(matchKey, PersistentDataType.STRING, match.getMatchId().toString());
            base.setItemMeta(meta);
        }
        return base;
    }

    @NotNull
    private ItemStack emptyItem() {
        ItemStack item = new ItemStack(Material.ENDER_EYE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<yellow><bold>No live matches right now</bold></yellow>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Start a duel or queue a match, then</gray>"));
            lore.add(TextUtil.parse("<gray>check back here to watch the action.</gray>"));
            meta.lore(lore);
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

    @NotNull
    static String stateBadge(@NotNull MatchState state) {
        return switch (state) {
            case PREPARING -> "<yellow>Preparing</yellow>";
            case COUNTDOWN -> "<gold>Countdown</gold>";
            case ACTIVE -> "<green>In Combat</green>";
            case ENDING -> "<red>Ending</red>";
            case CLEANUP -> "<dark_gray>Cleanup</dark_gray>";
        };
    }

    @NotNull
    static String participantSummary(@NotNull Match match) {
        Map<Integer, List<String>> teams = new LinkedHashMap<>();
        for (MatchParticipant part : match.getParticipants()) {
            teams.computeIfAbsent(part.getTeamIndex(), k -> new ArrayList<>()).add(part.getName());
        }
        if (teams.size() == 2) {
            List<List<String>> values = new ArrayList<>(teams.values());
            return String.join(", ", values.get(0)) + " <gray>vs</gray> " + String.join(", ", values.get(1));
        }
        List<String> names = new ArrayList<>();
        for (List<String> team : teams.values()) {
            names.addAll(team);
        }
        return String.join(", ", names);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof LiveMatchesHolder holder)) {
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
        try {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }

        switch (action) {
            case "match" -> {
                String raw = meta.getPersistentDataContainer().get(matchKey, PersistentDataType.STRING);
                if (raw == null) {
                    return;
                }
                try {
                    UUID matchId = UUID.fromString(raw);
                    player.closeInventory();
                    plugin.getSpectateMatchGUI().open(player, matchId);
                } catch (IllegalArgumentException ignored) {
                }
            }
            case "prev" -> openPage(player, holder.getPage() - 1);
            case "next" -> openPage(player, holder.getPage() + 1);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof LiveMatchesHolder) {
            event.setCancelled(true);
        }
    }
}
