package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitManager;
import com.axolotlpvp.ui.gui.PartyArenaSelectGUI;
import com.axolotlpvp.ui.gui.PartyKitSelectGUI;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("/team split and /team ffa use the GUI-first kit → map flow")
class TeamCommandMatchSetupTest {

    private AxolotlPvPPlugin plugin;
    private KitManager kitManager;
    private PartyKitSelectGUI kitSelectGUI;
    private PartyArenaSelectGUI arenaSelectGUI;
    private Player leader;
    private Command command;
    private TeamCommand teamCommand;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        kitManager = mock(KitManager.class);
        kitSelectGUI = mock(PartyKitSelectGUI.class);
        arenaSelectGUI = mock(PartyArenaSelectGUI.class);

        when(plugin.getKitManager()).thenReturn(kitManager);
        when(plugin.getPartyKitSelectGUI()).thenReturn(kitSelectGUI);
        when(plugin.getPartyArenaSelectGUI()).thenReturn(arenaSelectGUI);

        leader = mock(Player.class);
        when(leader.getUniqueId()).thenReturn(UUID.randomUUID());
        when(leader.getName()).thenReturn("TeamLeader");
        when(leader.hasPermission("axolotlpvp.team")).thenReturn(true);

        command = mock(Command.class);
        teamCommand = new TeamCommand(plugin);
    }

    @Test
    @DisplayName("Split with no kit opens the kit selection GUI")
    void testSplitOpensKitSelect() {
        assertTrue(teamCommand.onCommand(leader, command, "team", new String[]{"split"}));

        verify(kitSelectGUI).open(leader, PartyKitSelectGUI.PartyMatchType.SPLIT);
        verify(arenaSelectGUI, never()).open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("FFA with no kit opens the kit selection GUI")
    void testFfaOpensKitSelect() {
        assertTrue(teamCommand.onCommand(leader, command, "team", new String[]{"ffa"}));

        verify(kitSelectGUI).open(leader, PartyKitSelectGUI.PartyMatchType.FFA);
        verify(arenaSelectGUI, never()).open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Explicit kit skips step one and opens the map selection GUI")
    void testExplicitKitOpensArenaSelect() {
        Kit kit = mock(Kit.class);
        when(kit.isEnabled()).thenReturn(true);
        when(kitManager.getKit("nodebuff")).thenReturn(kit);

        assertTrue(teamCommand.onCommand(leader, command, "team",
                new String[]{"ffa", "nodebuff"}));

        verify(arenaSelectGUI).open(leader, PartyKitSelectGUI.PartyMatchType.FFA, kit);
        verify(kitSelectGUI, never()).open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Unknown kit falls back to the kit selection GUI")
    void testUnknownKitFallsBack() {
        when(kitManager.getKit("nope")).thenReturn(null);

        assertTrue(teamCommand.onCommand(leader, command, "team",
                new String[]{"split", "nope"}));

        verify(kitSelectGUI).open(leader, PartyKitSelectGUI.PartyMatchType.SPLIT);
        verify(arenaSelectGUI, never()).open(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
