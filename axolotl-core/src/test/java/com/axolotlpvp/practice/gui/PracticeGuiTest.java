package com.axolotlpvp.practice.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.practice.BotFightMode;
import com.axolotlpvp.practice.PracticeManager;
import com.axolotlpvp.practice.drills.DrillRegistry;
import com.axolotlpvp.training.bot.BotTierProfile;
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

@DisplayName("Standalone Practice GUI click routing & cancellation")
class PracticeGuiTest {

    private AxolotlPvPPlugin plugin;
    private PracticeManager manager;
    private PracticeGui gui;
    private Player player;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        manager = mock(PracticeManager.class);
        when(plugin.getPracticeManager()).thenReturn(manager);
        gui = new PracticeGui(plugin);
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Driller");
    }

    private InventoryClickEvent click(InventoryHolder holder, int rawSlot, int size) {
        Inventory inv = mock(Inventory.class);
        when(inv.getHolder()).thenReturn(holder);
        when(inv.getSize()).thenReturn(size);
        InventoryClickEvent event = mock(InventoryClickEvent.class);
        when(event.getInventory()).thenReturn(inv);
        when(event.getWhoClicked()).thenReturn(player);
        when(event.getRawSlot()).thenReturn(rawSlot);
        gui.onInventoryClick(event);
        verify(event, atLeastOnce()).setCancelled(true);
        return event;
    }

    @Test
    @DisplayName("Main hub routes Bot Fights and Drills and cancels the click")
    void testMainHubRouting() {
        PracticeGui.MainHolder main = new PracticeGui.MainHolder();

        click(main, PracticeGui.MAIN_BOT_FIGHTS_SLOT, PracticeGui.MAIN_SIZE);
        verify(manager).openBotFights(player);

        click(main, PracticeGui.MAIN_DRILLS_SLOT, PracticeGui.MAIN_SIZE);
        verify(manager).openDrills(player, 0, false);
    }

    @Test
    @DisplayName("Clicking the player's own inventory inside a practice view is still cancelled")
    void testRawSlotOutsideGuiCancelledAndIgnored() {
        PracticeGui.MainHolder main = new PracticeGui.MainHolder();
        click(main, 40, PracticeGui.MAIN_SIZE);
        verifyNoInteractions(manager);
    }

    @Test
    @DisplayName("Bot fight mode, kit, and tier routing launch the chosen mode")
    void testBotFightFlowRouting() {
        PracticeGui.BotFightsHolder modes = new PracticeGui.BotFightsHolder();
        click(modes, 12, PracticeGui.MAIN_SIZE);
        verify(manager).openKitSelect(player, BotFightMode.ONE_V_TWO);

        PracticeGui.KitSelectHolder kits = new PracticeGui.KitSelectHolder(BotFightMode.ONE_V_TWO);
        kits.kitSlots().put(10, "mace");
        click(kits, 10, PracticeGui.KIT_SIZE);
        verify(manager).openTierSelect(player, BotFightMode.ONE_V_TWO, "mace");

        PracticeGui.TierSelectHolder tiers = new PracticeGui.TierSelectHolder(BotFightMode.ONE_V_TWO, "mace");
        click(tiers, 10, PracticeGui.MAIN_SIZE);
        verify(player).closeInventory();
        verify(manager).startBotFight(player, BotFightMode.ONE_V_TWO, "mace", BotTierProfile.LT5);

        click(tiers, 15, PracticeGui.MAIN_SIZE);
        verify(manager).startBotFight(player, BotFightMode.ONE_V_TWO, "mace", BotTierProfile.HT1);
    }

    @Test
    @DisplayName("Kit browser tabs, page tabs, nav, back and close route correctly")
    void testKitSelectionTabsAndRouting() {
        com.axolotlpvp.ui.gui.KitMenuLayout.Category classic = com.axolotlpvp.ui.gui.KitMenuLayout.Category.CLASSIC;
        PracticeGui.KitSelectHolder kits = new PracticeGui.KitSelectHolder(BotFightMode.SOLO, classic, 0, 1);
        String[] expected = {"nodebuff", "crystal", "mace", "spear", "smp", "sword"};
        for (int i = 0; i < expected.length; i++) {
            int slot = com.axolotlpvp.ui.gui.KitMenuLayout.DISPLAY_SLOTS[i];
            kits.kitSlots().put(slot, expected[i]);
            click(kits, slot, PracticeGui.KIT_SIZE);
            verify(manager).openTierSelect(player, BotFightMode.SOLO, expected[i]);
        }

        // Back button returns to bot fight modes; close button closes the menu.
        click(kits, PracticeGui.KIT_BACK_SLOT, PracticeGui.KIT_SIZE);
        verify(manager).openBotFights(player);
        click(kits, PracticeGui.KIT_CLOSE_SLOT, PracticeGui.KIT_SIZE);
        verify(player).closeInventory();

        // Top-row category tab opens that category on its first page.
        kits.categoryTabs().put(3, com.axolotlpvp.ui.gui.KitMenuLayout.Category.CRYSTAL_ARCHERY);
        click(kits, 3, PracticeGui.KIT_SIZE);
        verify(manager).openKitSelect(player, BotFightMode.SOLO,
                com.axolotlpvp.ui.gui.KitMenuLayout.Category.CRYSTAL_ARCHERY, 0);

        // Multi-page category: page tab, prev arrow and next arrow all stay in category.
        PracticeGui.KitSelectHolder paged = new PracticeGui.KitSelectHolder(BotFightMode.SOLO,
                com.axolotlpvp.ui.gui.KitMenuLayout.Category.MACE_SPEAR, 1, 3);
        paged.pageTabs().put(6, 2);
        click(paged, 6, PracticeGui.KIT_SIZE);
        verify(manager).openKitSelect(player, BotFightMode.SOLO,
                com.axolotlpvp.ui.gui.KitMenuLayout.Category.MACE_SPEAR, 2);
        click(paged, com.axolotlpvp.ui.gui.KitMenuLayout.SLOT_PREV, PracticeGui.KIT_SIZE);
        verify(manager).openKitSelect(player, BotFightMode.SOLO,
                com.axolotlpvp.ui.gui.KitMenuLayout.Category.MACE_SPEAR, 0);
        click(paged, com.axolotlpvp.ui.gui.KitMenuLayout.SLOT_NEXT, PracticeGui.KIT_SIZE);
        // Page tab already routed to page 2 earlier, so NEXT reaching page 2 is the second call.
        verify(manager, times(2)).openKitSelect(player, BotFightMode.SOLO,
                com.axolotlpvp.ui.gui.KitMenuLayout.Category.MACE_SPEAR, 2);
    }

    @Test
    @DisplayName("Drill tabs, hard toggle, back, and drill launch route correctly")
    void testDrillMenuRouting() {
        PracticeGui.DrillsHolder holder = new PracticeGui.DrillsHolder(0, false);
        String firstDrill = DrillRegistry.byCategory(com.axolotlpvp.practice.drills.DrillCategory.MACE).get(0).id();
        holder.drillSlots().put(PracticeGui.DRILL_FIRST_SLOT, firstDrill);

        click(holder, 2, PracticeGui.DRILL_SIZE);
        verify(manager).openDrills(player, 2, false);

        click(holder, PracticeGui.DRILL_HARD_SLOT, PracticeGui.DRILL_SIZE);
        verify(manager).openDrills(player, 0, true);

        click(holder, PracticeGui.DRILL_BACK_SLOT, PracticeGui.DRILL_SIZE);
        verify(manager).openHub(player);

        click(holder, PracticeGui.DRILL_FIRST_SLOT, PracticeGui.DRILL_SIZE);
        verify(player).closeInventory();
        verify(manager).startDrill(eq(player), argThat(d -> d.id().equals(firstDrill)), eq(false));
    }

    @Test
    @DisplayName("Inventory drags in practice GUIs are cancelled")
    void testDragCancelled() {
        Inventory inv = mock(Inventory.class);
        when(inv.getHolder()).thenReturn(new PracticeGui.DrillsHolder(1, true));
        InventoryDragEvent event = mock(InventoryDragEvent.class);
        when(event.getInventory()).thenReturn(inv);
        gui.onInventoryDrag(event);
        verify(event).setCancelled(true);

        Inventory other = mock(Inventory.class);
        when(other.getHolder()).thenReturn(mock(InventoryHolder.class));
        InventoryDragEvent otherEvent = mock(InventoryDragEvent.class);
        when(otherEvent.getInventory()).thenReturn(other);
        gui.onInventoryDrag(otherEvent);
        verify(otherEvent, never()).setCancelled(true);
    }
}
