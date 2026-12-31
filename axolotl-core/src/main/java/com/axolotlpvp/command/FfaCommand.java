package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.util.TextUtil;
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

/**
 * Command handler for Free-For-All (FFA) deathmatches.
 * Supports /ffa, /ffa queue <kit>, /ffa leave, and /ffa status.
 */
public class FfaCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;

    public FfaCommand(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>Only players can execute FFA commands."));
            return true;
        }

        if (!CommandPermissions.require(player, "axolotlpvp.ffa")) {
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("gui") || args[0].equalsIgnoreCase("menu")) {
            // Hub GUI mirrors /ranked and /practice. Starting a match requires
            // an explicit queue or party selection so nobody is dropped into a fight.
            plugin.getFfaMenuGUI().open(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "queue", "join" -> {
                if (!ensureFfaEnabled(player)) return true;
                if (args.length < 2) {
                    // Without a kit, reuse the GUI kit picker instead of failing.
                    plugin.getFfaMenuGUI().openKitSelector(player);
                    return true;
                }
                Kit kit = plugin.getKitManager().getKit(args[1]);
                if (kit == null) {
                    TextUtil.sendPrefixed(player, "<red>Kit '<yellow>" + args[1] + "</yellow>' not found. Pick one from the FFA menu:");
                    plugin.getFfaMenuGUI().openKitSelector(player);
                    return true;
                }
                if (!kit.isEnabled()) {
                    TextUtil.sendPrefixed(player, "<red>Kit '<yellow>" + args[1] + "</yellow>' is currently disabled.");
                    return true;
                }
                boolean queued = plugin.getQueueManager().queueFfaPlayer(player, kit);
                if (!queued && plugin.getQueueManager().isInFfaQueue(player.getUniqueId())) {
                    plugin.getFfaMenuGUI().open(player);
                }
            }
            case "leave" -> {
                if (!plugin.getQueueManager().isInFfaQueue(player.getUniqueId())) {
                    TextUtil.sendPrefixed(player, "<red>You are not in an FFA queue.");
                    return true;
                }
                plugin.getQueueManager().leaveFfaQueue(player);
            }
            case "status" -> {
                TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>FFA QUEUE STATUS</bold></gradient>");
                int targetSize = plugin.getConfig().getInt("ffa.queue-size", 4);
                boolean any = false;
                for (Kit kit : plugin.getKitManager().getAllKits()) {
                    if (!kit.isEnabled()) continue;
                    int count = plugin.getQueueManager().getFfaQueueCount(kit.getId());
                    if (count > 0) {
                        any = true;
                        player.sendMessage(TextUtil.parse("<gray>• <yellow>" + kit.getDisplayName() + "</yellow>: <gold>" + count + "/" + targetSize + " players</gold>"));
                    }
                }
                if (!any) {
                    player.sendMessage(TextUtil.parse("<gray>No players are currently waiting in FFA queues. Join one with <yellow>/ffa queue <kit></yellow>!"));
                }
            }
            case "party" -> {
                if (!ensureFfaEnabled(player)) return true;
                if (args.length > 1) {
                    Kit kit = plugin.getKitManager().getKit(args[1]);
                    if (kit == null || !kit.isEnabled()) {
                        TextUtil.sendPrefixed(player, "<red>Kit '<yellow>" + args[1] + "</yellow>' " + (kit == null ? "not found." : "is currently disabled."));
                        return true;
                    }
                    plugin.getPartyManager().startPartyFfa(player, kit);
                    return true;
                }
                // No kit supplied: use the same kit-picker flow as /team ffa.
                plugin.getPartyKitSelectGUI().open(player, com.axolotlpvp.ui.gui.PartyKitSelectGUI.PartyMatchType.FFA);
            }
            default -> {
                // Check if user passed a kit name directly, e.g. /ffa spear
                Kit directKit = plugin.getKitManager().getKit(sub);
                if (directKit != null && directKit.isEnabled()) {
                    if (!ensureFfaEnabled(player)) return true;
                    // Direct kit always means "join the queue". Party scrimmages
                    // require the explicit /ffa party or /team ffa form.
                    plugin.getQueueManager().queueFfaPlayer(player, directKit);
                    return true;
                }
                sendHelp(player);
            }
        }

        return true;
    }

    private boolean ensureFfaEnabled(@NotNull Player player) {
        try {
            if (plugin.getConfig().getBoolean("ffa.enabled", true)) {
                return true;
            }
        } catch (Throwable ignored) {
            return true;
        }
        TextUtil.sendPrefixed(player, "<red>FFA matchmaking is currently disabled on this server.");
        return false;
    }

    private void sendHelp(@NotNull Player player) {
        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>FREE-FOR-ALL (FFA) COMMANDS</bold></gradient>");
        player.sendMessage(TextUtil.parse("<yellow>/ffa <gray>- Open the FFA matchmaking GUI"));
        player.sendMessage(TextUtil.parse("<yellow>/ffa queue [kit] <gray>- Join the queue (opens the kit picker without a kit)"));
        player.sendMessage(TextUtil.parse("<yellow>/ffa <kit> <gray>- Quick-queue for a 4-player deathmatch"));
        player.sendMessage(TextUtil.parse("<yellow>/ffa leave <gray>- Leave the active FFA queue"));
        player.sendMessage(TextUtil.parse("<yellow>/ffa status <gray>- View active FFA queues"));
        player.sendMessage(TextUtil.parse("<yellow>/ffa party [kit] <gray>- Start a party FFA (opens the kit/map picker without a kit)"));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>(Arrays.asList("gui", "menu", "queue", "join", "leave", "status", "party"));
            for (Kit k : plugin.getKitManager().getAllKits()) {
                if (k.isEnabled()) list.add(k.getId());
            }
            return list;
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("queue") || args[0].equalsIgnoreCase("join") || args[0].equalsIgnoreCase("party"))) {
            List<String> list = new ArrayList<>();
            for (Kit k : plugin.getKitManager().getAllKits()) {
                if (k.isEnabled()) list.add(k.getId());
            }
            return list;
        }
        return Collections.emptyList();
    }
}
