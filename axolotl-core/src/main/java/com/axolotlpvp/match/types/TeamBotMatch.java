package com.axolotlpvp.match.types;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.integration.vexbot.VexBotBridge;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.practice.BotFightMode;
import com.axolotlpvp.training.bot.BotTierProfile;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Solo-player-with-optional-ally-bots versus enemy-bot practice match backed
 * by real VexBot fake players.
 *
 * <p>Bots are spawned in VexBot manual mode so they stay frozen during the
 * countdown, then released to VexBot's SwordPvP AI when the match goes active.
 * Axolotl creates two private VexBot teams: the ally team (player + ally bots)
 * targets only enemy bots, and the enemy team targets only the player and
 * ally bots, so a bot can never select a teammate as a target.</p>
 */
public class TeamBotMatch extends Match {

    private static final long SPAWN_TIMEOUT_MS = 15_000L;

    private final BotFightMode mode;
    private final BotTierProfile tierProfile;
    private final String playerName;

    private final List<BotEntry> bots = new ArrayList<>();
    private final Map<UUID, String> botNamesByUuid = new ConcurrentHashMap<>();

    @Nullable private String allyTeamName;
    @Nullable private String enemyTeamName;
    private long spawnRequestedAt;
    @Nullable private BukkitTask spawnWaitTask;

    private static final class BotEntry {
        final String name;
        final int teamIndex;
        final Location spawn;
        @Nullable UUID uuid;

        BotEntry(String name, int teamIndex, Location spawn) {
            this.name = name;
            this.teamIndex = teamIndex;
            this.spawn = spawn;
        }
    }

