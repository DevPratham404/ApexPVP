package com.axolotlpvp.match.types;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.bot.BotDifficulty;
import com.axolotlpvp.integration.vexbot.VexBotBridge;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.training.bot.BotTierProfile;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Single-player PvE practice match fighting a real VexBot fake player.
 *
 * <p>The bot is spawned in VexBot's manual-control mode so it stays frozen
 * during the countdown. Once the match goes active it is released to
 * VexBot's SwordPvP AI with the chosen tier's difficulty preset and a forced
 * attack target on the human player.</p>
 */
public class BotMatch extends Match {

    private static final long SPAWN_TIMEOUT_MS = 15_000L;

    private final UUID playerUuid;
    private final String playerName;
    private final String difficulty;
    private final BotTierProfile tierProfile;

    @Nullable private String botName;
    @Nullable private UUID botUuid;
    private long spawnRequestedAt;
    @Nullable private BukkitTask spawnWaitTask;

    public BotMatch(@NotNull AxolotlPvPPlugin plugin,
                    @NotNull ArenaInstance arena,
                    @NotNull Kit kit,
                    @NotNull Player player,
                    @NotNull String difficulty) {
        this(plugin, arena, kit, player, resolveTier(difficulty), difficulty);
    }

    public BotMatch(@NotNull AxolotlPvPPlugin plugin,
                    @NotNull ArenaInstance arena,
                    @NotNull Kit kit,
                    @NotNull Player player,
                    @NotNull BotTierProfile tierProfile) {
        this(plugin, arena, kit, player, tierProfile, tierProfile.id());
    }

    private BotMatch(@NotNull AxolotlPvPPlugin plugin,
                     @NotNull ArenaInstance arena,
                     @NotNull Kit kit,
                     @NotNull Player player,
                     @NotNull BotTierProfile tierProfile,
                     @NotNull String difficulty) {
        super(plugin, arena, kit);
        this.playerUuid = player.getUniqueId();
        this.playerName = player.getName();
        this.tierProfile = tierProfile;
        this.difficulty = difficulty.toUpperCase();

        addParticipant(player, 0); // Player on Team 0
    }

    private static BotTierProfile resolveTier(@NotNull String raw) {
        BotTierProfile tier = BotTierProfile.fromStringNullable(raw);
        if (tier != null) {
            return tier;
        }
        return BotTierProfile.fromDifficulty(BotDifficulty.fromString(raw));
    }

    @Override
    public void start() {
        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge == null || !bridge.isAvailable()) {
            broadcast("<red>Practice bots are unavailable because VexBot is not installed.");
            if (plugin.getMatchManager() != null) {
                plugin.getMatchManager().unregisterMatch(getMatchId());
            }
            return;
        }

        super.start();
        if (getState() != MatchState.COUNTDOWN) {
            return; // Arena acquisition failed; Match.start() already aborted.
        }

        Location spawn = arena.getSpawnB();
        if (spawn == null || spawn.getWorld() == null) {
            broadcast("<red>Practice bots are unavailable because the arena has no enemy spawn.");
            cleanup();
            return;
        }

        spawnRequestedAt = System.currentTimeMillis();
        botName = bridge.spawnBot(spawn, "AxolotlBot", tierProfile, kit.getId(), false);
        if (botName == null) {
            broadcast("<red>The practice bot could not be spawned. Please try again.");
            cleanup();
            return;
        }
        // Hold the bot still during the countdown; released in enterActive().
        bridge.setManualControl(botName, true);

