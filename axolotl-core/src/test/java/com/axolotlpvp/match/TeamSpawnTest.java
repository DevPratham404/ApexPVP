package com.axolotlpvp.match;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.arena.SafeSpawnFinder;
import com.axolotlpvp.kit.Kit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@DisplayName("Team spawn safety")
class TeamSpawnTest {

    private static final int ORIGIN_X = 1000;

    private World world;
    private ArenaInstance arena;
    private AxolotlPvPPlugin plugin;
    private Kit kit;

    @BeforeEach
    void setUp() {
        world = mock(World.class);
        plugin = mock(AxolotlPvPPlugin.class);
        kit = mock(Kit.class);

        // Default platform: x in [996..1004], z in [-2..2], floor at y=63, feet/head air above.
        installTerrain((x, z) -> (x >= ORIGIN_X - 4 && x <= ORIGIN_X + 4 && z >= -2 && z <= 2));

        // Spawn A 4 blocks from one edge, so naive offsets can hit the wall/void.
        ArenaTemplate template = new ArenaTemplate(
                1, "team_test", "Team Test",
                new com.axolotlpvp.arena.ArenaBounds(-20, 0, -20, 20, 40, 20),
                new ArenaTemplate.SpawnPoint(4, 0, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(-10, 0, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, 10, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, -10, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 10, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, 0, 0f, 0f),
                true, true, true, true, true, true,
                0, 40, null, 0, true, true, true, List.of("all"), true, null,
                true, 300, 120, 60, 6.0, 2.0);

        arena = new ArenaInstance(template, 0, world, 64, false);
    }

    private void installTerrain(BiFunction<Integer, Integer, Boolean> hasFloor) {
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(invocation -> {
            int x = invocation.getArgument(0);
            int y = invocation.getArgument(1);
            int z = invocation.getArgument(2);
            if (y == 63) {
                return block(hasFloor.apply(x, z) ? Material.STONE : Material.AIR);
            }
            if (y == 64 || y == 65) {
                // Solid wall at the +X edge of the platform to verify wall avoidance.
                if (x == ORIGIN_X + 5 && z >= -2 && z <= 2) {
                    return block(Material.STONE);
                }
                return block(Material.AIR);
            }
            return block(Material.AIR);
        });
    }

    private static Block block(Material material) {
        Block b = mock(Block.class);
        when(b.getType()).thenReturn(material);
        when(b.isPassable()).thenAnswer(inv -> material == Material.AIR || material == Material.WATER);
        return b;
    }

    private List<Location> resolveSpawns(int count) {
        List<Player> players = new ArrayList<>();
        List<UUID> uuids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Player p = mock(Player.class);
            UUID uuid = UUID.fromString(String.format("00000000-0000-0000-0000-%012d", i + 1));
            uuids.add(uuid);
            when(p.getUniqueId()).thenReturn(uuid);
            when(p.getName()).thenReturn("Player" + i);
            players.add(p);
        }
        TestMatch match = new TestMatch(plugin, arena, kit);
        for (int i = 0; i < players.size(); i++) {
            match.addParticipant(players.get(i), 0);
        }
        List<Location> spawns = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            MatchParticipant part = match.getParticipant(uuids.get(i));
            Location loc = match.getSpawnForParticipant(part);
            assertNotNull(loc);
            spawns.add(loc);
        }
        return spawns;
    }

    @Test
    @DisplayName("Teammates spawn on distinct safe floor spots beside the configured spawn")
    void testTeamSpawnsAreSafeAndDistinct() {
        List<Location> spawns = resolveSpawns(4);

        Set<String> columns = new HashSet<>();
        for (Location loc : spawns) {
            assertEquals(64.0, loc.getY(), 0.001, "Teammates must stay on the spawn floor");
            assertTrue(loc.getX() >= ORIGIN_X - 4.5 && loc.getX() <= ORIGIN_X + 4.5,
                    "Spawn must remain inside the platform: " + loc);
            assertTrue(loc.getZ() >= -2.5 && loc.getZ() <= 2.5,
                    "Spawn must remain inside the platform: " + loc);
            assertTrue(SafeSpawnFinder.isSafeStanding(loc), "Spawn must have solid ground and headroom: " + loc);
            assertTrue(columns.add(loc.getBlockX() + ":" + loc.getBlockZ()),
                    "Teammates must not stack when safe adjacent spots exist: " + loc);
        }
    }

    @Test
    @DisplayName("Teammates are offset perpendicular to the spawn yaw, not forward/back")
    void testPerpendicularOffset() {
        // Spawn A at x=0 relative (world 1000.5), yaw=0 (facing +Z) -> teammates line up along X.
        ArenaTemplate template = new ArenaTemplate(
                1, "team_test", "Team Test",
                new com.axolotlpvp.arena.ArenaBounds(-20, 0, -20, 20, 40, 20),
                new ArenaTemplate.SpawnPoint(0, 0, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(-10, 0, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, 10, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, -10, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 10, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, 0, 0f, 0f),
                true, true, true, true, true, true,
                0, 40, null, 0, true, true, true, List.of("all"), true, null,
                true, 300, 120, 60, 6.0, 2.0);
        installTerrain((x, z) -> (x >= ORIGIN_X - 8 && x <= ORIGIN_X + 8 && z >= -2 && z <= 2));
        arena = new ArenaInstance(template, 0, world, 64, false);

        List<Location> spawns = resolveSpawns(4);

        for (Location loc : spawns) {
            assertEquals(0.5, loc.getZ(), 0.001, "Perpendicular teammates must keep the same Z, not move forward/back");
        }
        Set<Integer> xs = new HashSet<>();
        for (Location loc : spawns) xs.add(loc.getBlockX());
        assertEquals(4, xs.size(), "Four teammates need four distinct side-by-side X columns");
    }

    @Test
    @DisplayName("Spawn next to a wall/void never places a teammate in the wall or over air")
    void testSpawnNearWallAvoidsUnsafeOffsets() {
        List<Location> spawns = resolveSpawns(3);

        for (Location loc : spawns) {
            assertTrue(loc.getBlockX() <= ORIGIN_X + 4,
                    "Must not spawn in the wall / beyond the platform: " + loc);
            assertTrue(SafeSpawnFinder.isSafeStanding(loc),
                    "Must have solid ground and two clear blocks: " + loc);
            assertEquals(Material.AIR, world.getBlockAt(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()).getType());
        }
    }

    @Test
    @DisplayName("When no safe adjacent spot exists, extra teammates stack on the safe configured spawn")
    void testFallbackStacksOnSafeBase() {
        // Only one safe column at x=1000,z=0.
        installTerrain((x, z) -> x == ORIGIN_X && z == 0);
        ArenaTemplate template = new ArenaTemplate(
                1, "team_test", "Team Test",
                new com.axolotlpvp.arena.ArenaBounds(-20, 0, -20, 20, 40, 20),
                new ArenaTemplate.SpawnPoint(0, 0, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(-10, 0, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, 10, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, -10, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 10, 0, 0f, 0f),
                new ArenaTemplate.SpawnPoint(0, 0, 0, 0f, 0f),
                true, true, true, true, true, true,
                0, 40, null, 0, true, true, true, List.of("all"), true, null,
                true, 300, 120, 60, 6.0, 2.0);
        arena = new ArenaInstance(template, 0, world, 64, false);

        List<Location> spawns = resolveSpawns(3);

        for (Location loc : spawns) {
            assertEquals(ORIGIN_X + 0.5, loc.getX(), 0.001);
            assertEquals(64.0, loc.getY(), 0.001);
            assertEquals(0.5, loc.getZ(), 0.001);
            assertTrue(SafeSpawnFinder.isSafeStanding(loc));
        }
    }

    private static final class TestMatch extends Match {
        private TestMatch(AxolotlPvPPlugin plugin, ArenaInstance arena, Kit kit) {
            super(plugin, arena, kit);
        }

        @Override
        protected void processMatchResults(int winningTeamIndex) {
        }
    }
}
