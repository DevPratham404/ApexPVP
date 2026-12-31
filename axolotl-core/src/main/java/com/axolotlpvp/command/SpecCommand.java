package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Player-facing spectate command:
 * <ul>
 *   <li>{@code /spec} — open the live match browser</li>
 *   <li>{@code /spec <player>} — open that player's live match</li>
 *   <li>{@code /spec leave} — stop spectating and return</li>
 * </ul>
 */
public class SpecCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;

    public SpecCommand(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>This command can only be run by players."));
            return true;
        }

        if (!CommandPermissions.require(player, "axolotlpvp.spec")) {
            return true;
        }

        if (args.length == 0
                || args[0].equalsIgnoreCase("menu")
                || args[0].equalsIgnoreCase("gui")
                || args[0].equalsIgnoreCase("list")) {
            plugin.getLiveMatchesGUI().open(player);
            return true;
        }

        String sub = args[0];
        if (sub.equalsIgnoreCase("leave") || sub.equalsIgnoreCase("stop") || sub.equalsIgnoreCase("exit")) {
            if (plugin.getSpectatorManager() == null || !plugin.getSpectatorManager().isSpectating(player)) {
                TextUtil.sendPrefixed(player, "<red>You are not currently spectating a match.");
                return true;
            }
            plugin.getSpectatorManager().leave(player);
            return true;
        }

        Player target = Bukkit.getPlayer(sub);
        if (target == null || !target.isOnline()) {
            TextUtil.sendPrefixed(player, "<red>Player '<yellow>" + sub + "</yellow>' is not online.");
            return true;
        }

        Match match = plugin.getMatchManager().getMatch(target);
        if (match == null || match.getState() == MatchState.CLEANUP) {
            TextUtil.sendPrefixed(player, "<red>" + target.getName() + " is not currently in a match.");
            return true;
        }

        plugin.getSpectateMatchGUI().open(player, match.getMatchId());
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (args.length != 1) {
            return Collections.emptyList();
        }

        String prefix = args[0].toLowerCase();
        List<String> options = new ArrayList<>();
        options.add("leave");
        for (Player online : Bukkit.getOnlinePlayers()) {
            Match match = plugin.getMatchManager().getMatch(online);
            if (match != null && match.getState() != MatchState.CLEANUP) {
                options.add(online.getName());
            }
        }
        options.sort(String.CASE_INSENSITIVE_ORDER);
        List<String> filtered = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(prefix)) {
                filtered.add(option);
            }
        }
        return filtered;
    }
}
