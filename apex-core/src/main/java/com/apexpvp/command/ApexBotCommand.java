package com.apexpvp.command;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.arena.ArenaInstance;
import com.apexpvp.kit.Kit;
import com.apexpvp.match.Match;
import com.apexpvp.match.MatchState;
import com.apexpvp.match.types.BotMatch;
import com.apexpvp.training.bot.BotTierProfile;
import com.apexpvp.training.bot.OnnxBotController;
import com.apexpvp.training.bot.OnnxBotModelManager;
import com.apexpvp.training.bot.SelfPlayConfig;
import com.apexpvp.training.bot.SelfPlayManager;
import com.apexpvp.training.bot.SkillEpisodeStats;
import com.apexpvp.util.TextUtil;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Administrative command for testing and inspecting Behavior Cloning ONNX bots.
 *
 * <pre>
 * /apexbot test &lt;kit&gt; [tier]   start a practice match against the tier-scaled model
 * /apexbot stop                 end your current practice match
 * /apexbot selftest &lt;kit&gt; [tier] [ticks] [spawnDistance]  console-only NPC-vs-NPC model probe
 * /apexbot list                 show runtime status and loaded model keys
 * /apexbot reload               re-scan plugins/ApexPvP/models without restarting
 *
 * <p>From the server console, {@code test} and {@code stop} take the target
 * player as their first argument:
 * {@code /apexbot test <player> <kit> [tier]} and
 * {@code /apexbot stop <player>}.</p>
 * </pre>
 */
public class ApexBotCommand implements CommandExecutor, TabCompleter {

    private static final String PERMISSION = "apexpvp.bot.admin";

    private final ApexPvPPlugin plugin;

    private boolean selfTestRunning;
    private BukkitTask selfTestTask;
    private NPC selfTestBotNpc;
    private NPC selfTestTargetNpc;
    private OnnxBotController selfTestController;
    private ArenaInstance selfTestArena;

