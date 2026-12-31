package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.MatchManager;
import com.axolotlpvp.match.types.TeamPracticeMatch;
import com.axolotlpvp.command.PracticeCommand;
import com.axolotlpvp.party.PartyManager;
import com.axolotlpvp.practice.PracticeManager;
import com.axolotlpvp.queue.QueueManager;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("Practice GUI flow & team bot sizing")
class PracticeMenuGUITest {

    private AxolotlPvPPlugin plugin;
    private MatchManager matchManager;
    private QueueManager queueManager;
    private PartyManager partyManager;
    private PracticeManager practiceManager;
    private Player player;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        matchManager = mock(MatchManager.class);
        queueManager = mock(QueueManager.class);
        partyManager = mock(PartyManager.class);
        practiceManager = mock(PracticeManager.class);

        when(plugin.getMatchManager()).thenReturn(matchManager);
        when(plugin.getQueueManager()).thenReturn(queueManager);
        when(plugin.getPartyManager()).thenReturn(partyManager);
        when(plugin.getPracticeManager()).thenReturn(practiceManager);
        when(plugin.isCitizensAvailable()).thenReturn(true);

        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Practicer");
        when(player.hasPermission("axolotlpvp.practice")).thenReturn(true);

        when(matchManager.isInMatch(any(Player.class))).thenReturn(false);
        when(queueManager.isInQueue(any(UUID.class))).thenReturn(false);
    }

    @Test
    @DisplayName("/practice with no arguments opens the standalone practice hub")
    void testPracticeCommandOpensGUI() {
        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[0]));

        verify(practiceManager).openHub(player);
    }

    @Test
    @DisplayName("/practice gui also opens the standalone practice hub")
    void testPracticeGuiSubcommandOpensGUI() {
        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"gui"}));

        verify(practiceManager).openHub(player);
    }

    @Test
    @DisplayName("/practice stop routes to the practice manager even while in a match")
    void testPracticeStopRoutesToManager() {
        when(matchManager.isInMatch(player)).thenReturn(true);
        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"stop"}));

        verify(practiceManager).stop(player);
        verify(practiceManager, never()).openHub(player);
    }

    @Test
    @DisplayName("/practice stop aliases leave, quit, and exit and always reach the manager")
    void testPracticeStopAliases() {
        when(matchManager.isInMatch(player)).thenReturn(true);
        PracticeCommand command = new PracticeCommand(plugin);
        for (String alias : new String[]{"stop", "leave", "quit", "exit"}) {
            assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{alias}));
        }
        verify(practiceManager, times(4)).stop(player);
        verify(practiceManager, never()).openHub(player);
    }

    @Test
    @DisplayName("/practice progress opens the live drill progress menu")
    void testPracticeProgressRoutesToManager() {
        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"progress"}));
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"status"}));

        verify(practiceManager, times(2)).openProgress(player);
        verify(practiceManager, never()).openHub(player);
    }

    @Test
    @DisplayName("/practice restart resets the active drill")
    void testPracticeRestartRoutesToManager() {
        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"restart"}));
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"reset"}));

        verify(practiceManager, times(2)).restartDrill(player);
        verify(practiceManager, never()).openHub(player);
    }

    @Test
    @DisplayName("Team practice fields 4 bots for a 2-3 player party and 5 for a full party")
    void testTeamPracticeBotCount() {
        ArenaInstance arena = mock(ArenaInstance.class);
        Kit kit = mock(Kit.class);
        when(kit.getId()).thenReturn("nodebuff");

        TeamPracticeMatch twoPlayer = new TeamPracticeMatch(plugin, arena, kit, party(2), "HARD");
        assertEquals(4, twoPlayer.getBotCount());

        TeamPracticeMatch fourPlayer = new TeamPracticeMatch(plugin, arena, kit, party(4), "EASY");
        assertEquals(5, fourPlayer.getBotCount());

        long team0 = fourPlayer.getParticipants().stream()
                .filter(p -> p.getTeamIndex() == 0)
                .count();
        assertEquals(4, team0, "Every party member must be on the player team");
    }

    private List<Player> party(int size) {
        List<Player> members = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            Player member = mock(Player.class);
            when(member.getUniqueId()).thenReturn(UUID.randomUUID());
            when(member.getName()).thenReturn("Member" + (i + 1));
            members.add(member);
        }
        return members;
    }
}
