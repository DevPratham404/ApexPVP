package com.axolotlpvp.practice;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.match.types.TeamBotMatch;
import com.axolotlpvp.training.bot.BotTierProfile;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("Team bot fight team composition and target filtering")
class TeamBotMatchTargetTest {

    private AxolotlPvPPlugin plugin;
    private ArenaInstance arena;
    private Kit kit;
    private Player player;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        arena = mock(ArenaInstance.class);
        kit = mock(Kit.class);
        when(kit.getId()).thenReturn("mace");
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Duellist");
    }

    @Test
    @DisplayName("Bots targeting filter excludes every teammate and keeps all enemies")
    void testTargetFilterExcludesTeammates() {
        UUID playerId = UUID.randomUUID();
        UUID allyId = UUID.randomUUID();
        UUID enemy1 = UUID.randomUUID();
        UUID enemy2 = UUID.randomUUID();
        List<MatchParticipant> participants = List.of(
                new MatchParticipant(playerId, "Player", 0),
                new MatchParticipant(allyId, "AllyBot", 0),
                new MatchParticipant(enemy1, "EnemyBot1", 1),
                new MatchParticipant(enemy2, "EnemyBot2", 1)
        );

        List<UUID> enemyBotTargets = TeamBotMatch.resolveTargetUuids(participants, 1);
        assertEquals(List.of(playerId, allyId), enemyBotTargets);
        assertFalse(enemyBotTargets.contains(enemy1));
        assertFalse(enemyBotTargets.contains(enemy2));

        List<UUID> allyBotTargets = TeamBotMatch.resolveTargetUuids(participants, 0);
        assertEquals(List.of(enemy1, enemy2), allyBotTargets);
        assertFalse(allyBotTargets.contains(playerId));
        assertFalse(allyBotTargets.contains(allyId));
    }

    @Test
    @DisplayName("Match modes declare the requested bot team sizes")
    void testModeSizes() {
        assertEquals(1, BotFightMode.SOLO.enemyBots());
        assertEquals(0, BotFightMode.SOLO.allyBots());

        assertEquals(2, BotFightMode.ONE_V_TWO.enemyBots());
        assertEquals(0, BotFightMode.ONE_V_TWO.allyBots());

        assertEquals(2, BotFightMode.TWO_V_TWO.enemyBots());
        assertEquals(1, BotFightMode.TWO_V_TWO.allyBots());

        assertEquals(3, BotFightMode.THREE_V_THREE.enemyBots());
        assertEquals(2, BotFightMode.THREE_V_THREE.allyBots());
    }

    @Test
    @DisplayName("TeamBotMatch places the player on team 0 and reports mode metadata")
    void testTeamMatchConstruction() {
        TeamBotMatch match = new TeamBotMatch(plugin, arena, kit, player, BotFightMode.THREE_V_THREE,
                BotTierProfile.HT1);
        MatchParticipant participant = match.getParticipant(player.getUniqueId());
        assertNotNull(participant);
        assertEquals(0, participant.getTeamIndex());
        assertEquals(BotFightMode.THREE_V_THREE, match.getMode());
        assertEquals(3, match.getEnemyBotCount());
        assertEquals(2, match.getAllyBotCount());
        assertEquals(BotTierProfile.HT1, match.getTierProfile());
    }
}
