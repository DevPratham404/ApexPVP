package com.apexpvp.match.types;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.arena.ArenaInstance;
import com.apexpvp.kit.Kit;
import com.apexpvp.match.Match;
import com.apexpvp.bot.BotDifficulty;
import com.apexpvp.training.bot.BotTierProfile;
import com.apexpvp.training.bot.OnnxBotController;
import com.apexpvp.training.bot.OnnxBotModelManager;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Single-player PvE practice match fighting a Citizens 2 combat NPC.
 */
public class BotMatch extends Match {

    private final UUID playerUuid;
    private final String difficulty;
    private final BotTierProfile tierProfile;
    private NPC practiceBot;
    private OnnxBotController onnxBot;

    public BotMatch(@NotNull ApexPvPPlugin plugin,
                    @NotNull ArenaInstance arena,
                    @NotNull Kit kit,
                    @NotNull Player player,
                    @NotNull String difficulty) {
        this(plugin, arena, kit, player, resolveTier(difficulty), difficulty);
    }

    public BotMatch(@NotNull ApexPvPPlugin plugin,
                    @NotNull ArenaInstance arena,
                    @NotNull Kit kit,
                    @NotNull Player player,
                    @NotNull BotTierProfile tierProfile) {
        this(plugin, arena, kit, player, tierProfile, tierProfile.id());
    }

    private BotMatch(@NotNull ApexPvPPlugin plugin,
                     @NotNull ArenaInstance arena,
                     @NotNull Kit kit,
                     @NotNull Player player,
                     @NotNull BotTierProfile tierProfile,
                     @NotNull String difficulty) {
        super(plugin, arena, kit);
        this.playerUuid = player.getUniqueId();
        this.tierProfile = tierProfile;
        this.difficulty = difficulty.toUpperCase();

        addParticipant(player, 0); // Player on Team 0
    }

    private static BotTierProfile resolveTier(@NotNull String raw) {
        BotTierProfile tier = BotTierProfile.fromStringNullable(raw);
        if (tier != null) {
            return tier;
        }
        return BotTierProfile.fromDifficulty(BotDifficulty.fromString(raw));
    }

    @Override
    public void start() {
        super.start();

        // Spawn Citizens Practice Bot on Team 1 (Spawn B)
        if (plugin.isCitizensAvailable()) {
            this.practiceBot = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "Bot_" + difficulty);
            practiceBot.setProtected(false); // Make bot vulnerable to player attacks!
            practiceBot.spawn(arena.getSpawnB());

            // Equip bot with Kit gear and register combat participant
            if (practiceBot.getEntity() instanceof Player botPlayer) {
                botPlayer.setGameMode(GameMode.SURVIVAL);
                kit.apply(botPlayer, null);
                addParticipant(botPlayer, 1);
                plugin.getMatchManager().registerParticipant(botPlayer.getUniqueId(), this);
                plugin.getMatchManager().registerParticipant(practiceBot.getUniqueId(), this);
            }
        }
    }

    @Override
    protected void enterActive() {
        super.enterActive();

        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null && practiceBot != null && practiceBot.isSpawned()) {
            OnnxBotModelManager modelManager = plugin.getBotModelManager();
            boolean modelReady = modelManager != null && modelManager.isRuntimeAvailable()
                    && modelManager.hasModel(kit.getId());
            String modelKey = modelReady
                    ? modelManager.resolveModelKey(kit.getId(), tierProfile.id()) : null;
            // Always use the hybrid controller: without a model the Java baseline
            // and kit modules run with a neutral ONNX action (e.g. mesh-less spear).
            this.onnxBot = new OnnxBotController(plugin, this, practiceBot, player, tierProfile);
            this.onnxBot.start();
            if (modelReady) {
                plugin.getLogger().info("Practice bot using Behavior Cloning ONNX model "
                        + modelKey + " + kit hybrid modules (tier " + tierProfile.id() + ")");
            } else {
                plugin.getLogger().info("Practice bot using Java-only Kit-Aware Hybrid fallback "
                        + "(no ONNX model for kit '" + kit.getId() + "', tier " + tierProfile.id() + ")");
            }
        }
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        if (winningTeamIndex == 0) {
            broadcast("<gradient:#00FFAA:#FFFF55><bold>PRACTICE WON!</bold></gradient> You defeated the <gold>" + difficulty + "</gold> practice bot!");
        } else {
            broadcast("<gradient:#FF5555:#AA0000><bold>PRACTICE LOST!</bold></gradient> You were defeated by the <gold>" + difficulty + "</gold> practice bot.");
        }
    }

    @Override
    public void cleanup() {
        super.cleanup();

        if (onnxBot != null) {
            onnxBot.stop();
            onnxBot = null;
        }

        // Destroy practice bot NPC safely
        if (practiceBot != null) {
            if (practiceBot.getEntity() != null) {
                plugin.getMatchManager().unregisterParticipant(practiceBot.getEntity().getUniqueId());
            }
            plugin.getMatchManager().unregisterParticipant(practiceBot.getUniqueId());
            practiceBot.destroy();
            practiceBot = null;
        }
    }

    @NotNull
    public String getDifficulty() {
        return difficulty;
    }

    public NPC getPracticeBot() {
        return practiceBot;
    }

    @NotNull
    public BotTierProfile getTierProfile() {
        return tierProfile;
    }
}
