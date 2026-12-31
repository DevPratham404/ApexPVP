package com.axolotlpvp.match;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks players who are watching an active match and restores them cleanly when the
 * match ends, they leave, or the server shuts down.
 *
 * <p>Spectators are never registered as match participants. They are teleported to the
 * arena's spectator spawn in {@link GameMode#SPECTATOR}, and their previous location and
 * game mode are restored afterwards.</p>
 */
public class SpectatorManager implements Listener {

    private static final class SpectatorSession {
        private final UUID matchId;
        private final Location returnLocation;
        private final GameMode previousMode;
        private final boolean allowFlight;
        private final boolean flying;

        private SpectatorSession(@NotNull UUID matchId,
                                 @NotNull Location returnLocation,
                                 @NotNull GameMode previousMode,
                                 boolean allowFlight,
                                 boolean flying) {
            this.matchId = matchId;
            this.returnLocation = returnLocation;
            this.previousMode = previousMode;
            this.allowFlight = allowFlight;
            this.flying = flying;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final Map<UUID, SpectatorSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> spectatorsByMatch = new ConcurrentHashMap<>();
    private final Map<UUID, SpectatorSession> pendingJoinRestores = new ConcurrentHashMap<>();

    public SpectatorManager(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    public boolean isSpectating(@NotNull Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    @Nullable
    public UUID getSpectatedMatchId(@NotNull Player player) {
        SpectatorSession session = sessions.get(player.getUniqueId());
        return session == null ? null : session.matchId;
    }

    public int getSpectatorCount(@NotNull UUID matchId) {
        Set<UUID> uuids = spectatorsByMatch.get(matchId);
        return uuids == null ? 0 : uuids.size();
    }

    @NotNull
    public List<UUID> getSpectators(@NotNull UUID matchId) {
        Set<UUID> uuids = spectatorsByMatch.get(matchId);
        return uuids == null ? Collections.emptyList() : new ArrayList<>(uuids);
    }

    /**
     * Teleports a player to the match's spectator spawn and switches them to spectator mode.
     *
     * @return true when the player is now watching the match.
     */
    public boolean spectate(@NotNull Player player, @NotNull Match match) {
        if (match.isParticipant(player.getUniqueId())) {
            TextUtil.sendPrefixed(player, "<red>You cannot spectate a match you are playing in.");
            return false;
        }
        if (plugin.getMatchManager().isInMatch(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a match. Finish it before spectating.");
            return false;
        }
        if (match.getState() == MatchState.CLEANUP) {
            TextUtil.sendPrefixed(player, "<red>That match has already finished.");
            return false;
        }

        UUID uuid = player.getUniqueId();
        SpectatorSession existing = sessions.get(uuid);
        if (existing != null) {
            if (existing.matchId.equals(match.getMatchId())) {
                return true;
            }
            leave(player);
        }

        Location spawn = match.getArena().getSpectatorSpawn().clone();
        if (spawn.getWorld() != null) {
            spawn.getWorld().getChunkAt(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4);
        }

        SpectatorSession session = new SpectatorSession(
                match.getMatchId(),
                player.getLocation().clone(),
                player.getGameMode(),
                player.getAllowFlight(),
                player.isFlying()
        );
        sessions.put(uuid, session);
        spectatorsByMatch.computeIfAbsent(match.getMatchId(), k -> ConcurrentHashMap.newKeySet()).add(uuid);

        player.setGameMode(GameMode.SPECTATOR);
        player.setAllowFlight(true);
        player.teleport(spawn);
        player.setFallDistance(0.0f);

        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>NOW SPECTATING</bold></gradient> "
                + match.getKit().getDisplayName() + " on <gold>"
                + match.getArena().getTemplate().getDisplayName() + "</gold>. Use <yellow>/spec leave</yellow> to return.");
        match.broadcast("<gray>[Spectate] <aqua>" + player.getName() + "</aqua> is now watching.");
        return true;
    }

    /**
     * Restores the player to their pre-spectate location and game mode.
     */
    public void leave(@NotNull Player player) {
        SpectatorSession session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        removeFromMatchIndex(session.matchId, player.getUniqueId());
        restoreOnline(player, session);
        TextUtil.sendPrefixed(player, "<yellow>You have left spectator mode.");
    }

    /**
     * Removes every spectator watching a match. Called before the arena begins rollback.
     */
    public void leaveAll(@NotNull UUID matchId) {
        Set<UUID> uuids = spectatorsByMatch.remove(matchId);
        if (uuids == null) {
            return;
        }
        for (UUID uuid : new ArrayList<>(uuids)) {
            SpectatorSession session = sessions.remove(uuid);
            if (session == null) {
                continue;
            }
            Player player = onlinePlayer(uuid);
            if (player != null && player.isOnline()) {
                restoreOnline(player, session);
                TextUtil.sendPrefixed(player, "<yellow>The match ended, so you have been returned from spectator mode.");
            }
        }
    }

    /**
     * Restores all online spectators. Used during plugin shutdown.
     */
    public void leaveAllSessions() {
        for (UUID uuid : new ArrayList<>(sessions.keySet())) {
            Player player = onlinePlayer(uuid);
            if (player != null && player.isOnline()) {
                leave(player);
            } else {
                sessions.remove(uuid);
            }
        }
        spectatorsByMatch.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        SpectatorSession session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        removeFromMatchIndex(session.matchId, player.getUniqueId());
        // Restore immediately while the player is still online so vanilla playerdata
        // is saved outside the arena, then remember the destination for rejoin.
        try {
            if (player.isOnline()) {
                restoreOnline(player, session);
            }
        } catch (Throwable ignored) {
        }
        pendingJoinRestores.put(player.getUniqueId(), session);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        SpectatorSession pending = pendingJoinRestores.remove(event.getPlayer().getUniqueId());
        if (pending == null) {
            return;
        }
        int delayTicks = plugin.getConfig().getInt("spectating.rejoin-delay-ticks", 5);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player player = event.getPlayer();
            if (player.isOnline()) {
                restoreOnline(player, pending);
                TextUtil.sendPrefixed(player, "<yellow>You were returned from spectator mode after rejoining.");
            }
        }, Math.max(1, delayTicks));
    }

    /**
     * Resolves an online player without touching the Bukkit singleton in headless unit tests.
     */
    @Nullable
    private Player onlinePlayer(@NotNull UUID uuid) {
        if (Bukkit.getServer() == null) {
            return null;
        }
        return Bukkit.getPlayer(uuid);
    }

    private void removeFromMatchIndex(@NotNull UUID matchId, @NotNull UUID playerUuid) {
        Set<UUID> uuids = spectatorsByMatch.get(matchId);
        if (uuids != null) {
            uuids.remove(playerUuid);
            if (uuids.isEmpty()) {
                spectatorsByMatch.remove(matchId);
            }
        }
    }

    private void restoreOnline(@NotNull Player player, @NotNull SpectatorSession session) {
        Location target = session.returnLocation.clone();
        World world = target.getWorld();
        if (world == null || PlayerRestoreSnapshot.isArenaLocation(target)) {
            Location lobby = PlayerRestoreSnapshot.resolveLobbySpawn();
            if (lobby != null) {
                target = lobby;
            }
        }
        GameMode mode = session.previousMode == GameMode.SPECTATOR ? GameMode.SURVIVAL : session.previousMode;
        player.setGameMode(mode);
        player.setAllowFlight(session.allowFlight && mode != GameMode.SURVIVAL);
        player.setFlying(session.flying && session.allowFlight && mode != GameMode.SURVIVAL);
        player.teleport(target);
        player.updateInventory();
    }
}