        pollBotSpawn();
        if (botUuid == null && getState() == MatchState.COUNTDOWN) {
            spawnWaitTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollBotSpawn, 2L, 2L);
        }
    }

    private void pollBotSpawn() {
        if (getState() == MatchState.CLEANUP || getState() == MatchState.ENDING) {
            cancelSpawnWaitTask();
            return;
        }
        if (botUuid != null) {
            cancelSpawnWaitTask();
            return;
        }
        tryAttachPendingBot();
        if (botUuid != null) {
            cancelSpawnWaitTask();
            return;
        }
        if (System.currentTimeMillis() - spawnRequestedAt > SPAWN_TIMEOUT_MS) {
            cancelSpawnWaitTask();
            broadcast("<red>The practice bot failed to join the arena in time.");
            cleanup();
        }
    }

    private void tryAttachPendingBot() {
        if (botUuid != null || botName == null || getState() == MatchState.CLEANUP) {
            return;
        }
        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge == null || !bridge.isAvailable()) {
            return;
        }
        Player botPlayer = bridge.getBotPlayer(botName);
        if (botPlayer == null || !botPlayer.isOnline()) {
            return;
        }
        botPlayer.setGameMode(GameMode.SURVIVAL);
        Location spawn = arena.getSpawnB();
        if (spawn != null) {
            botPlayer.teleport(spawn);
        }
        kit.apply(botPlayer, null);
        botUuid = botPlayer.getUniqueId();
        addParticipant(botPlayer, 1);
        if (plugin.getMatchManager() != null) {
            plugin.getMatchManager().registerParticipant(botUuid, this);
        }
    }

    @Override
    protected void enterActive() {
        if (getState() != MatchState.COUNTDOWN) {
            return;
        }
        if (botUuid == null) {
            tryAttachPendingBot();
        }
        if (botUuid == null) {
            if (System.currentTimeMillis() - spawnRequestedAt > SPAWN_TIMEOUT_MS) {
                broadcast("<red>The practice bot failed to join the arena in time.");
                cleanup();
                return;
            }
            // Wait for the asynchronous VexBot join before starting the fight.
            Bukkit.getScheduler().runTaskLater(plugin, this::enterActive, 2L);
            return;
        }

        super.enterActive();

        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge != null && botName != null) {
            bridge.setManualControl(botName, false);
            Player player = Bukkit.getPlayer(playerUuid);
            if (player != null && player.isOnline()) {
                bridge.setAttackTarget(botName, player.getName());
            }
        }
    }

    @Override
    public synchronized void onPlayerDeath(@NotNull Player victim, @Nullable Player killer) {
        boolean wasBot = botUuid != null && botUuid.equals(victim.getUniqueId())
                && getParticipant(victim.getUniqueId()) != null
                && getParticipant(victim.getUniqueId()).isAlive();
        super.onPlayerDeath(victim, killer);
        if (wasBot) {
            // The match listener puts defeated participants into spectator mode
            // rather than killing them; hand the bot back to manual control so
            // its VexBot AI stops fighting for the remainder of the match.
            VexBotBridge bridge = plugin.getVexBotBridge();
            if (bridge != null && botName != null) {
                bridge.clearAttackTarget(botName);
                bridge.setManualControl(botName, true);
            }
        }
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        if (winningTeamIndex == 0) {
            broadcast("<gradient:#FFAA00:#FFFF55><bold>PRACTICE WON!</bold></gradient> You defeated the <gold>" + difficulty + "</gold> practice bot!");
        } else {
            broadcast("<gradient:#FF5555:#AA0000><bold>PRACTICE LOST!</bold></gradient> You were defeated by the <gold>" + difficulty + "</gold> practice bot.");
        }
    }

    @Override
    public void cleanup() {
        cancelSpawnWaitTask();

        VexBotBridge bridge = plugin.getVexBotBridge();
        if (botUuid != null && plugin.getMatchManager() != null) {
            plugin.getMatchManager().unregisterParticipant(botUuid);
        }
        if (bridge != null && botName != null) {
            bridge.clearAttackTarget(botName);
            bridge.setManualControl(botName, true);
            bridge.despawnBot(botName);
        }
        botName = null;
        botUuid = null;

        super.cleanup();
    }

    private void cancelSpawnWaitTask() {
        if (spawnWaitTask != null) {
            spawnWaitTask.cancel();
            spawnWaitTask = null;
        }
    }

    @NotNull
    public String getDifficulty() {
        return difficulty;
    }

    @Nullable
    public String getBotName() {
        return botName;
    }

    @Nullable
    public UUID getBotUuid() {
        return botUuid;
    }

    @NotNull
    public BotTierProfile getTierProfile() {
        return tierProfile;
    }
}
