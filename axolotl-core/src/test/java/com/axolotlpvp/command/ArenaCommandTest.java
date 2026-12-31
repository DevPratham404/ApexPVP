package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaManager;
import com.axolotlpvp.arena.ArenaTemplate;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("ArenaCommand Administrative Tests")
public class ArenaCommandTest {

    private AxolotlPvPPlugin plugin;
    private ArenaManager arenaManager;
    private ArenaCommand command;
    private Command mockCmd;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        arenaManager = mock(ArenaManager.class);
        when(plugin.getArenaManager()).thenReturn(arenaManager);

        command = new ArenaCommand(plugin);
        mockCmd = mock(Command.class);
    }

    @Test
    @DisplayName("Verify permission rejection when sender lacks axolotlpvp.arena.admin")
    void testPermissionDenied() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(false);

        boolean result = command.onCommand(sender, mockCmd, "arena", new String[]{"list"});
        assertTrue(result);
        verify(sender).sendMessage(argThat((net.kyori.adventure.text.Component c) -> true));
        verify(arenaManager, never()).getAllTemplates();
    }

    @Test
    @DisplayName("Verify /arena list formats templates correctly")
    void testArenaList() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);

        ArenaBounds bounds = new ArenaBounds(-30, 0, -30, 30, 40, 30);
        ArenaTemplate.SpawnPoint sa = new ArenaTemplate.SpawnPoint(-18.5, 1.0, 0.5, -90.0f, 0.0f);
        ArenaTemplate.SpawnPoint sb = new ArenaTemplate.SpawnPoint(18.5, 1.0, 0.5, 90.0f, 0.0f);
        ArenaTemplate.SpawnPoint spec = new ArenaTemplate.SpawnPoint(0.5, 15.0, 0.5, 0.0f, 45.0f);

        ArenaTemplate template = new ArenaTemplate(1, "colosseum", "Colosseum", bounds, sa, sb, spec, true, true, 64, 84, "colosseum.schem");
        when(arenaManager.getAllTemplates()).thenReturn(List.of(template));
        when(arenaManager.getInstances("colosseum")).thenReturn(Collections.emptyList());

        boolean result = command.onCommand(sender, mockCmd, "arena", new String[]{"list"});
        assertTrue(result);
        verify(sender, atLeastOnce()).sendMessage(any(net.kyori.adventure.text.Component.class));
    }

    @Test
    @DisplayName("Verify /arena tp teleports admin into spectator spawn")
    void testArenaTeleport() {
        Player player = mock(Player.class);
        when(player.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);

        ArenaTemplate template = mock(ArenaTemplate.class);
        when(template.getId()).thenReturn("colosseum");
        when(template.getDisplayName()).thenReturn("Colosseum");
        when(arenaManager.getTemplate("colosseum")).thenReturn(template);

        ArenaInstance instance = mock(ArenaInstance.class);
        Location specLoc = new Location(mock(World.class), 1000.5, 79.0, 0.5);
        when(instance.getSpectatorSpawn()).thenReturn(specLoc);
        when(arenaManager.getInstances("colosseum")).thenReturn(List.of(instance));
        when(player.teleportAsync(specLoc)).thenReturn(CompletableFuture.completedFuture(true));

        boolean result = command.onCommand(player, mockCmd, "arena", new String[]{"tp", "colosseum"});
        assertTrue(result);
        verify(player).teleportAsync(specLoc);
    }

    @Test
    @DisplayName("Verify /arena reload triggers template reload")
    void testArenaReload() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);

        boolean result = command.onCommand(sender, mockCmd, "arena", new String[]{"reload"});
        assertTrue(result);
        verify(arenaManager).reloadTemplates();
    }

    @Test
    @DisplayName("Verify tab completion returns subcommands and template IDs")
    void testTabCompletion() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);

        ArenaTemplate template = mock(ArenaTemplate.class);
        when(template.getId()).thenReturn("colosseum");
        when(arenaManager.getAllTemplates()).thenReturn(List.of(template));

        List<String> subCompletions = command.onTabComplete(sender, mockCmd, "arena", new String[]{""});
        assertNotNull(subCompletions);
        assertTrue(subCompletions.contains("list"));
        assertTrue(subCompletions.contains("create"));
        assertTrue(subCompletions.contains("import"));
        assertTrue(subCompletions.contains("tp"));
        assertTrue(subCompletions.contains("setspawn"));
        assertTrue(subCompletions.contains("reload"));

        List<String> tpCompletions = command.onTabComplete(sender, mockCmd, "arena", new String[]{"tp", ""});
        assertNotNull(tpCompletions);
        assertTrue(tpCompletions.contains("colosseum"));

        when(arenaManager.getAvailableSchematicFiles()).thenReturn(List.of("glacier.schem", "temple.schematic"));
        List<String> importCompletions = command.onTabComplete(sender, mockCmd, "arena", new String[]{"import", ""});
        assertNotNull(importCompletions);
        assertTrue(importCompletions.contains("glacier.schem"));

        List<String> spawnCompletions = command.onTabComplete(sender, mockCmd, "arena", new String[]{"setspawn", "colosseum", ""});
        assertNotNull(spawnCompletions);
        assertTrue(spawnCompletions.contains("a"));
        assertTrue(spawnCompletions.contains("b"));
        assertTrue(spawnCompletions.contains("spec"));
    }

    @Test
    @DisplayName("Verify /arena create registers new template with radius fallback")
    void testArenaCreateRadiusFallback() {
        Player player = mock(Player.class);
        when(player.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);
        when(arenaManager.getTemplate("neon_city")).thenReturn(null);
        when(arenaManager.createTemplate(eq("neon_city"), eq("Neon City"), any(ArenaBounds.class), any(), any(), any()))
                .thenReturn(true);

        boolean result = command.onCommand(player, mockCmd, "arena", new String[]{"create", "neon_city", "Neon City", "35"});
        assertTrue(result);
        verify(arenaManager).createTemplate(eq("neon_city"), eq("Neon City"), any(ArenaBounds.class), any(), any(), any());
    }

    @Test
    @DisplayName("Verify /arena create rejects if template already exists")
    void testArenaCreateDuplicateRejection() {
        Player player = mock(Player.class);
        when(player.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);
        ArenaTemplate existing = mock(ArenaTemplate.class);
        when(arenaManager.getTemplate("colosseum")).thenReturn(existing);

        boolean result = command.onCommand(player, mockCmd, "arena", new String[]{"create", "colosseum"});
        assertTrue(result);
        verify(arenaManager, never()).createTemplate(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Verify /arena import registers map from maps folder")
    void testArenaImport() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);

        java.io.File mockFile = mock(java.io.File.class);
        when(mockFile.exists()).thenReturn(true);
        when(arenaManager.getSchematicFile("castle.schem")).thenReturn(mockFile);
        when(arenaManager.getTemplate("castle")).thenReturn(null);
        when(arenaManager.createTemplate(eq("castle"), eq("Castle Arena"), any(), any(), any(), any(), eq("castle.schem")))
                .thenReturn(true);

        boolean result = command.onCommand(sender, mockCmd, "arena", new String[]{"import", "castle.schem", "castle", "Castle Arena"});
        assertTrue(result);
        verify(arenaManager).createTemplate(eq("castle"), eq("Castle Arena"), any(), any(), any(), any(), eq("castle.schem"));
    }

    @Test
    @DisplayName("Verify /arena create copies a WorldEdit selection into a schematic and uses it")
    void testArenaCreateCopiesWorldEditSelection() throws Exception {
        Player player = mock(Player.class);
        when(player.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);
        World world = mock(World.class);
        when(player.getWorld()).thenReturn(world);
        when(arenaManager.getTemplate("selected")).thenReturn(null);

        java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("axolotl-arena-selection");
        java.io.File schematicsFolder = tempDir.toFile();
        when(arenaManager.getSchematicsFolder()).thenReturn(schematicsFolder);

        ArenaBounds selection = new ArenaBounds(-120, 60, 40, -109, 72, 51);
        java.io.File expectedSchematic = new java.io.File(schematicsFolder, "selected.schem");

        try (org.mockito.MockedStatic<com.axolotlpvp.integration.worldedit.WorldEditHook> hook =
                     mockStatic(com.axolotlpvp.integration.worldedit.WorldEditHook.class)) {
            hook.when(() -> com.axolotlpvp.integration.worldedit.WorldEditHook.getPlayerSelectionBounds(player))
                    .thenReturn(selection);
            hook.when(() -> com.axolotlpvp.integration.worldedit.WorldEditHook.saveRegionAsSchematic(
                            eq(world), eq(-120), eq(60), eq(40), eq(-109), eq(72), eq(51), any(java.io.File.class)))
                    .thenReturn(true);
            when(arenaManager.createTemplate(eq("selected"), eq("Selected"), any(ArenaBounds.class),
                    any(), any(), any(), eq("selected.schem"))).thenReturn(true);

            boolean result = command.onCommand(player, mockCmd, "arena",
                    new String[]{"create", "selected", "Selected"});
            assertTrue(result);

            hook.verify(() -> com.axolotlpvp.integration.worldedit.WorldEditHook.saveRegionAsSchematic(
                    eq(world), eq(-120), eq(60), eq(40), eq(-109), eq(72), eq(51), eq(expectedSchematic)));
            verify(arenaManager).createTemplate(eq("selected"), eq("Selected"), argThat(bounds ->
                            bounds.getMinX() == -6 && bounds.getMaxX() == 5
                                    && bounds.getMinZ() == -5 && bounds.getMaxZ() == 6
                                    && bounds.getMaxY() == 25),
                    any(), any(), any(), eq("selected.schem"));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tempDir.toFile().delete();
        }
    }

    @Test
    @DisplayName("Verify /arena create aborts when copying the WorldEdit selection fails")
    void testArenaCreateSelectionCopyFailure() throws Exception {
        Player player = mock(Player.class);
        when(player.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);
        World world = mock(World.class);
        when(player.getWorld()).thenReturn(world);
        when(arenaManager.getTemplate("broken")).thenReturn(null);

        java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("axolotl-arena-selection-fail");
        when(arenaManager.getSchematicsFolder()).thenReturn(tempDir.toFile());
        ArenaBounds selection = new ArenaBounds(0, 64, 0, 11, 74, 11);

        try (org.mockito.MockedStatic<com.axolotlpvp.integration.worldedit.WorldEditHook> hook =
                     mockStatic(com.axolotlpvp.integration.worldedit.WorldEditHook.class)) {
            hook.when(() -> com.axolotlpvp.integration.worldedit.WorldEditHook.getPlayerSelectionBounds(player))
                    .thenReturn(selection);
            hook.when(() -> com.axolotlpvp.integration.worldedit.WorldEditHook.saveRegionAsSchematic(
                            eq(world), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), any(java.io.File.class)))
                    .thenReturn(false);

            boolean result = command.onCommand(player, mockCmd, "arena", new String[]{"create", "broken"});
            assertTrue(result);
            verify(arenaManager, never()).createTemplate(any(), any(), any(), any(), any(), any());
            verify(arenaManager, never()).createTemplate(any(), any(), any(), any(), any(), any(), any());
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tempDir.toFile().delete();
        }
    }

    @Test
    @DisplayName("Verify /arena create rejects a WorldEdit selection that is too small")
    void testArenaCreateSelectionTooSmall() {
        Player player = mock(Player.class);
        when(player.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);
        when(arenaManager.getTemplate("tiny")).thenReturn(null);
        ArenaBounds tiny = new ArenaBounds(0, 64, 0, 2, 66, 2);

        try (org.mockito.MockedStatic<com.axolotlpvp.integration.worldedit.WorldEditHook> hook =
                     mockStatic(com.axolotlpvp.integration.worldedit.WorldEditHook.class)) {
            hook.when(() -> com.axolotlpvp.integration.worldedit.WorldEditHook.getPlayerSelectionBounds(player))
                    .thenReturn(tiny);
            command.onCommand(player, mockCmd, "arena", new String[]{"create", "tiny"});
            verify(arenaManager, never()).createTemplate(any(), any(), any(), any(), any(), any());
            verify(arenaManager, never()).createTemplate(any(), any(), any(), any(), any(), any(), any());
        }
    }

    @Test
    @DisplayName("Verify /arena delete removes a normal arena template")
    void testArenaDelete() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);
        ArenaTemplate template = mock(ArenaTemplate.class);
        when(template.getDisplayName()).thenReturn("Old Junk Arena");
        when(arenaManager.getTemplate("selcheck")).thenReturn(template);
        when(arenaManager.deleteArena("selcheck")).thenReturn(true);

        boolean result = command.onCommand(sender, mockCmd, "arena", new String[]{"delete", "selcheck"});
        assertTrue(result);
        verify(arenaManager).deleteArena("selcheck");
    }

    @Test
    @DisplayName("Verify the internal practice drill arena cannot be deleted through /arena")
    void testPracticeDrillCannotBeDeleted() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.arena.admin")).thenReturn(true);

        boolean result = command.onCommand(sender, mockCmd, "arena", new String[]{"delete", "practice_drill"});
        assertTrue(result);
        verify(arenaManager, never()).deleteArena(anyString());
    }

}
