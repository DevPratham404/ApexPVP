package com.apexpvp.match.types;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.arena.ArenaInstance;
import com.apexpvp.arena.ArenaState;
import com.apexpvp.kit.Kit;
import com.apexpvp.match.Match;
import com.apexpvp.match.MatchParticipant;
import com.apexpvp.practice.BotFightMode;
import com.apexpvp.training.bot.BotTierProfile;
import com.apexpvp.training.bot.OnnxBotController;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Solo-player-with-optional-ally-bots versus enemy-bot practice match.
 * Every bot receives only opposing-team UUIDs, so it can never select a
 * teammate as a target. Normal Match team elimination logic ends the match.
 */
public class TeamBotMatch extends Match {

    private final BotFightMode mode;
    private final BotTierProfile tierProfile;

    private final List<NPC> bots = new ArrayList<>();
    private final Map<NPC, Integer> botTeams = new LinkedHashMap<>();
    private final List<OnnxBotController> controllers = new ArrayList<>();

    public TeamBotMatch(@NotNull ApexPvPPlugin plugin,
                        @NotNull ArenaInstance arena,
                        @NotNull Kit kit,
                        @NotNull Player player,
                        @NotNull BotFightMode mode,
                        @NotNull BotTierProfile tierProfile) {
        super(plugin, arena, kit);
        this.mode = mode;
        this.tierProfile = tierProfile;
        addParticipant(player, 0);
    }

    @Override
    public void start() {
        super.start();
        if (arena.getState() != ArenaState.IN_USE) {
            return;
        }
        if (!plugin.isCitizensAvailable()) {
            broadcast("<red>Practice bots are unavailable because Citizens is not installed.");
            return;
        }
        spawnTeam(0, mode.allyBots(), "AllyBot");
        spawnTeam(1, mode.enemyBots(), "EnemyBot");
    }

    private void spawnTeam(int teamIndex, int count, String prefix) {
        if (count <= 0) {
            return;
        }
        Location base = arena.getTeamSpawn(teamIndex);
        for (int i = 0; i < count; i++) {
            Location spawn = offsetSpawn(base, i, count);
            NPC bot = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, prefix + "_" + tierProfile.id() + "_" + (i + 1));
            bot.setProtected(false);
            bot.spawn(spawn);
            if (bot.getEntity() instanceof Player botPlayer) {
                botPlayer.setGameMode(GameMode.SURVIVAL);
                kit.apply(botPlayer, null);
                addParticipant(botPlayer, teamIndex);
                plugin.getMatchManager().registerParticipant(botPlayer.getUniqueId(), this);
                plugin.getMatchManager().registerParticipant(bot.getUniqueId(), this);
            }
            bots.add(bot);
            botTeams.put(bot, teamIndex);
        }
    }

    private static Location offsetSpawn(Location base, int index, int count) {
        Location loc = base.clone();
        if (count <= 1) {
            return loc;
        }
        // Spread teammates along a line perpendicular to the spawn yaw.
        double offset = (index - (count - 1) / 2.0) * 1.8;
        double yawRad = Math.toRadians(loc.getYaw() + 90.0);
        loc.add(offset * Math.cos(yawRad), 0.0, offset * Math.sin(yawRad));
        return loc;
    }

    @Override
    protected void enterActive() {
        super.enterActive();
        List<MatchParticipant> participants = getParticipants();
        for (NPC bot : bots) {
            if (bot == null || !bot.isSpawned()) {
                continue;
            }
            int team = botTeams.getOrDefault(bot, 1);
            List<UUID> targets = resolveTargetUuids(participants, team);
            if (targets.isEmpty()) {
                continue;
            }
            OnnxBotController controller = new OnnxBotController(plugin, this, bot, targets, tierProfile);
            controller.start();
            controllers.add(controller);
        }
    }

    /**
     * Pure target filter used by every bot controller: only participants on a
     * different team are ever eligible targets.
     */
    @NotNull
    public static List<UUID> resolveTargetUuids(@NotNull Collection<MatchParticipant> participants, int ownTeam) {
        List<UUID> targets = new ArrayList<>();
        for (MatchParticipant participant : participants) {
            if (participant == null || participant.getUuid() == null) {
                continue;
            }
            if (participant.getTeamIndex() != ownTeam) {
                targets.add(participant.getUuid());
            }
        }
        return targets;
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        if (winningTeamIndex == 0) {
            broadcast("<gradient:#00FFAA:#FFFF55><bold>PRACTICE WON!</bold></gradient> Your team defeated "
                    + mode.enemyBots() + " " + tierProfile.id() + " practice bots!");
        } else if (winningTeamIndex == 1) {
            broadcast("<gradient:#FF5555:#AA0000><bold>PRACTICE LOST!</bold></gradient> Your team was defeated by "
                    + mode.enemyBots() + " " + tierProfile.id() + " practice bots.");
        } else {
            broadcast("<gray>Team practice ended in a draw.");
        }
    }

    @Override
    public void cleanup() {
        super.cleanup();

        for (OnnxBotController controller : controllers) {
            try {
                controller.stop();
            } catch (Throwable ignored) {
            }
        }
        controllers.clear();

        for (NPC bot : bots) {
            try {
                if (bot.getEntity() != null) {
                    plugin.getMatchManager().unregisterParticipant(bot.getEntity().getUniqueId());
                }
                plugin.getMatchManager().unregisterParticipant(bot.getUniqueId());
                bot.destroy();
            } catch (Throwable ignored) {
            }
        }
        bots.clear();
        botTeams.clear();
    }

    @NotNull public BotFightMode getMode() { return mode; }
    @NotNull public BotTierProfile getTierProfile() { return tierProfile; }
    public int getEnemyBotCount() { return mode.enemyBots(); }
    public int getAllyBotCount() { return mode.allyBots(); }
}
