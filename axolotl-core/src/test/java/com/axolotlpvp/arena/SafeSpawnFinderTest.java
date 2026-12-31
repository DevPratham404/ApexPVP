package com.axolotlpvp.arena;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SafeSpawnFinderTest {

    @Test
    @DisplayName("Safe target already on solid ground returns centered coordinates")
    void testDirectSafeSpawn() {
        World world = mock(World.class);
        Block ground = mock(Block.class);
        when(ground.getType()).thenReturn(Material.STONE);

        Block feet = mock(Block.class);
        when(feet.getType()).thenReturn(Material.AIR);
        when(feet.isPassable()).thenReturn(true);

        Block head = mock(Block.class);
        when(head.getType()).thenReturn(Material.AIR);
        when(head.isPassable()).thenReturn(true);

        when(world.getBlockAt(10, 63, 20)).thenReturn(ground);
        when(world.getBlockAt(10, 64, 20)).thenReturn(feet);
        when(world.getBlockAt(10, 65, 20)).thenReturn(head);

        Location raw = new Location(world, 10, 64, 20, 90f, 0f);
        Location safe = SafeSpawnFinder.resolveSafeSpawn(raw);

        assertEquals(10.5, safe.getX());
        assertEquals(64.0, safe.getY());
        assertEquals(20.5, safe.getZ());
        assertEquals(90f, safe.getYaw());
    }

    @Test
    @DisplayName("Target suspended above ground scans downwards and finds true floor")
    void testScanDownwardsToFloor() {
        World world = mock(World.class);

        // Ground is 3 blocks down at Y=60 (ground at 59)
        Block floor = mock(Block.class);
        when(floor.getType()).thenReturn(Material.GRASS_BLOCK);

        Block feet = mock(Block.class);
        when(feet.getType()).thenReturn(Material.AIR);
        when(feet.isPassable()).thenReturn(true);

        Block head = mock(Block.class);
        when(head.getType()).thenReturn(Material.AIR);
        when(head.isPassable()).thenReturn(true);

        when(world.getBlockAt(5, 59, 5)).thenReturn(floor);
        when(world.getBlockAt(5, 60, 5)).thenReturn(feet);
        when(world.getBlockAt(5, 61, 5)).thenReturn(head);

        // Air above
        Block air = mock(Block.class);
        when(air.getType()).thenReturn(Material.AIR);
        when(air.isPassable()).thenReturn(true);
        for (int y = 62; y <= 65; y++) {
            when(world.getBlockAt(5, y, 5)).thenReturn(air);
        }

        Location suspended = new Location(world, 5, 64, 5);
        Location safe = SafeSpawnFinder.resolveSafeSpawn(suspended);

        assertEquals(5.5, safe.getX());
        assertEquals(60.0, safe.getY(), "Must snap down to true floor surface at Y=60");
        assertEquals(5.5, safe.getZ());
    }

    @Test
    @DisplayName("Null or empty world cleanly falls back to centered location without error")
    void testNullWorldFallback() {
        Location noWorld = new Location(null, 15, 64, 25);
        Location resolved = SafeSpawnFinder.resolveSafeSpawn(noWorld);
        assertEquals(15.0, resolved.getX());

        World mockWorld = mock(World.class);
        Location mockLoc = new Location(mockWorld, 15, 64, 25);
        Location resolvedMock = SafeSpawnFinder.resolveSafeSpawn(mockLoc);
        assertEquals(15.5, resolvedMock.getX());
        assertEquals(25.5, resolvedMock.getZ());
    }

    @Test
    @DisplayName("Unsafe target searches beyond the old 8-block ring to find real floor")
    void testWideSearchFindsFloor() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        Block air = mock(Block.class);
        when(air.getType()).thenReturn(Material.AIR);
        when(air.isPassable()).thenReturn(true);
        Block floor = mock(Block.class);
        when(floor.getType()).thenReturn(Material.STONE);
        // Only one safe column at x=20, 10 blocks away from the requested x=10 column.
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(air);
        when(world.getBlockAt(20, 63, 10)).thenReturn(floor);

        Location resolved = SafeSpawnFinder.resolveSafeSpawn(new Location(world, 10, 64, 10));

        assertEquals(20.5, resolved.getX(), 0.001);
        assertEquals(64.0, resolved.getY(), 0.001);
        assertEquals(10.5, resolved.getZ(), 0.001);
    }

    @Test
    @DisplayName("Distinct FFA targets that snap to the same column get separate safe spots")
    void testDistinctSafeSpawnsAvoidSameColumn() {
        World world = mock(World.class);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        Block air = mock(Block.class);
        when(air.getType()).thenReturn(Material.AIR);
        when(air.isPassable()).thenReturn(true);
        Block floor = mock(Block.class);
        when(floor.getType()).thenReturn(Material.STONE);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(air);
        for (int x = 9; x <= 12; x++) {
            for (int z = 9; z <= 12; z++) {
                when(world.getBlockAt(x, 63, z)).thenReturn(floor);
            }
        }

        var resolved = SafeSpawnFinder.resolveDistinctSafeSpawns(
                java.util.List.of(new Location(world, 10.1, 64, 10.1),
                        new Location(world, 10.4, 64, 10.4)), null);

        assertEquals(2, resolved.size());
        assertNotEquals(resolved.get(0).getBlockX() + ":" + resolved.get(0).getBlockZ(),
                resolved.get(1).getBlockX() + ":" + resolved.get(1).getBlockZ());
        for (Location loc : resolved) {
            assertEquals(64.0, loc.getY(), 0.001);
        }
    }
}
