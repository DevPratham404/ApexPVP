package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.bot.BotDifficulty;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.types.SimulatedDuelMatch;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.Rank;
import com.axolotlpvp.util.TextUtil;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Administrative master command for AxolotlPvP:
 * /axel simduel <kit> [difficulty] [stake]
 * /axel eco <give|take|set> <player> <amount>
 * /axel reload
 * /axel help
 */
public class AxelCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;

    public AxelCommand(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "simduel" -> {
                return handleSimDuel(sender, args);
            }
            case "arena" -> {
                // Legacy alias: /arena is the single arena management command.
                String forwarded = args.length <= 1
                        ? "arena"
                        : "arena " + String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                return Bukkit.dispatchCommand(sender, forwarded);
            }
            case "editor" -> {
                if (!sender.hasPermission("axolotlpvp.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to access the admin editor."));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can open the visual editor."));
                    return true;
                }
                plugin.getAdminEditorGUI().open(player);
                return true;
            }
            case "eco" -> {
                return handleEco(sender, args);
            }
            case "elo" -> {
                return handleElo(sender, args);
            }
            case "rank" -> {
                return handleRank(sender, args);
            }
            case "leave" -> {
                return handleLeave(sender);
            }
            case "reload" -> {
                if (!sender.hasPermission("axolotlpvp.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to run this command."));
                    return true;
                }
                plugin.reloadAllConfigs();
                TextUtil.sendPrefixed(sender, "<green>AxolotlPvP reloaded: config, messages, kits, arenas, queue tuning, and caches.");
                return true;
            }
            default -> {
                sendHelp(sender);
                return true;
            }
        }
    }

    private boolean handleSimDuel(CommandSender sender, String[] args) {
        if (!sender.hasPermission("axolotlpvp.simduel") && !sender.hasPermission("axolotlpvp.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission to run simulated duels."));
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>This command can only be run by players in-game."));
            return true;
        }

        if (!plugin.isCitizensAvailable()) {
            TextUtil.sendPrefixed(player, "<red>Simulation engine is currently locked (Citizens 2 API is required).");
            return true;
        }

        if (plugin.getMatchManager().isInMatch(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a match!");
            return true;
        }

        if (plugin.getQueueManager().isInQueue(player.getUniqueId())) {
            TextUtil.sendPrefixed(player, "<red>You must leave the matchmaking queue before starting a simulation.");
            return true;
        }

        Kit kit = null;
        if (args.length > 1) {
            kit = plugin.getKitManager().getKit(args[1]);
        }
        if (kit == null) {
            kit = plugin.getKitManager().getAllKits().stream().findFirst().orElse(null);
            if (kit == null) {
                TextUtil.sendPrefixed(player, "<red>No kits configured.");
                return true;
            }
        }

        String diffStr = (args.length > 2) ? args[2] : "MEDIUM";
        BotDifficulty difficulty = BotDifficulty.fromString(diffStr);

        double stake = 0.0;
        if (args.length > 3) {
            try {
                stake = Double.parseDouble(args[3]);
                if (!Double.isFinite(stake) || stake < 0.0) {
                    TextUtil.sendPrefixed(player, "<red>Stake amount must be a non-negative finite number.");
                    return true;
                }
            } catch (NumberFormatException e) {
                TextUtil.sendPrefixed(player, "<red>Invalid stake amount: " + args[3]);
                return true;
            }
        }

        // Validate stake balance
        if (stake > 0.0) {
            Economy eco = plugin.getEconomy();
            if (eco == null) {
                TextUtil.sendPrefixed(player, "<red>Economy system is unavailable. Staked duels cannot be started.");
                return true;
            }
            if (!eco.has(player, stake)) {
                TextUtil.sendPrefixed(player, "<red>You need at least <gold>" + stake + "</gold> coins to wager this amount!");
                return true;
            }
        }

        ArenaInstance arenaInstance = plugin.getArenaManager().findAvailableInstanceForKit(kit.getId());
        if (arenaInstance == null) {
            TextUtil.sendPrefixed(player, "<yellow>No arenas are currently available for this kit. Auto-scaling instance, please try in a moment...");
            return true;
        }

        SimulatedDuelMatch match = new SimulatedDuelMatch(plugin, arenaInstance, kit, player, difficulty, stake);
        plugin.getMatchManager().registerMatch(match);
        match.start();

        TextUtil.sendPrefixed(player, "<green>Launched simulated competitive duel against <gold>Sim_"
                + difficulty.getDisplayName() + "</gold>! (Kit: " + kit.getDisplayName() + ", Stake: " + stake + ")");
        return true;
    }

    private boolean handleLeave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>This command can only be run by players."));
            return true;
        }

        Match match = plugin.getMatchManager().getMatch(player);
        if (match == null) {
            TextUtil.sendPrefixed(player, "<red>You are not currently in a match.");
            return true;
        }
        if (!match.forfeit(player)) {
            TextUtil.sendPrefixed(player, "<red>That match has already ended.");
            return true;
        }
        TextUtil.sendPrefixed(player, "<yellow>You forfeited the match. You will be returned to the lobby when cleanup finishes.");
        return true;
    }

    private boolean handleEco(CommandSender sender, String[] args) {
        if (!sender.hasPermission("axolotlpvp.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission to manage economy."));
            return true;
        }

        if (args.length < 4) {
            sender.sendMessage(TextUtil.parse("<yellow>Usage: /axel eco <give|take|set> <player> <amount>"));
            return true;
        }

        String action = args[1].toLowerCase();
        String targetName = args[2];
        double amount;
        try {
            amount = Double.parseDouble(args[3]);
            if (!Double.isFinite(amount) || amount < 0) {
                sender.sendMessage(TextUtil.parse("<red>Amount must be a non-negative finite number."));
                return true;
            }
        } catch (NumberFormatException e) {
            sender.sendMessage(TextUtil.parse("<red>Invalid number: " + args[3]));
            return true;
        }

        Economy economy = plugin.getEconomy();
        if (economy == null) {
            sender.sendMessage(TextUtil.parse("<red>Vault Economy is not enabled."));
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        Player onlineTarget = Bukkit.getPlayer(targetName);
        PlayerProfile profile = (onlineTarget != null) ? plugin.getProfileManager().getProfile(onlineTarget.getUniqueId()) : null;

        switch (action) {
            case "give" -> {
                economy.depositPlayer(target, amount);
                if (profile != null) {
                    profile.addCoins(amount);
                }
                TextUtil.sendPrefixed(sender, "<green>Deposited <gold>" + amount + " coins</gold> to <yellow>"
                        + (target.getName() != null ? target.getName() : targetName) + "</yellow>. New balance: <gold>"
                        + String.format("%.2f", economy.getBalance(target)) + "</gold>");
            }
            case "take" -> {
                economy.withdrawPlayer(target, amount);
                if (profile != null) {
                    profile.deductCoins(amount);
                }
                TextUtil.sendPrefixed(sender, "<green>Withdrew <gold>" + amount + " coins</gold> from <yellow>"
                        + (target.getName() != null ? target.getName() : targetName) + "</yellow>. New balance: <gold>"
                        + String.format("%.2f", economy.getBalance(target)) + "</gold>");
            }
            case "set" -> {
                double current = economy.getBalance(target);
                if (amount > current) {
                    economy.depositPlayer(target, amount - current);
                } else if (amount < current) {
                    economy.withdrawPlayer(target, current - amount);
                }
                if (profile != null) {
                    profile.setCoins(amount);
                }
                TextUtil.sendPrefixed(sender, "<green>Set balance of <yellow>"
                        + (target.getName() != null ? target.getName() : targetName) + "</yellow> to <gold>"
                        + String.format("%.2f", amount) + " coins</gold>.");
            }
            default -> {
                sender.sendMessage(TextUtil.parse("<yellow>Unknown action. Usage: /axel eco <give|take|set> <player> <amount>"));
            }
        }

        return true;
    }

    private boolean handleElo(CommandSender sender, String[] args) {
        if (!sender.hasPermission("axolotlpvp.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission to manage player ELO."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(TextUtil.parse("<yellow>Usage: /axel elo <get|give|take|set> <player> [amount]"));
            return true;
        }
        String action = args[1].toLowerCase();
        if (!action.equals("get") && !action.equals("give") && !action.equals("take") && !action.equals("set")) {
            sender.sendMessage(TextUtil.parse("<yellow>Unknown ELO action. Usage: /axel elo <get|give|take|set> <player> [amount]"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null || !target.isOnline()) {
            TextUtil.sendPrefixed(sender, "<red>Player '<yellow>" + args[2] + "</yellow>' is not online.");
            return true;
        }
        PlayerProfile profile = plugin.getProfileManager().getProfile(target.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(sender, "<red>Profile data for " + target.getName() + " is not loaded.");
            return true;
        }
        if (action.equals("get")) {
            TextUtil.sendPrefixed(sender, "<gold>" + target.getName() + "</gold> has <yellow>" + profile.getElo()
                    + " ELO</yellow> and rank " + profile.getRank().getMiniMessageDisplay() + "<reset>.");
            return true;
        }
        if (args.length < 4) {
            sender.sendMessage(TextUtil.parse("<yellow>Usage: /axel elo <give|take|set> <player> <amount>"));
            return true;
        }
        int amount;
        try {
            amount = Integer.parseInt(args[3]);
            if (amount < 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            sender.sendMessage(TextUtil.parse("<red>ELO amount must be a non-negative integer."));
            return true;
        }
        int before = profile.getElo();
        int after;
        switch (action) {
            case "give" -> after = profile.modifyElo(amount);
            case "take" -> after = profile.modifyElo(-amount);
            default -> {
                profile.setElo(amount);
                after = profile.getElo();
            }
        }
        plugin.getProfileManager().saveProfile(profile);
        TextUtil.sendPrefixed(sender, "<green>Updated ELO of <gold>" + target.getName() + "</gold>: <gray>"
                + before + " → <yellow>" + after + "</yellow> <gray>(rank "
                + profile.getRank().getDisplayName() + ").</gray>");
        return true;
    }

    private boolean handleRank(CommandSender sender, String[] args) {
        if (!sender.hasPermission("axolotlpvp.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission to manage player ranks."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(TextUtil.parse("<yellow>Usage: /axel rank <get|set|rankup|reset> <player> [rank]"));
            return true;
        }
        String action = args[1].toLowerCase();
        if (!action.equals("get") && !action.equals("set") && !action.equals("rankup") && !action.equals("reset")) {
            sender.sendMessage(TextUtil.parse("<yellow>Unknown rank action. Usage: /axel rank <get|set|rankup|reset> <player> [rank]"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null || !target.isOnline()) {
            TextUtil.sendPrefixed(sender, "<red>Player '<yellow>" + args[2] + "</yellow>' is not online.");
            return true;
        }
        PlayerProfile profile = plugin.getProfileManager().getProfile(target.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(sender, "<red>Profile data for " + target.getName() + " is not loaded.");
            return true;
        }
        switch (action) {
            case "get" -> {
                TextUtil.sendPrefixed(sender, "<gold>" + target.getName() + "</gold> is rank "
                        + profile.getRank().getMiniMessageDisplay() + "<reset> with <yellow>"
                        + profile.getElo() + " ELO</yellow>.");
            }
            case "set" -> {
                if (args.length < 4) {
                    sender.sendMessage(TextUtil.parse("<yellow>Usage: /axel rank set <player> <rank>"));
                    sender.sendMessage(TextUtil.parse("<gray>Valid ranks: " + rankNames()));
                    return true;
                }
                Rank rank = Rank.parseStrict(args[3]);
                if (rank == null) {
                    TextUtil.sendPrefixed(sender, "<red>Unknown rank '<yellow>" + args[3] + "</yellow>'. Valid ranks: <gray>"
                            + rankNames());
                    return true;
                }
                Rank before = profile.getRank();
                profile.setRank(rank);
                plugin.getProfileManager().saveProfile(profile);
                TextUtil.sendPrefixed(sender, "<green>Set rank of <gold>" + target.getName() + "</gold> from "
                        + before.getMiniMessageDisplay() + "<green> to " + rank.getMiniMessageDisplay() + "<green>.");
            }
            case "rankup" -> {
                Rank before = profile.getRank();
                Rank next = before.getNextRank();
                boolean promoted = plugin.getProfileManager().adminRankup(profile, target);
                if (promoted) {
                    TextUtil.sendPrefixed(sender, "<green>Promoted <gold>" + target.getName() + "</gold> to "
                            + profile.getRank().getMiniMessageDisplay() + "<green> (ELO " + profile.getElo() + ").");
                } else if (next == null) {
                    TextUtil.sendPrefixed(sender, "<yellow>" + target.getName() + " is already at the pinnacle rank.");
                } else {
                    TextUtil.sendPrefixed(sender, "<yellow>" + target.getName() + " needs <gold>"
                            + next.getEloThreshold() + " ELO</gold> to reach " + next.getMiniMessageDisplay()
                            + "<yellow> (currently " + profile.getElo() + ").");
                }
            }
            case "reset" -> {
                profile.setRank(Rank.COPPER_1);
                profile.setElo(800);
                plugin.getProfileManager().saveProfile(profile);
                TextUtil.sendPrefixed(sender, "<green>Reset <gold>" + target.getName()
                        + "</gold> to <yellow>COPPER_1</yellow> and <yellow>800 ELO</yellow>.");
            }
            default -> {
            }
        }
        return true;
    }

    private static String rankNames() {
        return Arrays.stream(Rank.values()).map(Rank::name).reduce((a, b) -> a + ", " + b).orElse("");
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray> <gradient:#00FFAA:#00AAFF><bold>AXOLOTLPVP COMMANDS</bold></gradient> <dark_gray>──────────────────────────────</dark_gray>"));
        sender.sendMessage(TextUtil.parse("<gold>/axel editor <gray>- Open the Visual In-Game Admin Editor GUI"));
        sender.sendMessage(TextUtil.parse("<gold>/axel arena ... <gray>- Alias for /arena (arena management & wizard)"));
        sender.sendMessage(TextUtil.parse("<gold>/axel simduel <kit> [difficulty] [stake] <gray>- Solo 2-player combat simulation"));
        sender.sendMessage(TextUtil.parse("<gold>/axel eco <give|take|set> <player> <amount> <gray>- Administrative economy management"));
        sender.sendMessage(TextUtil.parse("<gold>/axel elo <get|give|take|set> <player> [amount] <gray>- View or adjust player ELO"));
        sender.sendMessage(TextUtil.parse("<gold>/axel rank <get|set|rankup|reset> <player> [rank] <gray>- View or manage player ranks"));
        sender.sendMessage(TextUtil.parse("<gold>/axel leave <gray>- Forfeit your current match"));
        sender.sendMessage(TextUtil.parse("<gold>/axel reload <gray>- Reload configuration files"));
        sender.sendMessage(TextUtil.parse("<gold>/stats [player] <gray>- View player ranking profile"));
        sender.sendMessage(TextUtil.parse("<gold>/top [elo|wins|streak|<kit>] <gray>- Competitive leaderboards"));
        sender.sendMessage(TextUtil.parse("<gold>/bet <player> <amount> <gray>- Wager on active duel combatants"));
        sender.sendMessage(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>(Arrays.asList("editor", "simduel", "eco", "elo", "rank", "leave", "reload", "arena", "help"));
            return list;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("simduel")) {
            if (args.length == 2) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getAllKits()) kits.add(k.getId());
                return kits;
            } else if (args.length == 3) {
                return Arrays.asList("EASY", "MEDIUM", "HARD", "HACKER");
            } else if (args.length == 4) {
                return Arrays.asList("0", "50", "100", "250", "500");
            }
        } else if (sub.equals("elo")) {
            if (args.length == 2) {
                return Arrays.asList("get", "give", "take", "set");
            } else if (args.length == 3) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) players.add(p.getName());
                return players;
            } else if (args.length == 4) {
                return Arrays.asList("50", "100", "250", "500");
            }
        } else if (sub.equals("rank")) {
            if (args.length == 2) {
                return Arrays.asList("get", "set", "rankup", "reset");
            } else if (args.length == 3) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) players.add(p.getName());
                return players;
            } else if (args.length == 4 && args[1].equalsIgnoreCase("set")) {
                List<String> ranks = new ArrayList<>();
                for (Rank rank : Rank.values()) ranks.add(rank.name());
                return ranks;
            }
        } else if (sub.equals("eco")) {
            if (args.length == 2) {
                return Arrays.asList("give", "take", "set");
            } else if (args.length == 3) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) players.add(p.getName());
                return players;
            } else if (args.length == 4) {
                return Arrays.asList("100", "500", "1000", "5000");
            }
        }

        return Collections.emptyList();
    }
}
