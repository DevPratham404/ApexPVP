package com.apexpvp.ui.gui;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.arena.ArenaInstance;
import com.apexpvp.kit.Kit;
import com.apexpvp.match.MatchManager;
import com.apexpvp.match.types.TeamPracticeMatch;
import com.apexpvp.command.PracticeCommand;
import com.apexpvp.party.PartyManager;
import com.apexpvp.queue.QueueManager;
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

    private ApexPvPPlugin plugin;
    private MatchManager matchManager;
    private QueueManager queueManager;
    private PartyManager partyManager;
    private Player player;

    @BeforeEach
    void setUp() {
        plugin = mock(ApexPvPPlugin.class);
        matchManager = mock(MatchManager.class);
        queueManager = mock(QueueManager.class);
        partyManager = mock(PartyManager.class);

        when(plugin.getMatchManager()).thenReturn(matchManager);
        when(plugin.getQueueManager()).thenReturn(queueManager);
        when(plugin.getPartyManager()).thenReturn(partyManager);
        when(plugin.isCitizensAvailable()).thenReturn(true);

        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Practicer");
        when(player.hasPermission("apexpvp.practice")).thenReturn(true);

        when(matchManager.isInMatch(any(Player.class))).thenReturn(false);
        when(queueManager.isInQueue(any(UUID.class))).thenReturn(false);
    }

    @Test
    @DisplayName("/practice with no arguments opens the practice GUI instead of starting a match")
    void testPracticeCommandOpensGUI() {
        PracticeMenuGUI gui = mock(PracticeMenuGUI.class);
        when(plugin.getPracticeMenuGUI()).thenReturn(gui);

        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[0]));

        verify(gui).open(player);
    }

    @Test
    @DisplayName("/practice gui also opens the practice GUI")
    void testPracticeGuiSubcommandOpensGUI() {
        PracticeMenuGUI gui = mock(PracticeMenuGUI.class);
        when(plugin.getPracticeMenuGUI()).thenReturn(gui);

        PracticeCommand command = new PracticeCommand(plugin);
        assertTrue(command.onCommand(player, mock(Command.class), "practice", new String[]{"gui"}));

        verify(gui).open(player);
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
