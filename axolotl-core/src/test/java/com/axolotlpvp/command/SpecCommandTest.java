package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchManager;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.match.SpectatorManager;
import com.axolotlpvp.ui.gui.LiveMatchesGUI;
import com.axolotlpvp.ui.gui.SpectateMatchGUI;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("/spec live-match browser command")
class SpecCommandTest {

    private AxolotlPvPPlugin plugin;
    private MatchManager matchManager;
    private SpectatorManager spectatorManager;
    private LiveMatchesGUI liveMatchesGUI;
    private SpectateMatchGUI spectateMatchGUI;
    private Player player;
    private Command command;
    private SpecCommand specCommand;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        matchManager = mock(MatchManager.class);
        spectatorManager = mock(SpectatorManager.class);
        liveMatchesGUI = mock(LiveMatchesGUI.class);
        spectateMatchGUI = mock(SpectateMatchGUI.class);

        when(plugin.getMatchManager()).thenReturn(matchManager);
        when(plugin.getSpectatorManager()).thenReturn(spectatorManager);
        when(plugin.getLiveMatchesGUI()).thenReturn(liveMatchesGUI);
        when(plugin.getSpectateMatchGUI()).thenReturn(spectateMatchGUI);

        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Viewer");
        when(player.hasPermission("axolotlpvp.spec")).thenReturn(true);

        command = mock(Command.class);
        specCommand = new SpecCommand(plugin);
    }

    @Test
    @DisplayName("No arguments opens the live match browser")
    void testOpensBrowser() {
        assertTrue(specCommand.onCommand(player, command, "spec", new String[0]));
        verify(liveMatchesGUI).open(player);
    }

    @Test
    @DisplayName("'leave' only runs when the player is spectating")
    void testLeaveWhenNotSpectating() {
        when(spectatorManager.isSpectating(player)).thenReturn(false);

        assertTrue(specCommand.onCommand(player, command, "spec", new String[]{"leave"}));

        verify(spectatorManager, never()).leave(player);
    }

    @Test
    @DisplayName("'leave' restores a spectating player")
    void testLeaveWhenSpectating() {
        when(spectatorManager.isSpectating(player)).thenReturn(true);

        assertTrue(specCommand.onCommand(player, command, "spec", new String[]{"leave"}));

        verify(spectatorManager).leave(player);
    }

    @Test
    @DisplayName("/spec <player> opens that player's live match detail")
    void testSpectatePlayerMatch() {
        Player target = mock(Player.class);
        UUID targetId = UUID.randomUUID();
        Match match = mock(Match.class);
        UUID matchId = UUID.randomUUID();

        when(target.getUniqueId()).thenReturn(targetId);
        when(target.isOnline()).thenReturn(true);
        when(target.getName()).thenReturn("Fighter");
        when(match.getMatchId()).thenReturn(matchId);
        when(match.getState()).thenReturn(MatchState.ACTIVE);
        when(matchManager.getMatch(target)).thenReturn(match);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer("Fighter")).thenReturn(target);

            assertTrue(specCommand.onCommand(player, command, "spec", new String[]{"Fighter"}));
        }

        verify(spectateMatchGUI).open(player, matchId);
    }
}
