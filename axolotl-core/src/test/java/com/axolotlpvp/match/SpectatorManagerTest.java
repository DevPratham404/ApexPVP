package com.axolotlpvp.match;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.kit.Kit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Spectator session lifecycle")
class SpectatorManagerTest {

    private AxolotlPvPPlugin plugin;
    private MatchManager matchManager;
    private SpectatorManager spectatorManager;
    private World world;
    private Location returnLocation;
    private Location spectatorSpawn;
    private Match match;
    private UUID matchId;
    private UUID playerId;
    private Player player;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        matchManager = mock(MatchManager.class);
        when(plugin.getMatchManager()).thenReturn(matchManager);
        spectatorManager = new SpectatorManager(plugin);

        world = mock(World.class);
        returnLocation = new Location(world, 0.5, 64, 0.5);
        spectatorSpawn = new Location(world, 20.5, 70, 20.5);

        matchId = UUID.randomUUID();
        Kit kit = mock(Kit.class);
        when(kit.getDisplayName()).thenReturn("<yellow>Nodebuff</yellow>");
        ArenaTemplate template = mock(ArenaTemplate.class);
        when(template.getDisplayName()).thenReturn("Colosseum");
        ArenaInstance arena = mock(ArenaInstance.class);
        when(arena.getSpectatorSpawn()).thenReturn(spectatorSpawn);
        when(arena.getTemplate()).thenReturn(template);

        match = mock(Match.class);
        when(match.getMatchId()).thenReturn(matchId);
        when(match.getKit()).thenReturn(kit);
        when(match.getArena()).thenReturn(arena);
        when(match.getState()).thenReturn(MatchState.ACTIVE);

        playerId = UUID.randomUUID();
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getName()).thenReturn("Watcher");
        when(player.getLocation()).thenReturn(returnLocation);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.getAllowFlight()).thenReturn(false);
        when(player.isFlying()).thenReturn(false);
        when(player.isOnline()).thenReturn(true);
    }

    @Test
    @DisplayName("Spectating teleports to the spectator spawn in spectator mode")
    void testSpectate() {
        assertTrue(spectatorManager.spectate(player, match));

        verify(player).setGameMode(GameMode.SPECTATOR);
        verify(player).teleport(spectatorSpawn);
        assertTrue(spectatorManager.isSpectating(player));
        assertTrue(matchId.equals(spectatorManager.getSpectatedMatchId(player)));
        assertTrue(spectatorManager.getSpectatorCount(matchId) == 1);
    }

    @Test
    @DisplayName("Leaving restores the previous game mode and location")
    void testLeave() {
        assertTrue(spectatorManager.spectate(player, match));
        spectatorManager.leave(player);

        verify(player).setGameMode(GameMode.SURVIVAL);
        verify(player).teleport(returnLocation);
        assertFalse(spectatorManager.isSpectating(player));
    }

    @Test
    @DisplayName("Participants cannot spectate their own match")
    void testParticipantCannotSpectate() {
        when(match.isParticipant(playerId)).thenReturn(true);

        assertFalse(spectatorManager.spectate(player, match));
        verify(player, never()).setGameMode(GameMode.SPECTATOR);
    }

    @Test
    @DisplayName("Match cleanup leaves all spectators")
    void testLeaveAll() {
        Player second = mock(Player.class);
        UUID secondId = UUID.randomUUID();
        when(second.getUniqueId()).thenReturn(secondId);
        when(second.getLocation()).thenReturn(returnLocation);
        when(second.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(second.isOnline()).thenReturn(true);

        assertTrue(spectatorManager.spectate(player, match));
        assertTrue(spectatorManager.spectate(second, match));

        spectatorManager.leaveAll(matchId);

        assertFalse(spectatorManager.isSpectating(player));
        assertFalse(spectatorManager.isSpectating(second));
        assertTrue(spectatorManager.getSpectatorCount(matchId) == 0);
    }

    @Test
    @DisplayName("Players already in a match cannot spectate another")
    void testAlreadyInMatch() {
        when(matchManager.isInMatch(player)).thenReturn(true);

        assertFalse(spectatorManager.spectate(player, match));
        verify(player, never()).teleport(any(Location.class));
    }
}
