package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.training.ObservationExtractor;
import com.axolotlpvp.training.bot.modules.CrystalCombatModule;
import com.axolotlpvp.training.bot.modules.MaceCombatModule;
import com.axolotlpvp.training.bot.modules.SpearTridentCombatModule;
import com.axolotlpvp.training.bot.modules.SurvivalHealModule;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

/**
 * Live tick driver for the Behavior Cloning / kit-aware hybrid bots.
 *
 * <p>Every tick captures the exact 58-value observation through
 * {@link ObservationExtractor}, asks {@link OnnxBotModelManager} for a decoded
 * {@link BotAction} when a model is available, then lets
 * {@link HybridCombatRuntime} combine the ONNX strafing/jumping with the Java
 * baseline and kit-specific {@link KitCombatModule}s. When no model exists the
 * runtime still drives the bot with a neutral action, so Java-only kits (for
 * example {@code spear}) keep working.</p>
 */
public final class OnnxBotController implements Runnable {

    private static final int DEBUG_EVERY_TICKS = 10;
    /** Diagnostics: enable with -Daxolotlpvp.bot.debug=true or AXOLOTLPVP_BOT_DEBUG=true. */
    private static final boolean DEBUG_DECISIONS = Boolean.parseBoolean(
            System.getProperty("axolotlpvp.bot.debug",
                    System.getenv().getOrDefault("AXOLOTLPVP_BOT_DEBUG", "false")));

    private static final BotAction NEUTRAL_ACTION = new BotAction(
            0f, 0f, 0f, 0f, 0f, 0f, 0f,
            false, false, false, false, false, false, false,
            0, 0, 0, 0, 0, 0);

    private final AxolotlPvPPlugin plugin;
    private final Match match;
    private final NPC npc;
    private final List<UUID> targetUuids;
    private final BotTierProfile tierProfile;

    private final Random random = new Random();
    private final ObservationExtractor extractor = new ObservationExtractor();
    private final float[][] observationHistory;
    private int historyWriteIndex;
    private int ticksObserved;
    private final HybridCombatRuntime runtime;

    private BukkitTask task;
    private volatile boolean stopped;
    private volatile boolean paused;
    private long tickCounter;
    private String lastLoggedModule = "";

    public OnnxBotController(@NotNull AxolotlPvPPlugin plugin,
                             @NotNull Match match,
                             @NotNull NPC npc,
                             @NotNull Player targetPlayer,
                             @NotNull BotTierProfile tierProfile) {
        this(plugin, match, npc, List.of(targetPlayer.getUniqueId()), tierProfile);
    }

    /**
     * Team-friendly constructor: every tick the bot picks the nearest living
     * online target from {@code targetUuids}.
     */
    public OnnxBotController(@NotNull AxolotlPvPPlugin plugin,
                             @NotNull Match match,
                             @NotNull NPC npc,
                             @NotNull Collection<UUID> targetUuids,
                             @NotNull BotTierProfile tierProfile) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.match = Objects.requireNonNull(match, "match cannot be null");
        this.npc = Objects.requireNonNull(npc, "npc cannot be null");
        this.targetUuids = new ArrayList<>(Objects.requireNonNull(targetUuids, "targetUuids cannot be null"));
        this.tierProfile = Objects.requireNonNull(tierProfile, "tierProfile cannot be null");
        int capacity = Math.max(1, tierProfile.reactionDelayTicks() + 1);
        this.observationHistory = new float[capacity][ObservationExtractor.OBSERVATION_COUNT];
        float swayPhase = random.nextFloat() * (float) (Math.PI * 2.0);