    public ApexBotCommand(@NotNull ApexPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission to manage Behavior Cloning bots."));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendUsage(sender);
            return true;
        }

        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "test" -> handleTest(sender, args);
            case "stop" -> handleStop(sender, args);
            case "selftest" -> handleSelfTest(sender, args);
            case "list" -> handleList(sender);
            case "reload" -> handleReload(sender);
            case "selfplay" -> handleSelfPlay(sender, args);
            case "episodes" -> handleEpisodes(sender, args);
            default -> {
                sendUsage(sender);
                yield true;
            }
        };
    }

    private boolean handleTest(@NotNull CommandSender sender, @NotNull String[] args) {
        Player player;
        int kitArg;
        if (sender instanceof Player inGame) {
            player = inGame;
            kitArg = 1;
        } else {
            if (args.length < 3) {
                sender.sendMessage(TextUtil.parse("<red>Console usage: /apexbot test <player> <kit> [tier]"));
                return true;
            }
            player = Bukkit.getPlayerExact(args[1]);
            if (player == null || !player.isOnline()) {
                sender.sendMessage(TextUtil.parse("<red>Player '<white>" + args[1] + "</white>' is not online."));
                return true;
            }
            kitArg = 2;
        }
        if (args.length <= kitArg) {
            respond(sender, player, "<red>Usage: /apexbot test <kit> [tier]");
            return true;
        }
        if (!plugin.isCitizensAvailable()) {
            respond(sender, player, "<red>Practice Bot combat is unavailable (Citizens 2 API is required).");
            return true;
        }
        if (plugin.getMatchManager().isInMatch(player)) {
            respond(sender, player, "<red>You are already in a match!");
            return true;
        }
        if (plugin.getQueueManager().isInQueue(player.getUniqueId())) {
            respond(sender, player, "<red>You must leave the matchmaking queue before starting practice.");
            return true;
        }

        Kit kit = plugin.getKitManager().getKit(args[kitArg]);
        if (kit == null) {
            respond(sender, player, "<red>Unknown kit '<white>" + args[kitArg] + "</white>'. Use one of: <yellow>"
                    + kitIds());
            return true;
        }

        BotTierProfile tier = args.length >= kitArg + 2
                ? BotTierProfile.fromStringNullable(args[kitArg + 1])
                : BotTierProfile.HT1;
        if (tier == null) {
            respond(sender, player, "<red>Unknown tier '<white>" + args[kitArg + 1]
                    + "</white>'. Valid tiers: LT5, LT4, LT3, LT2, LT1, HT1, HT2, HT3, HT4, HT5.");
            return true;
        }

        ArenaInstance arena = plugin.getArenaManager().findAvailableInstanceForKit(kit.getId());
        if (arena == null) {
            respond(sender, player, "<yellow>No arenas are currently available for this kit. Try again in a moment.");
            return true;
        }

        OnnxBotModelManager manager = plugin.getBotModelManager();
        boolean modelReady = manager != null && manager.isRuntimeAvailable()
                && manager.hasModel(kit.getId());
        String modelKey = modelReady ? manager.resolveModelKey(kit.getId(), tier.id()) : null;

        BotMatch match = new BotMatch(plugin, arena, kit, player, tier);
        plugin.getMatchManager().registerMatch(match);
        match.start();

        if (modelReady) {
            respond(sender, player, "<green>Testing ONNX bot <gold>" + modelKey + "</gold> on kit <yellow>"
                    + kit.getId() + "</yellow> at tier <gold>" + tier.id() + "</gold>.");
        } else {
            respond(sender, player, "<yellow>No ONNX model is loaded for kit <gold>" + kit.getId()
                    + "</gold>; using the Java-only Kit-Aware Hybrid fallback at tier <gold>" + tier.id() + "</gold>.");
        }
        return true;
    }

    private boolean handleStop(@NotNull CommandSender sender, @NotNull String[] args) {
        Player player;
        if (sender instanceof Player inGame) {
            player = inGame;
        } else {
            if (args.length < 2) {
                sender.sendMessage(TextUtil.parse("<red>Console usage: /apexbot stop <player>"));
                return true;
            }
            player = Bukkit.getPlayerExact(args[1]);
            if (player == null || !player.isOnline()) {
                sender.sendMessage(TextUtil.parse("<red>Player '<white>" + args[1] + "</white>' is not online."));
                return true;
            }
        }
        Match match = plugin.getMatchManager().getMatch(player);
        if (!(match instanceof BotMatch)) {
            respond(sender, player, "<red>You are not in a practice bot match.");
            return true;
        }
        match.cleanup();
        respond(sender, player, "<green>Stopped the practice bot match.");
        return true;
    }

    private static void respond(@NotNull CommandSender sender,
                                @NotNull Player player,
                                @NotNull String miniMessage) {
        if (sender instanceof Player) {
            TextUtil.sendPrefixed(player, miniMessage);
        } else {
            sender.sendMessage(TextUtil.parse(miniMessage));
            TextUtil.sendPrefixed(player, miniMessage);
        }
    }

    private boolean handleSelfTest(@NotNull CommandSender sender, @NotNull String[] args) {
        if (selfTestRunning) {
            sender.sendMessage(TextUtil.parse("<red>A bot self-test is already running."));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(TextUtil.parse("<red>Usage: /apexbot selftest <kit> [tier] [ticks] [spawnDistance]"));
            return true;
        }
        if (!plugin.isCitizensAvailable()) {
            sender.sendMessage(TextUtil.parse("<red>Citizens 2 API is required for selftest."));
            return true;
        }
        Kit kit = plugin.getKitManager().getKit(args[1]);
        if (kit == null) {
            sender.sendMessage(TextUtil.parse("<red>Unknown kit '<white>" + args[1] + "</white>'. Use one of: <yellow>"
                    + kitIds()));
            return true;
        }
        BotTierProfile tier = args.length >= 3
                ? BotTierProfile.fromStringNullable(args[2])
                : BotTierProfile.HT1;
        if (tier == null) {
            sender.sendMessage(TextUtil.parse("<red>Unknown tier '<white>" + args[2]
                    + "</white>'. Valid tiers: LT5, LT4, LT3, LT2, LT1, HT1, HT2, HT3, HT4, HT5."));
            return true;
        }
        int ticks = 200;
        if (args.length >= 4) {
            try {
                ticks = Math.max(20, Math.min(1200, Integer.parseInt(args[3])));
            } catch (NumberFormatException e) {
                sender.sendMessage(TextUtil.parse("<red>ticks must be an integer (20-1200)."));
                return true;
            }
        }
        double spawnDistance = 0.0;
        if (args.length >= 5) {
            try {
                spawnDistance = Double.parseDouble(args[4]);
            } catch (NumberFormatException e) {
                sender.sendMessage(TextUtil.parse("<red>spawnDistance must be a number (0 = arena spawn, or e.g. 2.5)."));
                return true;
            }
        }
        ArenaInstance arena = plugin.getArenaManager().findAvailableInstanceForKit(kit.getId());
        if (arena == null || !arena.acquire(plugin)) {
            sender.sendMessage(TextUtil.parse("<yellow>No arena is currently available for selftest."));
            return true;
        }

        selfTestArena = arena;
        selfTestRunning = true;
        try {
            Location botSpawn = arena.getTeamSpawn(1);
            Location targetSpawn = arena.getTeamSpawn(0);
            if (spawnDistance > 0.0 && botSpawn.getWorld() != null
                    && botSpawn.getWorld() == targetSpawn.getWorld()) {
                Vector direction = botSpawn.toVector().subtract(targetSpawn.toVector());
                direction.setY(0.0);
                if (direction.lengthSquared() > 1e-6) {
                    direction.normalize().multiply(spawnDistance);
                    Location closeSpawn = targetSpawn.clone().add(direction);
                    double yawToTarget = Math.toDegrees(Math.atan2(
                            -(targetSpawn.getX() - closeSpawn.getX()),
                            targetSpawn.getZ() - closeSpawn.getZ()));
                    closeSpawn.setYaw((float) yawToTarget);
                    closeSpawn.setPitch(botSpawn.getPitch());
                    botSpawn = closeSpawn;
                }
            }

            selfTestTargetNpc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "SelfTest_Target");
            selfTestTargetNpc.setProtected(false);
            selfTestTargetNpc.spawn(targetSpawn);
            if (!(selfTestTargetNpc.getEntity() instanceof Player targetPlayer)) {
                throw new IllegalStateException("target NPC did not spawn as a Player");
            }
            targetPlayer.setGameMode(GameMode.SURVIVAL);
            targetPlayer.setInvulnerable(true);
            if (spawnDistance > 0.0) {
                double targetYawToBot = Math.toDegrees(Math.atan2(
                        -(botSpawn.getX() - targetSpawn.getX()),
                        botSpawn.getZ() - targetSpawn.getZ()));
                targetPlayer.setRotation((float) targetYawToBot, targetSpawn.getPitch());
            }
            kit.apply(targetPlayer, null);
            targetPlayer.setFoodLevel(20);
            targetPlayer.setVelocity(new Vector(0, 0, 0));

            selfTestBotNpc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "SelfTest_Bot");
            selfTestBotNpc.setProtected(false);
            selfTestBotNpc.spawn(botSpawn);
            if (!(selfTestBotNpc.getEntity() instanceof Player botPlayer)) {
                throw new IllegalStateException("bot NPC did not spawn as a Player");
            }
            botPlayer.setGameMode(GameMode.SURVIVAL);
            kit.apply(botPlayer, null);
            botPlayer.setFoodLevel(20);
            botPlayer.setVelocity(new Vector(0, 0, 0));

            // Lightweight active match context: no countdown, snapshots or arena lifecycle.
            Match probeMatch = new Match(plugin, arena, kit) {
                {
                    state.set(MatchState.ACTIVE);
                }

                @Override
                protected void processMatchResults(int winningTeamIndex) {
                }
            };

            selfTestController = new OnnxBotController(plugin, probeMatch, selfTestBotNpc, targetPlayer, tier);
            selfTestController.start();
            plugin.getLogger().info("SELFTEST start kit=" + kit.getId() + " tier=" + tier.id()
                    + " ticks=" + ticks + " spawnDistance=" + spawnDistance
                    + " botSpawn=" + botSpawn + " targetSpawn=" + targetSpawn);
            sender.sendMessage(TextUtil.parse("<green>Self-test started: <yellow>" + kit.getId()
                    + "</yellow> tier <gold>" + tier.id() + "</gold> for <yellow>" + ticks + "</yellow> ticks."));

            final int totalTicks = ticks;
            selfTestTask = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
                private int elapsed;

                @Override
                public void run() {
                    elapsed++;
                    if (elapsed >= totalTicks) {
                        finishSelfTest("completed");
                    }
                }
            }, 1L, 1L);
        } catch (Throwable t) {
            plugin.getLogger().warning("SELFTEST failed to start: " + t);
            finishSelfTest("start failed: " + t);
            sender.sendMessage(TextUtil.parse("<red>Self-test failed to start: " + t.getMessage()));
        }
        return true;
    }

    private void finishSelfTest(@NotNull String reason) {
        if (selfTestTask != null) {
            selfTestTask.cancel();
            selfTestTask = null;
        }
        if (selfTestController != null) {
            try {
                selfTestController.stop();
            } catch (Throwable ignored) {
            }
            selfTestController = null;
        }
        if (selfTestBotNpc != null) {
            try {
                selfTestBotNpc.destroy();
            } catch (Throwable ignored) {
            }
            selfTestBotNpc = null;
        }
        if (selfTestTargetNpc != null) {
            try {
                selfTestTargetNpc.destroy();
            } catch (Throwable ignored) {
            }
            selfTestTargetNpc = null;
        }
        if (selfTestArena != null) {
            ArenaInstance arena = selfTestArena;
            selfTestArena = null;
            try {
                arena.finishWithoutRollback(plugin, () -> {
                });
            } catch (Throwable ignored) {
            }
        }
        selfTestRunning = false;
        plugin.getLogger().info("SELFTEST finished: " + reason);
    }

    private boolean handleSelfPlay(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            sender.sendMessage(TextUtil.parse("<red>Usage: /apexbot selfplay <start <kits> [matchesPerKit] [tierPair] [maxTicks]|stop|status>"));
            return true;
        }
        SelfPlayManager manager = plugin.getSelfPlayManager();
        if (manager == null) {
            sender.sendMessage(TextUtil.parse("<red>Self-play manager is not initialized."));
            return true;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "start" -> {
                if (!plugin.isCitizensAvailable()) {
                    sender.sendMessage(TextUtil.parse("<red>Citizens 2 API is required for self-play."));
                    return true;
                }
                if (manager.isRunning()) {
                    sender.sendMessage(TextUtil.parse("<red>A self-play session is already running. Use /apexbot selfplay stop first."));
                    return true;
                }
                List<String> knownKits = new ArrayList<>();
                for (Kit kit : plugin.getKitManager().getAllKits()) {
                    knownKits.add(kit.getId());
                }
                String[] startArgs = java.util.Arrays.copyOfRange(args, 2, args.length);
                SelfPlayConfig config;
                try {
                    config = SelfPlayConfig.parseStartArgs(startArgs, knownKits);
                } catch (IllegalArgumentException e) {
                    sender.sendMessage(TextUtil.parse("<red>" + e.getMessage()));
                    return true;
                }
                try {
                    manager.start(config);
                } catch (IllegalStateException e) {
                    sender.sendMessage(TextUtil.parse("<red>" + e.getMessage()));
                    return true;
                }
                sender.sendMessage(TextUtil.parse("<green>Self-play started: <yellow>"
                        + String.join(",", config.kits()) + "</yellow> | matches/kit <yellow>"
                        + config.matchesPerKit() + "</yellow> | total <yellow>" + config.totalMatches()
                        + "</yellow> | tiers <gold>" + config.tierPair().label()
                        + "</gold> | maxTicks <yellow>" + config.maxTicks() + "</yellow>."));
            }
            case "stop" -> {
                String summary = manager.stop();
                for (String line : summary.split("\\R")) {
                    sender.sendMessage(TextUtil.parse("<yellow>" + line));
                }
            }
            case "status" -> {
                for (String line : manager.statusLines()) {
                    sender.sendMessage(TextUtil.parse("<gray>" + line));
                }
            }
            default -> sender.sendMessage(TextUtil.parse(
                    "<red>Usage: /apexbot selfplay <start <kits> [matchesPerKit] [tierPair] [maxTicks]|stop|status>"));
        }
        return true;
    }

    private boolean handleEpisodes(@NotNull CommandSender sender, @NotNull String[] args) {
        String kitFilter = null;
        int topN = 27;
        if (args.length >= 2 && !args[1].isBlank()) {
            String candidate = args[1].trim();
            try {
                int maybeTopN = Integer.parseInt(candidate);
                topN = Math.max(1, Math.min(200, maybeTopN));
            } catch (NumberFormatException e) {
                kitFilter = candidate;
            }
        }
        if (args.length >= 3 && args[2] != null && !args[2].isBlank()) {
            try {
                topN = Math.max(1, Math.min(200, Integer.parseInt(args[2].trim())));
            } catch (NumberFormatException e) {
                sender.sendMessage(TextUtil.parse("<red>topN must be a positive integer."));
                return true;
            }
        }
        if (args.length > 3) {
            sender.sendMessage(TextUtil.parse("<red>Usage: /apexbot episodes [kit] [topN]"));
            return true;
        }
        final String filter = kitFilter;
        final int limit = topN;
        final Path csv = plugin.getDataFolder().toPath()
                .resolve("training_data").resolve("skill_episodes.csv");
        sender.sendMessage(TextUtil.parse("<gray>Reading <yellow>" + csv.getFileName()
                + "</yellow> asynchronously..."));
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            SkillEpisodeStats.Result result = SkillEpisodeStats.read(csv, filter);
            plugin.getServer().getScheduler().runTask(plugin, () -> sendEpisodeReport(sender, result, limit));
        });
        return true;
    }

    private void sendEpisodeReport(@NotNull CommandSender sender,
                                   @NotNull SkillEpisodeStats.Result result,
                                   int topN) {
        sender.sendMessage(TextUtil.parse("<gold><bold>Skill Episodes</bold></gold> <gray>- "
                + result.path() + "</gray>"));
        if (!result.filePresent()) {
            for (String warning : result.warnings()) {
                sender.sendMessage(TextUtil.parse("<red>" + warning));
            }
            return;
        }
        sender.sendMessage(TextUtil.parse(String.format(Locale.ROOT,
                "<gray>Rows: <yellow>%d</yellow> | File: <yellow>%.1f KB</yellow> (%d bytes)"
                        + " | Filter: <yellow>%s</yellow>",
                result.totalRows(), result.fileSizeBytes() / 1024.0, result.fileSizeBytes(),
                result.kitFilter() == null ? "all" : result.kitFilter())));
        sender.sendMessage(TextUtil.parse(String.format(Locale.ROOT,
                "<gray>Malformed: <yellow>%d</yellow> | Non-finite: <yellow>%d</yellow>"
                        + " | Avg reward: <yellow>%.3f</yellow>"
                        + " | Positive/Negative/Zero: <green>%d</green>/<red>%d</red>/<gray>%d</gray>",
                result.malformedRows(), result.nonFiniteRows(), result.avgReward(),
                result.positiveRows(), result.negativeRows(), result.zeroRows())));

        if (result.kitCounts().size() > 1 || result.kitFilter() == null) {
            StringBuilder kits = new StringBuilder();
            result.kitCounts().entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                            .thenComparing(Map.Entry.comparingByKey()))
                    .forEach(e -> {
                        if (kits.length() > 0) {
                            kits.append("<gray>, </gray>");
                        }
                        kits.append("<yellow>").append(e.getKey()).append("</yellow><gray>=</gray>")
                                .append(e.getValue());
                    });
            sender.sendMessage(TextUtil.parse("<gray>Kits: "
                    + (kits.length() == 0 ? "<red>none</red>" : kits.toString()) + "</gray>"));
        }
        if (result.skills().isEmpty()) {
            sender.sendMessage(TextUtil.parse("<red>No valid episode rows to summarize."));
        } else {
            sender.sendMessage(TextUtil.parse(String.format(Locale.ROOT,
                    "<gray>%-26s %6s %6s %9s %9s %9s %7s</gray>",
                    "skill", "count", "share", "avgReward", "min", "max", "+%")));
            for (SkillEpisodeStats.SkillSummary s : result.topSkills(topN)) {
                String color = s.isDominant() ? "<red>" : (s.isLowSample() ? "<yellow>" : "<white>");
                sender.sendMessage(TextUtil.parse(String.format(Locale.ROOT,
                        "%s%-26s</> <gray>%6d %5.1f%% %9.3f %9.3f %9.3f %6.1f%%</gray>",
                        color, s.skill(), s.count(), s.sharePercent(),
                        s.avgReward(), s.minReward(), s.maxReward(), s.positivePercent())));
            }
            if (result.skills().size() > topN) {
                sender.sendMessage(TextUtil.parse("<gray>... and " + (result.skills().size() - topN)
                        + " more skills (use topN to show more).</gray>"));
            }
        }
        for (String warning : result.warnings()) {
            sender.sendMessage(TextUtil.parse("<yellow>Warning: " + warning));
        }
    }

    private boolean handleList(@NotNull CommandSender sender) {
        OnnxBotModelManager manager = plugin.getBotModelManager();
        if (manager == null) {
            sender.sendMessage(TextUtil.parse("<red>Behavior Cloning model manager is not initialized."));
            return true;
        }
        List<String> models = manager.getLoadedModels();
        sender.sendMessage(TextUtil.parse("<gold><bold>Behavior Cloning ONNX Bots</bold></gold>"));
        sender.sendMessage(TextUtil.parse("<gray>Runtime: " + (manager.isRuntimeAvailable()
                ? "<green>available" : "<red>unavailable") + "</gray>"));
        if (models.isEmpty()) {
            sender.sendMessage(TextUtil.parse("<gray>Models: <red>none loaded</red> (place &lt;kit&gt;_base.onnx + "
                    + ".meta.json in plugins/ApexPvP/models)</gray>"));
        } else {
            sender.sendMessage(TextUtil.parse("<gray>Models (" + models.size() + "): <yellow>"
                    + String.join(", ", models) + "</yellow>"));
        }
        return true;
    }

    private boolean handleReload(@NotNull CommandSender sender) {
        OnnxBotModelManager manager = plugin.getBotModelManager();
        if (manager == null) {
            sender.sendMessage(TextUtil.parse("<red>Behavior Cloning model manager is not initialized."));
            return true;
        }
        manager.reload();
        List<String> models = manager.getLoadedModels();
        sender.sendMessage(TextUtil.parse("<green>Reloaded ONNX bot models: <yellow>"
                + (models.isEmpty() ? "none loaded" : String.join(", ", models)) + "</yellow>"));
        return true;
    }

    private void sendUsage(@NotNull CommandSender sender) {
        sender.sendMessage(TextUtil.parse("<gold><bold>ApexBot</bold></gold> <gray>- Behavior Cloning ONNX practice bots</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/apexbot test <kit> [tier]</yellow> <gray>- start a test match</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/apexbot list</yellow> <gray>- show runtime status and loaded models</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/apexbot reload</yellow> <gray>- re-scan plugins/ApexPvP/models</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/apexbot stop</yellow> <gray>- end your practice match</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/apexbot selfplay <start <kits> [matchesPerKit] [tierPair] [maxTicks]|stop|status></yellow> <gray>- bot-vs-bot episode collector</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/apexbot episodes [kit] [topN]</yellow> <gray>- inspect skill_episodes.csv</gray>"));
        sender.sendMessage(TextUtil.parse("<gray>Tiers: LT5, LT4, LT3, LT2, LT1, HT1, HT2, HT3, HT4, HT5</gray>"));
        sender.sendMessage(TextUtil.parse("<gray>Console: /apexbot test <player> <kit> [tier] | /apexbot stop <player></gray>"));
        sender.sendMessage(TextUtil.parse("<gray>Console probe: /apexbot selftest <kit> [tier] [ticks]</gray>"));
    }

    private String kitIds() {
        List<String> ids = new ArrayList<>();
        for (Kit kit : plugin.getKitManager().getAllKits()) {
            ids.add(kit.getId());
        }
        return ids.isEmpty() ? "(no kits configured)" : String.join(", ", ids);
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return matching(List.of("test", "stop", "selftest", "list", "reload", "selfplay", "episodes"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("selfplay")) {
            return matching(List.of("start", "stop", "status"), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("selfplay") && args[1].equalsIgnoreCase("start")) {
            List<String> kits = new ArrayList<>();
            kits.add("all");
            for (Kit kit : plugin.getKitManager().getAllKits()) {
                kits.add(kit.getId());
            }
            return matching(kits, args[2]);
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("selfplay") && args[1].equalsIgnoreCase("start")) {
            return matching(List.of("20", "100", "HT1:HT1", "HT1:HT3", "mixed"), args[3]);
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("selfplay") && args[1].equalsIgnoreCase("start")) {
            return matching(List.of("HT1:HT1", "HT1:HT3", "mixed"), args[4]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("episodes")) {
            List<String> kits = new ArrayList<>();
            for (Kit kit : plugin.getKitManager().getAllKits()) {
                kits.add(kit.getId());
            }
            return matching(kits, args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("test")) {
            List<String> kits = new ArrayList<>();
            for (Kit kit : plugin.getKitManager().getAllKits()) {
                kits.add(kit.getId());
            }
            return matching(kits, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("test")) {
            List<String> tiers = new ArrayList<>();
            for (BotTierProfile tier : BotTierProfile.values()) {
                tiers.add(tier.id());
            }
            return matching(tiers, args[2]);
        }
        return Collections.emptyList();
    }

    private static List<String> matching(@NotNull List<String> options, @NotNull String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(option);
            }
        }
        return result;
    }
}
