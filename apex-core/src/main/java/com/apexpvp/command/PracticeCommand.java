package com.apexpvp.command;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.bot.BotDifficulty;
import com.apexpvp.kit.Kit;
import com.apexpvp.util.TextUtil;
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
 * Handles launching PvE practice bot matches:
 * /practice                       → practice GUI (solo/team → kit → difficulty)
 * /practice <kit> [difficulty]    → direct solo practice fast path
 */
public class PracticeCommand implements CommandExecutor, TabCompleter {

    private final ApexPvPPlugin plugin;

    public PracticeCommand(@NotNull ApexPvPPlugin plugin) {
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

        if (!CommandPermissions.require(player, "apexpvp.practice")) {
            return true;
        }

        if (!plugin.isCitizensAvailable()) {
            TextUtil.sendPrefixed(player, "<red>Practice Bot combat is currently unavailable (Citizens 2 API is required).");
            return true;
        }

        if (plugin.getMatchManager().isInMatch(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a match!");
            return true;
        }

        if (plugin.getQueueManager().isInQueue(player.getUniqueId())) {
            TextUtil.sendPrefixed(player, "<red>You must leave the matchmaking queue before starting practice.");
            return true;
        }

        // No arguments opens the GUI, mirroring /ranked.
        if (args.length == 0 || args[0].equalsIgnoreCase("gui") || args[0].equalsIgnoreCase("menu")) {
            plugin.getPracticeMenuGUI().open(player);
            return true;
        }

        Kit kit = plugin.getKitManager().getKit(args[0]);
        if (kit != null && !kit.isEnabled()) {
            TextUtil.sendPrefixed(player, "<red>Kit '<gold>" + args[0] + "</gold>' is currently disabled.");
            return true;
        }
        if (kit == null) {
            kit = plugin.getKitManager().getAllKits().stream().filter(Kit::isEnabled).findFirst().orElse(null);
        }
        if (kit == null) {
            TextUtil.sendPrefixed(player, "<red>No enabled kits configured.");
            return true;
        }

        BotDifficulty difficulty = (args.length > 1)
                ? BotDifficulty.fromString(args[1])
                : BotDifficulty.MEDIUM;

        plugin.getPracticeMenuGUI().startSoloPractice(player, kit, difficulty);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>();
            list.add("menu");
            for (Kit k : plugin.getKitManager().getAllKits()) if (k.isEnabled()) list.add(k.getId());
            return list;
        } else if (args.length == 2) {
            return Arrays.asList("EASY", "MEDIUM", "HARD", "HACKER");
        }
        return Collections.emptyList();
    }
}
