package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.ArmorTrimSelection;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitArmorTrims;
import com.axolotlpvp.kit.KitManager;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.ProfileManager;
import com.axolotlpvp.profile.Rank;
import com.axolotlpvp.ui.gui.KitGUI;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("/kit trim per-piece armor trim command")
class KitCommandTrimTest {

    private AxolotlPvPPlugin plugin;
    private KitManager kitManager;
    private ProfileManager profileManager;
    private Player player;
    private PlayerProfile profile;
    private Kit kit;
    private KitCommand command;
    private Command cmd;
    private UUID uuid;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        kitManager = mock(KitManager.class);
        profileManager = mock(ProfileManager.class);
        when(plugin.getKitManager()).thenReturn(kitManager);
        when(plugin.getProfileManager()).thenReturn(profileManager);

        kit = mock(Kit.class);
        when(kit.getId()).thenReturn("nodebuff");
        when(kit.getDisplayName()).thenReturn("NoDebuff");
        when(kitManager.getKit("nodebuff")).thenReturn(kit);

        player = mock(Player.class);
        uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Alex");
        when(player.hasPermission("axolotlpvp.kit")).thenReturn(true);

        profile = new PlayerProfile(uuid, "Alex", Rank.IRON_1, 1100, 0.0);
        when(profileManager.getProfile(uuid)).thenReturn(profile);
        when(profileManager.resetArmorTrim(any(), any())).thenAnswer(inv -> {
            profile.removeArmorTrim(inv.getArgument(1));
            return CompletableFuture.completedFuture(null);
        });

        command = new KitCommand(plugin, mock(KitGUI.class));
        cmd = mock(Command.class);
    }

    @Test
    @DisplayName("sets trims per armor piece and accumulates multiple pieces")
    void setsPerPieceTrims() {
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "helmet", "gold", "vex"});
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "boots", "iron", "ward"});

        KitArmorTrims result = KitArmorTrims.deserialize(profile.getArmorTrim("nodebuff"));
        assertEquals(2, result.size());
        assertEquals("gold:vex", result.get(KitArmorTrims.ArmorPiece.HELMET).serialize());
        assertEquals("iron:ward", result.get(KitArmorTrims.ArmorPiece.BOOTS).serialize());
        assertNull(result.get(KitArmorTrims.ArmorPiece.CHESTPLATE));
        verify(profileManager, atLeast(2)).saveProfile(profile);
    }

    @Test
    @DisplayName("clears one piece without touching the others, and clears all pieces")
    void clearsPieces() {
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "helmet", "gold", "vex"});
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "boots", "iron", "ward"});
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "helmet", "clear"});

        KitArmorTrims afterPieceClear = KitArmorTrims.deserialize(profile.getArmorTrim("nodebuff"));
        assertNull(afterPieceClear.get(KitArmorTrims.ArmorPiece.HELMET));
        assertEquals("iron:ward", afterPieceClear.get(KitArmorTrims.ArmorPiece.BOOTS).serialize());

        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "clear"});
        assertNull(profile.getArmorTrim("nodebuff"));
        verify(profileManager, atLeastOnce()).resetArmorTrim(uuid, "nodebuff");
    }

    @Test
    @DisplayName("legacy material/pattern form applies the trim to all four pieces")
    void legacyAppliesToAllPieces() {
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "gold", "vex"});
        KitArmorTrims result = KitArmorTrims.deserialize(profile.getArmorTrim("nodebuff"));
        assertEquals(4, result.size());
        for (KitArmorTrims.ArmorPiece piece : KitArmorTrims.ArmorPiece.values()) {
            assertEquals("gold:vex", result.get(piece).serialize());
        }
    }

    @Test
    @DisplayName("Copper rank is denied and cannot set trims")
    void rankGateDeniesCopper() {
        profile.setRank(Rank.COPPER_3);
        command.onCommand(player, cmd, "kit", new String[]{"trim", "nodebuff", "helmet", "gold", "vex"});
        assertNull(profile.getArmorTrim("nodebuff"));
        verify(profileManager, never()).saveProfile(profile);
    }

    @Test
    @DisplayName("tab completion suggests pieces, materials, then patterns")
    void tabCompletion() {
        List<String> subcommands = command.onTabComplete(player, cmd, "kit", new String[]{"trim"});
        assertNotNull(subcommands);
        assertTrue(subcommands.contains("trim"));

        when(kitManager.getEnabledKits()).thenReturn(List.of(kit));
        List<String> kits = command.onTabComplete(player, cmd, "kit", new String[]{"trim", "node"});
        assertNotNull(kits);
        assertTrue(kits.contains("nodebuff"));

        List<String> third = command.onTabComplete(player, cmd, "kit", new String[]{"trim", "nodebuff", ""});
        assertNotNull(third);
        assertTrue(third.contains("helmet"));
        assertTrue(third.contains("gold"));
        assertTrue(third.contains("clear"));

        List<String> fourth = command.onTabComplete(player, cmd, "kit", new String[]{"trim", "nodebuff", "helmet", ""});
        assertNotNull(fourth);
        assertTrue(fourth.contains("gold"));
        assertTrue(fourth.contains("clear"));

        List<String> fifth = command.onTabComplete(player, cmd, "kit", new String[]{"trim", "nodebuff", "helmet", "gold", ""});
        assertNotNull(fifth);
        assertTrue(fifth.contains("vex"));
    }
}
