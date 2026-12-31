package com.axolotlpvp.match;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.listener.MatchListener;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Match quit/rejoin detach behavior")
class MatchQuitRestoreTest {

    private AxolotlPvPPlugin plugin;
    private MatchManager matchManager;
    private Player player;
    private UUID uuid;
    private TestMatch match;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        matchManager = mock(MatchManager.class);
        when(plugin.getMatchManager()).thenReturn(matchManager);

        player = mock(Player.class);
        uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Runner");

        match = new TestMatch(plugin, mock(ArenaInstance.class), mock(Kit.class));
    }

    @Test
    @DisplayName("Quitting detaches the participant and queues the snapshot for rejoin restore")
    void testQuitSavesPendingRestoreAndUnregisters() {
        match.addParticipant(player, 0);
        PlayerRestoreSnapshot snapshot = mock(PlayerRestoreSnapshot.class);
        match.snapshots.put(uuid, snapshot);

        match.onPlayerQuit(player);

        assertNull(match.getParticipant(uuid), "quitter must leave the match roster");
        assertFalse(match.snapshots.containsKey(uuid), "snapshot must move to pending restore");
        verify(matchManager).savePendingRestore(uuid, snapshot);
        verify(matchManager).unregisterParticipant(uuid);
    }

    @Test
    @DisplayName("Quitting without a snapshot still unregisters the participant")
    void testQuitWithoutSnapshotStillUnregisters() {
        match.addParticipant(player, 0);

        match.onPlayerQuit(player);

        assertNull(match.getParticipant(uuid));
        verify(matchManager, never()).savePendingRestore(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(matchManager).unregisterParticipant(uuid);
    }

    @Test
    @DisplayName("Forfeiting eliminates the player and moves them to spectator mode")
    void testForfeitMarksParticipantEliminated() {
        Player teammate = mock(Player.class);
        UUID teammateId = UUID.randomUUID();
        when(teammate.getUniqueId()).thenReturn(teammateId);
        when(teammate.getName()).thenReturn("Teammate");

        Player opponent = mock(Player.class);
        UUID opponentId = UUID.randomUUID();
        when(opponent.getUniqueId()).thenReturn(opponentId);
        when(opponent.getName()).thenReturn("Opponent");

        match.addParticipant(player, 0);
        match.addParticipant(teammate, 0);
        match.addParticipant(opponent, 1);
        match.state.set(MatchState.ACTIVE);

        org.bukkit.Location specSpawn = mock(org.bukkit.Location.class);
        when(match.getArena().getSpectatorSpawn()).thenReturn(specSpawn);

        org.junit.jupiter.api.Assertions.assertTrue(match.forfeit(player));

        assertFalse(match.getParticipant(uuid).isAlive());
        assertTrue(match.getParticipant(uuid).isSpectator());
        assertTrue(match.getParticipant(teammateId).isAlive(), "Teammates must remain in the match");
        verify(player).setGameMode(org.bukkit.GameMode.SPECTATOR);
        verify(player).teleport(specSpawn);
    }

    @Test
    @DisplayName("Leaving a match the player is not in does nothing")
    void testForfeitUnknownPlayer() {
        assertFalse(match.forfeit(player));
    }

    private static final class TestMatch extends Match {
        private TestMatch(AxolotlPvPPlugin plugin, ArenaInstance arena, Kit kit) {
            super(plugin, arena, kit);
        }

        @Override
        protected void processMatchResults(int winningTeamIndex) {
        }
    }
    @Test
    @DisplayName("Quitting while online restores the player immediately before saving pending restore")
    void testOnlineQuitRestoresImmediately() {
        when(player.isOnline()).thenReturn(true);
        match.addParticipant(player, 0);
        PlayerRestoreSnapshot snapshot = mock(PlayerRestoreSnapshot.class);
        match.snapshots.put(uuid, snapshot);

        match.onPlayerQuit(player);

        verify(snapshot).restore(player, false);
        verify(matchManager).savePendingRestore(uuid, snapshot);
        verify(matchManager).unregisterParticipant(uuid);
    }

    @Test
    @DisplayName("Joining consumes the pending restore and clears stale match registration")
    void testJoinAppliesPendingRestore() {
        PlayerRestoreSnapshot snapshot = mock(PlayerRestoreSnapshot.class);
        when(matchManager.consumePendingRestore(uuid)).thenReturn(snapshot);
        PlayerJoinEvent joinEvent = mock(PlayerJoinEvent.class);
        when(joinEvent.getPlayer()).thenReturn(player);

        MatchListener listener = new MatchListener(matchManager, plugin);
        listener.onPlayerJoin(joinEvent);

        verify(matchManager).unregisterParticipant(uuid);
        verify(snapshot).restore(player, false);
    }

}
