package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.bot.BotDifficulty;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.practice.BotFightMode;
import com.axolotlpvp.practice.PracticeManager;
import com.axolotlpvp.training.bot.BotTierProfile;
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
import java.util.Objects;

/**
 * Standalone practice hub:
 * <ul>
 *   <li>{@code /practice} — opens the Practice Hub (Bot Fights + Drills)</li>
 *   <li>{@code /practice stop} — leaves any active drill or practice bot fight</li>
 *   <li>{@code /practice <kit> [difficulty]} — legacy solo fast path</li>
 * </ul>
 */
public class PracticeCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;

    public PracticeCommand(@NotNull AxolotlPvPPlugin plugin) {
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

        if (!CommandPermissions.require(player, "axolotlpvp.practice")) {
            return true;
        }

        PracticeManager practiceManager = plugin.getPracticeManager();
        if (args.length > 0) {
            String sub = args[0].toLowerCase(java.util.Locale.ROOT);
            switch (sub) {
                case "stop", "leave", "quit", "exit" -> {
                    if (practiceManager == null) {
                        TextUtil.sendPrefixed(player, "<gray>You are not in a practice session.");
                    } else {
                        practiceManager.stop(player);
                    }
                    return true;
                }
                case "progress", "status" -> {
                    if (practiceManager == null) {
                        TextUtil.sendPrefixed(player, "<gray>You are not in a practice drill.");
                    } else {
                        practiceManager.openProgress(player);
                    }
                    return true;
                }
                case "restart", "reset" -> {
                    if (practiceManager == null) {
                        TextUtil.sendPrefixed(player, "<gray>You are not in a practice drill.");
                    } else {
                        practiceManager.restartDrill(player);
                    }
                    return true;
                }
                default -> {
                    // fall through to hub / legacy kit handling below
                }
            }
        }

        if (plugin.getMatchManager().isInMatch(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a match!");
            return true;
        }

        if (plugin.getQueueManager().isInQueue(player.getUniqueId())) {
            TextUtil.sendPrefixed(player, "<red>You must leave the matchmaking queue before starting practice.");
            return true;
        }

        if (practiceManager == null) {
            TextUtil.sendPrefixed(player, "<red>Practice is currently unavailable.");
            return true;
        }

        // No arguments opens the standalone Practice Hub.
        if (args.length == 0 || args[0].equalsIgnoreCase("gui") || args[0].equalsIgnoreCase("menu")) {
            if (practiceManager.isInDrill(player)) {
                TextUtil.sendPrefixed(player, "<red>You are already in a drill! Use <yellow>/practice stop</yellow> to exit.");
                return true;
            }
            practiceManager.openHub(player);
            return true;
        }

        // Legacy fast path: /practice <kit> [difficulty]
        if (practiceManager.isInDrill(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a drill! Use <yellow>/practice stop</yellow> to exit.");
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

        BotTierProfile tier;
        if (args.length > 1) {
            BotTierProfile explicit = BotTierProfile.fromStringNullable(args[1]);
            tier = explicit != null ? explicit : BotTierProfile.fromDifficulty(BotDifficulty.fromString(args[1]));
        } else {
            tier = BotTierProfile.fromDifficulty(BotDifficulty.MEDIUM);
        }
        practiceManager.startBotFight(player, BotFightMode.SOLO, kit.getId(), tier);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>();
            list.add("stop");
            list.add("progress");
            list.add("restart");
            list.add("menu");
            if (plugin.getKitManager() != null) {
                for (Kit k : plugin.getKitManager().getAllKits()) {
                    if (k.isEnabled()) list.add(k.getId());
                }
            }
            return list;
        } else if (args.length == 2) {
            return Arrays.asList("LT5", "LT4", "LT3", "LT2", "LT1", "HT1", "EASY", "MEDIUM", "HARD", "HACKER");
        }
        return Collections.emptyList();
    }
}
