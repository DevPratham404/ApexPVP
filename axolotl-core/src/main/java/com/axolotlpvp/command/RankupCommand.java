package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.Rank;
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
import java.util.List;
import java.util.Objects;

/**
 * Handles rank promotions when ELO threshold and currency rankup requirements are met.
 * Usage: /rankup
 *        /rankup <player>  (administrator promotion, no fee)
 */
public class RankupCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;

    public RankupCommand(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        // Admin target form: /rankup <player>
        if (args.length >= 1) {
            if (!sender.hasPermission("axolotlpvp.admin")) {
                TextUtil.sendPrefixed(sender, "<red>You do not have permission to rank up other players.");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null || !target.isOnline()) {
                TextUtil.sendPrefixed(sender, "<red>Player '<yellow>" + args[0] + "</yellow>' is not online.");
                return true;
            }
            PlayerProfile profile = plugin.getProfileManager().getProfile(target.getUniqueId());
            if (profile == null) {
                TextUtil.sendPrefixed(sender, "<red>Profile data for " + target.getName() + " is not loaded.");
                return true;
            }
            Rank current = profile.getRank();
            Rank next = current.getNextRank();
            if (next == null) {
                TextUtil.sendPrefixed(sender, "<yellow>" + target.getName() + " is already at the pinnacle rank ("
                        + current.getDisplayName() + ").");
                return true;
            }
            boolean promoted = plugin.getProfileManager().adminRankup(profile, target);
            if (promoted) {
                TextUtil.sendPrefixed(sender, "<green>Promoted <gold>" + target.getName() + "</gold> to "
                        + profile.getRank().getMiniMessageDisplay() + "<green> (ELO " + profile.getElo() + ").");
            } else {
                TextUtil.sendPrefixed(sender, "<yellow>" + target.getName() + " is currently "
                        + current.getMiniMessageDisplay() + "<yellow> with <gold>" + profile.getElo()
                        + " ELO</gold>. They need <gold>" + next.getEloThreshold()
                        + " ELO</gold> to reach " + next.getMiniMessageDisplay() + "<yellow>.");
            }
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>This command can only be run by players. Use /rankup <player> as an admin."));
            return true;
        }

        if (!CommandPermissions.require(player, "axolotlpvp.rankup")) {
            return true;
        }

        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(player, "<red>Profile data not loaded.");
            return true;
        }

        boolean promoted = plugin.getProfileManager().checkAndApplyRankup(profile, player, true);
        if (promoted) {
            return true;
        }

        Rank currentRank = profile.getRank();
        Rank nextRank = currentRank.getNextRank();

        if (nextRank == null) {
            TextUtil.sendPrefixed(player, "<gold>You are already at the pinnacle rank (<yellow>" + currentRank.getDisplayName() + "</yellow>)!");
            return true;
        }

        int currentElo = profile.getElo();
        int diff = Math.max(0, nextRank.getEloThreshold() - currentElo);
        TextUtil.sendPrefixed(player, "<yellow>Rankups are automatic! <gray>You are currently " + currentRank.getMiniMessageDisplay() +
                "<gray>. Reach <gold>" + nextRank.getEloThreshold() + " ELO</gold> (<yellow>" + diff + "</yellow> more ELO) to automatically advance to " +
                nextRank.getMiniMessageDisplay() + "<gray>!");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (args.length == 1 && sender.hasPermission("axolotlpvp.admin")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                names.add(player.getName());
            }
            return names;
        }
        return java.util.Collections.emptyList();
    }
}
