package com.axolotlpvp.arena;

import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class ArenaWizardSelectionTest {

    @Test
    @DisplayName("Explicit wand corners take priority over a stale WorldEdit selection")
    void wandCornersWinOverWorldEditSelection() {
        World world = mock(World.class);
        ArenaBounds worldEdit = new ArenaBounds(0, 64, 0, 20, 80, 20);
        Location pos1 = new Location(world, 100, 70, 100);
        Location pos2 = new Location(world, 110, 75, 110);

        ArenaWizard.AreaSelection result = ArenaWizard.resolveAreaSelection(worldEdit, pos1, pos2, world);

        assertNotNull(result);
        assertTrue(result.fromWand());
        assertSame(pos1, result.min());
        assertSame(pos2, result.max());
    }

    @Test
    @DisplayName("WorldEdit selection is used when no wand corners were set")
    void worldEditSelectionUsedWithoutWandCorners() {
        World world = mock(World.class);
        ArenaBounds worldEdit = new ArenaBounds(0, 64, 0, 20, 80, 20);

        ArenaWizard.AreaSelection result = ArenaWizard.resolveAreaSelection(worldEdit, null, null, world);

        assertNotNull(result);
        assertFalse(result.fromWand());
        assertEquals(0, result.min().getBlockX());
        assertEquals(64, result.min().getBlockY());
        assertEquals(0, result.min().getBlockZ());
        assertEquals(20, result.max().getBlockX());
        assertEquals(80, result.max().getBlockY());
        assertEquals(20, result.max().getBlockZ());
    }

    @Test
    @DisplayName("Only one wand corner is ignored until both are set")
    void partialWandSelectionFallsBackToWorldEdit() {
        World world = mock(World.class);
        ArenaBounds worldEdit = new ArenaBounds(0, 64, 0, 20, 80, 20);
        Location pos1 = new Location(world, 100, 70, 100);

        ArenaWizard.AreaSelection result = ArenaWizard.resolveAreaSelection(worldEdit, pos1, null, world);
        assertNotNull(result);
        assertFalse(result.fromWand());

        assertNull(ArenaWizard.resolveAreaSelection(null, pos1, null, world));
    }
}