        SurvivalHealModule survival = new SurvivalHealModule();
        KitCombatModuleSelector selector = new KitCombatModuleSelector(List.of(
                new MaceCombatModule(),
                new CrystalCombatModule(),
                new SpearTridentCombatModule(),
                survival));
        KitCombatModule primary = selector.select(match.getKit().getCapabilities());
        this.runtime = new HybridCombatRuntime(
                plugin, match, tierProfile, random, primary, survival, swayPhase);
    }

    public void start() {
        if (task != null) {
            return;
        }
        stopped = false;
        lastLoggedModule = "";
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this, 1L, 1L);
    }

    /** Temporarily yields this bot's tick task (used when server TPS is low). */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean isPaused() {
        return paused;
    }

    /** Number of completed skill episodes from this controller's runtime. */
    public long episodesRecorded() {
        return runtime.episodesRecorded();
    }

    public void stop() {
        stopped = true;
        paused = false;
        lastLoggedModule = "";
        if (task != null) {
            task.cancel();
            task = null;
        }
        runtime.shutdown();
        if (npc != null && npc.isSpawned() && npc.getEntity() instanceof Player bot) {
            try {
                bot.setSprinting(false);
                bot.setSneaking(false);
                if (bot.hasActiveItem()) {
                    bot.clearActiveItem();
                }
                Vector velocity = bot.getVelocity();
                bot.setVelocity(new Vector(0.0, velocity.getY(), 0.0));
            } catch (Throwable ignored) {
            }
        }
    }

    @NotNull
    public BotTierProfile getTierProfile() {
        return tierProfile;
    }

    @Override
    public void run() {
        if (stopped || paused || match.getState() != MatchState.ACTIVE || npc == null || !npc.isSpawned()) {
            return;
        }
        if (!(npc.getEntity() instanceof Player bot) || !bot.isValid() || bot.isDead()) {
            return;
        }
        Player target = resolveTarget(bot);
        if (target == null || !target.isValid() || target.isDead()
                || target.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || bot.getWorld() != target.getWorld()) {
            return;
        }

        tickCounter++;
        try {
            runtime.beforeObservation(tickCounter, bot);

            // 1. Observation (exact recorder extraction, including radar gating).
            float[] currentObs = extractor.extract(bot, target, match.getKit(), match.getArena());
            float[] modelInput = bufferObservation(currentObs);

            // 2. Inference (optional: missing models/inference failures still run
            //    the Java baseline and kit modules with a neutral ONNX action).
            BotPrediction prediction = null;
            OnnxBotModelManager manager = plugin.getBotModelManager();
            if (manager != null) {
                prediction = manager.predictDetailed(
                        match.getKit().getId(), tierProfile.id(), modelInput, tierProfile, random);
            }
            BotAction action = prediction != null ? prediction.action() : null;

            // 3. Execution.
            double yawBefore = bot.getLocation().getYaw();
            double pitchBefore = bot.getLocation().getPitch();
            runtime.tick(bot, target, currentObs, modelInput, action, prediction);
            String moduleTag = runtime.debugModule();
            boolean moduleChanged = !moduleTag.equals(lastLoggedModule);
            if (DEBUG_DECISIONS && (tickCounter % DEBUG_EVERY_TICKS == 0 || moduleChanged)) {
                logDecision(bot, target, currentObs, prediction, action, yawBefore, pitchBefore);
                lastLoggedModule = moduleTag;
            }
        } catch (Throwable t) {
            if (tickCounter % 100 == 1) {
                plugin.getLogger().warning("ONNX bot action error (" + tierProfile.id() + "): " + t);
            }
        }
    }

    // ------------------------------------------------------------------
    // Observation / reaction delay buffer
    // ------------------------------------------------------------------

    private float[] bufferObservation(float[] observation) {
        int capacity = observationHistory.length;
        System.arraycopy(observation, 0, observationHistory[historyWriteIndex], 0,
                ObservationExtractor.OBSERVATION_COUNT);
        int effectiveDelay = Math.min(
                tierProfile.reactionDelayTicks(), Math.min(ticksObserved, capacity - 1));
        int readIndex = (historyWriteIndex - effectiveDelay + capacity) % capacity;
        ticksObserved++;
        historyWriteIndex = (historyWriteIndex + 1) % capacity;
        return observationHistory[readIndex];
    }

    /**
     * Resolves the nearest living target, including Citizens player NPCs that
     * are real Player entities but are not always present in Bukkit's online
     * player map.
     */
    @Nullable
    private Player resolveTarget(@NotNull Player bot) {
        Player nearest = null;
        double bestDistance = Double.MAX_VALUE;
        UUID botUuid = bot.getUniqueId();
        for (UUID uuid : targetUuids) {
            if (uuid == null || uuid.equals(botUuid)) {
                continue;
            }
            Player candidate = Bukkit.getPlayer(uuid);
            if (candidate == null) {
                // Citizens player NPCs are real Player entities but are not
                // always present in Bukkit's online-player lookup.
                if (Bukkit.getEntity(uuid) instanceof Player npcPlayer) {
                    candidate = npcPlayer;
                }
            }
            if (candidate == null || !candidate.isValid() || candidate.isDead()
                    || candidate.getWorld() != bot.getWorld()
                    || candidate.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                continue;
            }
            double distance = candidate.getLocation().distanceSquared(bot.getLocation());
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = candidate;
            }
        }
        return nearest;
    }

    // ------------------------------------------------------------------
    // Diagnostics
    // ------------------------------------------------------------------

    private void logDecision(@NotNull Player bot,
                             @NotNull Player target,
                             @NotNull float[] obs,
                             @Nullable BotPrediction prediction,
                             @Nullable BotAction action,
                             double yawBefore,
                             double pitchBefore) {
        try {
            BotAction logged = action != null ? action : NEUTRAL_ACTION;
            double dist = bot.getLocation().distance(target.getLocation());
            Location after = bot.getLocation();
            String modelTag = prediction == null ? "none" : "onnx";
            float temperature = prediction != null ? prediction.temperature() : -1.0f;
            float[] forwardProb = prediction != null ? prediction.forwardProbabilities() : new float[0];
            float[] strafeProb = prediction != null ? prediction.strafeProbabilities() : new float[0];
            float[] hotbarProb = prediction != null ? prediction.hotbarProbabilities() : new float[0];
            float attackProb = prediction != null ? prediction.attackProbability() : 0.0f;
            plugin.getLogger().info(String.format(Locale.ROOT,
                    "BOTDBG tier=%s mod=%s tick=%d model=%s modelT=%.2f "
                            + "dist=%.2f targetYawDelta=%.1f selfYaw=%.1f->%.1f selfPitch=%.1f->%.1f "
                            + "outDeltaYaw=%.3f outDeltaPitch=%.3f "
                            + "fwdP=[%s] fwdChosen=%d fwdArgmax=%d "
                            + "strafeP=[%s] strafeChosen=%d strafeArgmax=%d "
                            + "slotP=[%s] slotChosen=%d slotArgmax=%d hotbar={%s} "
                            + "atkP=%.3f atkThresh=%.2f atkChosen=%s cooldown=%.3f guard=%s "
                            + "obs[dx=%.2f dy=%.2f dz=%.2f targetYawDelta=%.1f selfYaw=%.1f selfPitch=%.1f "
                            + "selfHp=%.1f enemyHp=%.1f enemyGround=%.0f attackCooldown=%.2f enemyVisible=%.0f] "
                            + "jump=%s sprint=%s sneak=%s useItem=%s attacks=%d/%d actions={%s} %s",
                    tierProfile.id(), runtime.debugModule(), tickCounter, modelTag, temperature,
                    dist,
                    obs[HybridCombatRuntime.OBS_TARGET_YAW_DELTA], yawBefore, after.getYaw(),
                    pitchBefore, after.getPitch(),
                    logged.outDeltaYaw(), logged.outDeltaPitch(),
                    probs(forwardProb), logged.forward(), argmax(forwardProb),
                    probs(strafeProb), logged.strafe(), argmax(strafeProb),
                    probs(hotbarProb), logged.hotbarSlot(), argmax(hotbarProb),
                    runtime.lastHotbarDebug(),
                    attackProb, BotAction.ATTACK_SIGMOID_THRESHOLD,
                    logged.attack(), bot.getAttackCooldown(), runtime.lastAttackGuard(),
                    (double) obs[HybridCombatRuntime.OBS_DX], (double) obs[HybridCombatRuntime.OBS_DY],
                    (double) obs[HybridCombatRuntime.OBS_DZ],
                    obs[HybridCombatRuntime.OBS_TARGET_YAW_DELTA],
                    obs[HybridCombatRuntime.OBS_SELF_YAW], obs[HybridCombatRuntime.OBS_SELF_PITCH],
                    obs[HybridCombatRuntime.OBS_SELF_HP], obs[HybridCombatRuntime.OBS_ENEMY_HP],
                    obs[HybridCombatRuntime.OBS_ENEMY_GROUND],
                    obs[HybridCombatRuntime.OBS_ATTACK_COOLDOWN],
                    obs[HybridCombatRuntime.OBS_ENEMY_VISIBLE],
                    logged.jump(), logged.sprint(), logged.sneak(), logged.useItemOrPlace(),
                    runtime.attackExecuted(), runtime.attackAttempts(), runtime.debugActions(),
                    runtime.lastSkillDebug()));
        } catch (Throwable ignored) {
        }
    }

    private static String probs(float[] values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.3f", values[i]));
        }
        return sb.toString();
    }

    private static int argmax(float[] values) {
        if (values.length == 0) {
            return 0;
        }
        int best = 0;
        for (int i = 1; i < values.length; i++) {
            if (values[i] > values[best]) {
                best = i;
            }
        }
        return best;
    }
}
