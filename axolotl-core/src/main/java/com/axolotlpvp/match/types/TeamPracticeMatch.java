package com.axolotlpvp.match.types;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.bot.BotAIController;
import com.axolotlpvp.bot.BotDifficulty;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Party practice match: the party fights a coordinated group of Citizens practice bots.
 * Players are placed on team 0 and every bot joins team 1 so the normal team win
 * condition, friendly-fire guard, and spectator cleanup all keep working.
 */
public class TeamPracticeMatch extends Match {

    private static final int MIN_BOTS = 4;
    private static final int MAX_BOTS = 5;

    private final List<UUID> partyUuids = new ArrayList<>();
    private final String difficulty;
    private final int botCount;

    private final List<NPC> bots = new ArrayList<>();
    private final List<BotAIController> botControllers = new ArrayList<>();

    public TeamPracticeMatch(@NotNull AxolotlPvPPlugin plugin,
                             @NotNull ArenaInstance arena,
                             @NotNull Kit kit,
                             @NotNull List<Player> partyMembers,
                             @NotNull String difficulty) {
        super(plugin, arena, kit);
        this.difficulty = difficulty.toUpperCase();

        for (Player member : partyMembers) {
            addParticipant(member, 0);
            partyUuids.add(member.getUniqueId());
        }

        // Keep the odds stacked against the party: 4 bots for small teams, 5 for a full 4-player team.
        this.botCount = Math.min(MAX_BOTS, Math.max(MIN_BOTS, partyMembers.size() + 1));
    }

    @Override
    public void start() {
        super.start();

        if (!plugin.isCitizensAvailable()) {
            broadcast("<red>Practice bots are unavailable because Citizens is not installed.");
            return;
        }

        spawnBots();
    }

    private void spawnBots() {
        Location base = arena.getSpawnB();
        if (base == null || base.getWorld() == null) {
            broadcast("<red>Practice arena has no valid opponent spawn.");
            return;
        }

        for (int i = 0; i < botCount; i++) {
            NPC bot = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "PracticeBot_" + (i + 1));
            bot.setProtected(false);

            double angle = (Math.PI * 2.0 / botCount) * i;
            Location spawn = base.clone().add(Math.cos(angle) * 2.5, 0.0, Math.sin(angle) * 2.5);
            bot.spawn(spawn);

            if (bot.getEntity() instanceof Player botPlayer) {
                botPlayer.setGameMode(GameMode.SURVIVAL);
                kit.apply(botPlayer, null);
                addParticipant(botPlayer, 1);
                plugin.getMatchManager().registerParticipant(botPlayer.getUniqueId(), this);
                plugin.getMatchManager().registerParticipant(bot.getUniqueId(), this);
            }

            bots.add(bot);
        }
    }

    @Override
    protected void enterActive() {
        super.enterActive();

        BotDifficulty diff = BotDifficulty.fromString(difficulty);
        for (NPC bot : bots) {
            if (bot == null || !bot.isSpawned()) continue;
            BotAIController controller = new BotAIController(plugin, this, bot, partyUuids, diff);
            controller.start();
            botControllers.add(controller);
        }
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        if (winningTeamIndex == 0) {
            broadcast("<gradient:#FFAA00:#FFFF55><bold>PRACTICE WON!</bold></gradient> Your party defeated <gold>"
                    + botCount + "</gold> " + difficulty + " practice bots!");
        } else if (winningTeamIndex == 1) {
            broadcast("<gradient:#FF5555:#AA0000><bold>PRACTICE LOST!</bold></gradient> Your party was defeated by "
                    + botCount + " " + difficulty + " practice bots.");
        }
    }

    @Override
    public void cleanup() {
        super.cleanup();

        for (BotAIController controller : botControllers) {
            controller.stop();
        }
        botControllers.clear();

        for (NPC bot : bots) {
            if (bot.getEntity() != null) {
                plugin.getMatchManager().unregisterParticipant(bot.getEntity().getUniqueId());
            }
            plugin.getMatchManager().unregisterParticipant(bot.getUniqueId());
            bot.destroy();
        }
        bots.clear();
    }

    @NotNull
    public String getDifficulty() {
        return difficulty;
    }

    public int getBotCount() {
        return botCount;
    }
}
