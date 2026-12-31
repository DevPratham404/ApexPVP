package com.axolotlpvp.practice.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.practice.PracticeManager;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.*;

@DisplayName("Drill progress GUI click routing & cancellation")
class DrillProgressGuiTest {

    private AxolotlPvPPlugin plugin;
    private PracticeManager manager;
    private DrillProgressGui gui;
    private Player player;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        manager = mock(PracticeManager.class);
        when(plugin.getPracticeManager()).thenReturn(manager);
        gui = new DrillProgressGui(plugin);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    }

    private InventoryClickEvent click(int rawSlot) {
        Inventory inv = mock(Inventory.class);
        UUID uuid = player.getUniqueId();
        InventoryHolder holder = new DrillProgressGui.Holder(uuid);
        when(inv.getHolder()).thenReturn(holder);
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getInventory()).thenReturn(inv);
        when(event.getWhoClicked()).thenReturn(player);
        when(event.getRawSlot()).thenReturn(rawSlot);
        gui.onInventoryClick(event);
        verify(event, atLeastOnce()).setCancelled(true);
        return event;
    }

    @Test
    @DisplayName("Restart button asks the manager to restart the active drill")
    void testRestartButton() {
        click(DrillProgressGui.RESTART_SLOT);
        verify(manager).restartDrill(player);
        verify(manager, never()).stop(player);
        verify(player, never()).closeInventory();
    }

    @Test
    @DisplayName("Resume button only closes the progress screen")
    void testResumeButton() {
        click(DrillProgressGui.CLOSE_SLOT);
        verify(player).closeInventory();
        verify(manager, never()).restartDrill(player);
        verify(manager, never()).stop(player);
    }

    @Test
    @DisplayName("Leave button closes the screen and stops the drill")
    void testLeaveButton() {
        click(DrillProgressGui.LEAVE_SLOT);
        verify(player).closeInventory();
        verify(manager).stop(player);
    }

    @Test
    @DisplayName("Clicks on decorative slots do nothing beyond cancellation")
    void testDecorativeSlotIgnored() {
        click(DrillProgressGui.SUMMARY_SLOT);
        verify(manager, never()).restartDrill(player);
        verify(manager, never()).stop(player);
        verify(player, never()).closeInventory();
    }

    @Test
    @DisplayName("Clicks in unrelated inventories are not cancelled")
    void testUnrelatedInventoryIgnored() {
        Inventory inv = mock(Inventory.class);
        when(inv.getHolder()).thenReturn(null);
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getInventory()).thenReturn(inv);
        gui.onInventoryClick(event);
        verify(event, never()).setCancelled(true);
    }

    @Test
    @DisplayName("Inventory drags in the progress GUI are cancelled")
    void testDragCancelled() {
        Inventory inv = mock(Inventory.class);
        UUID uuid = player.getUniqueId();
        InventoryHolder holder = new DrillProgressGui.Holder(uuid);
        when(inv.getHolder()).thenReturn(holder);
        InventoryDragEvent event = mock(InventoryDragEvent.class);
        when(event.getInventory()).thenReturn(inv);
        gui.onInventoryDrag(event);
        verify(event).setCancelled(true);
    }
}