    public TeamBotMatch(@NotNull AxolotlPvPPlugin plugin,
                        @NotNull ArenaInstance arena,
                        @NotNull Kit kit,
                        @NotNull Player player,
                        @NotNull BotFightMode mode,
                        @NotNull BotTierProfile tierProfile) {
        super(plugin, arena, kit);
        this.mode = mode;
        this.tierProfile = tierProfile;
        this.playerName = player.getName();
        addParticipant(player, 0);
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

        Location allyBase = arena.getTeamSpawn(0);
        Location enemyBase = arena.getTeamSpawn(1);
        if (enemyBase == null || enemyBase.getWorld() == null
                || (mode.allyBots() > 0 && (allyBase == null || allyBase.getWorld() == null))) {
            broadcast("<red>Practice bots are unavailable because the arena has no bot spawns.");
            cleanup();
            return;
        }

        spawnRequestedAt = System.currentTimeMillis();
        List<String> allyNames = spawnTeam(bridge, 0, mode.allyBots(), "AxolotlAlly", allyBase);
        List<String> enemyNames = spawnTeam(bridge, 1, mode.enemyBots(), "AxolotlEnemy", enemyBase);
        if (allyNames == null || enemyNames == null) {
            broadcast("<red>The practice bots could not be spawned. Please try again.");
            cleanup();
            return;
        }

        allyTeamName = VexBotBridge.nextTeamName("A");
        enemyTeamName = VexBotBridge.nextTeamName("E");

        List<String> enemyTargets = new ArrayList<>();
        enemyTargets.add(playerName);
        enemyTargets.addAll(allyNames);

        boolean teamsReady = bridge.createFightTeam(allyTeamName, allyNames, List.of(playerName), enemyNames)
                && bridge.createFightTeam(enemyTeamName, enemyNames, List.of(), enemyTargets);
        if (!teamsReady) {
            broadcast("<red>Practice bots could not be assigned to fight teams. Please try again.");
            cleanup();
            return;
        }

        pollBotSpawn();
        if (!allAttached() && getState() == MatchState.COUNTDOWN) {
            spawnWaitTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollBotSpawn, 2L, 2L);
        }
    }

    @Nullable
    private List<String> spawnTeam(@NotNull VexBotBridge bridge,
                                   int teamIndex,
                                   int count,
                                   @NotNull String prefix,
                                   @Nullable Location base) {
        List<String> names = new ArrayList<>();
        if (count <= 0) {
            return names;
        }
        for (int i = 0; i < count; i++) {
            Location spawn = offsetSpawn(base, i, count);
            String name = bridge.spawnBot(spawn, prefix, tierProfile, kit.getId(), false);
            if (name == null) {
                return null;
            }
            // Freeze during the countdown; released to VexBot AI in enterActive().
            bridge.setManualControl(name, true);
            bots.add(new BotEntry(name, teamIndex, spawn));
            names.add(name);
        }
        return names;
    }

    private static Location offsetSpawn(Location base, int index, int count) {
        Location loc = base.clone();
        if (count <= 1) {
            return loc;
        }
        // Spread teammates along a line perpendicular to the spawn yaw.
        double offset = (index - (count - 1) / 2.0) * 1.8;
        double yawRad = Math.toRadians(loc.getYaw() + 90.0);
        loc.add(offset * Math.cos(yawRad), 0.0, offset * Math.sin(yawRad));
        return loc;
    }

    private boolean allAttached() {
        for (BotEntry bot : bots) {
            if (bot.uuid == null) {
                return false;
            }
        }
        return true;
    }

    private void pollBotSpawn() {
        if (getState() == MatchState.CLEANUP || getState() == MatchState.ENDING) {
            cancelSpawnWaitTask();
            return;
        }
        tryAttachPendingBots();
        if (allAttached()) {
            cancelSpawnWaitTask();
            return;
        }
        if (System.currentTimeMillis() - spawnRequestedAt > SPAWN_TIMEOUT_MS) {
            cancelSpawnWaitTask();
            broadcast("<red>The practice bots failed to join the arena in time.");
            cleanup();
        }
    }

    private void tryAttachPendingBots() {
        if (getState() == MatchState.CLEANUP) {
            return;
        }
        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge == null || !bridge.isAvailable()) {
            return;
        }
        for (BotEntry entry : bots) {
            if (entry.uuid != null) {
                continue;
            }
            Player botPlayer = bridge.getBotPlayer(entry.name);
            if (botPlayer == null || !botPlayer.isOnline()) {
                continue;
            }
            botPlayer.setGameMode(GameMode.SURVIVAL);
            botPlayer.teleport(entry.spawn);
            kit.apply(botPlayer, null);
            entry.uuid = botPlayer.getUniqueId();
            botNamesByUuid.put(entry.uuid, entry.name);
            addParticipant(botPlayer, entry.teamIndex);
            if (plugin.getMatchManager() != null) {
                plugin.getMatchManager().registerParticipant(entry.uuid, this);
            }
        }
    }

    @Override
    protected void enterActive() {
        if (getState() != MatchState.COUNTDOWN) {
            return;
        }
        if (!allAttached()) {
            tryAttachPendingBots();
        }
        if (!allAttached()) {
            if (System.currentTimeMillis() - spawnRequestedAt > SPAWN_TIMEOUT_MS) {
                broadcast("<red>The practice bots failed to join the arena in time.");
                cleanup();
                return;
            }
            // Wait for the asynchronous VexBot joins before starting the fight.
            Bukkit.getScheduler().runTaskLater(plugin, this::enterActive, 2L);
            return;
        }

        super.enterActive();

        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge != null) {
            for (BotEntry entry : bots) {
                bridge.setManualControl(entry.name, false);
            }
        }
    }

    @Override
    public synchronized void onPlayerDeath(@NotNull Player victim, @Nullable Player killer) {
        String botName = botNamesByUuid.get(victim.getUniqueId());
        boolean wasAliveBot = botName != null
                && getParticipant(victim.getUniqueId()) != null
                && getParticipant(victim.getUniqueId()).isAlive();
        super.onPlayerDeath(victim, killer);
        if (wasAliveBot) {
            // Defeated bots are moved to spectator mode by Match.onPlayerDeath;
            // take them off VexBot AI so they cannot keep fighting.
            VexBotBridge bridge = plugin.getVexBotBridge();
            if (bridge != null) {
                bridge.clearAttackTarget(botName);
                bridge.setManualControl(botName, true);
            }
        }
    }

    /**
     * Pure target filter helper: only participants on a different team are
     * ever eligible targets.
     */
    @NotNull
    public static List<UUID> resolveTargetUuids(@NotNull Collection<MatchParticipant> participants, int ownTeam) {
        List<UUID> targets = new ArrayList<>();
        for (MatchParticipant participant : participants) {
            if (participant == null || participant.getUuid() == null) {
                continue;
            }
            if (participant.getTeamIndex() != ownTeam) {
                targets.add(participant.getUuid());
            }
        }
        return targets;
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        if (winningTeamIndex == 0) {
            broadcast("<gradient:#FFAA00:#FFFF55><bold>PRACTICE WON!</bold></gradient> Your team defeated "
                    + mode.enemyBots() + " " + tierProfile.id() + " practice bots!");
        } else if (winningTeamIndex == 1) {
            broadcast("<gradient:#FF5555:#AA0000><bold>PRACTICE LOST!</bold></gradient> Your team was defeated by "
                    + mode.enemyBots() + " " + tierProfile.id() + " practice bots.");
        } else {
            broadcast("<gray>Team practice ended in a draw.");
        }
    }

    @Override
    public void cleanup() {
        cancelSpawnWaitTask();

        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge != null) {
            for (BotEntry entry : bots) {
                bridge.clearAttackTarget(entry.name);
                bridge.setManualControl(entry.name, true);
            }
            if (allyTeamName != null) {
                bridge.removePlayerFromTeam(allyTeamName, playerName);
                bridge.deleteTeam(allyTeamName);
            }
            if (enemyTeamName != null) {
                bridge.removePlayerFromTeam(enemyTeamName, playerName);
                bridge.deleteTeam(enemyTeamName);
            }
        }

        for (BotEntry entry : bots) {
            if (entry.uuid != null && plugin.getMatchManager() != null) {
                plugin.getMatchManager().unregisterParticipant(entry.uuid);
            }
            if (bridge != null) {
                bridge.despawnBot(entry.name);
            }
        }
        bots.clear();
        botNamesByUuid.clear();
        allyTeamName = null;
        enemyTeamName = null;

        super.cleanup();
    }

    private void cancelSpawnWaitTask() {
        if (spawnWaitTask != null) {
            spawnWaitTask.cancel();
            spawnWaitTask = null;
        }
    }

    @NotNull public BotFightMode getMode() { return mode; }
    @NotNull public BotTierProfile getTierProfile() { return tierProfile; }
    public int getEnemyBotCount() { return mode.enemyBots(); }
    public int getAllyBotCount() { return mode.allyBots(); }
}
