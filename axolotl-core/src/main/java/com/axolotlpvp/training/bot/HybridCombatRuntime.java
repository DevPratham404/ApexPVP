package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.training.ObservationExtractor;
import com.axolotlpvp.training.bot.modules.SurvivalHealModule;
import com.axolotlpvp.training.bot.skills.BotContext;
import com.axolotlpvp.training.bot.skills.CombatSkill;
import com.axolotlpvp.training.bot.skills.CombatSkillId;
import com.axolotlpvp.training.bot.skills.SkillRegistry;
import com.axolotlpvp.training.bot.skills.SkillConditions;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.entity.WindCharge;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Shared per-tick executor for the kit-aware hybrid controller.
 *
 * <p>Combines the Java baseline (reaction-delayed target tracking, approach
 * movement, spacing, standard attacks and safety guards) with ONNX-driven
 * strafing/jumping and kit-specific {@link KitCombatModule} plans.</p>
 */
public final class HybridCombatRuntime {

    // Observation indices (mirrors RecorderSchema.OBSERVATION_COLUMNS).
    public static final int OBS_DX = 0;
    public static final int OBS_DY = 1;
    public static final int OBS_DZ = 2;
    public static final int OBS_TARGET_YAW_DELTA = 6;
    public static final int OBS_SELF_FALL = 8;
    public static final int OBS_ENEMY_FALL = 9;
    public static final int OBS_SELF_YAW = 13;
    public static final int OBS_SELF_PITCH = 14;
    public static final int OBS_SELF_HP = 15;
    public static final int OBS_ENEMY_HP = 16;
    public static final int OBS_ENEMY_GROUND = 18;
    public static final int OBS_ATTACK_COOLDOWN = 23;
    public static final int OBS_ENEMY_BLOCKING = 33;
    public static final int OBS_SELF_MAIN_ITEM = 45;
    public static final int OBS_ENEMY_MAIN_ITEM = 46;
    public static final int OBS_SELF_OFFHAND_ITEM = 47;
    public static final int OBS_SELF_IN_COBWEB_OR_LIQUID = 54;
    public static final int OBS_ENEMY_VISIBLE = 55;

    private static final double WALK_SPEED = 0.215;
    private static final double SPRINT_SPEED = 0.28;
    private static final double SNEAK_SPEED = 0.13;
    private static final double CONSUME_MOVE_SPEED = 0.075;
    private static final double JUMP_VELOCITY = 0.42;
    private static final double ATTACK_LOCATION_REACH = 3.0;
    private static final double ATTACK_EYE_REACH = 3.15;
    /** Small tolerance for floating-point distance comparisons at exact melee range. */
    private static final double ATTACK_REACH_EPSILON = 0.03;
    private static final double ATTACK_MIN_FACING_DOT = 0.55;
    private static final int MAX_CONSUME_FALLBACK_TICKS = 40;
    /** Minimum ticks between hotbar swaps unless the currently held slot is empty. */
    private static final int HOTBAR_MIN_SWAP_INTERVAL_TICKS = 7;
    private static final int AGGRESSIVE_PEARL_COOLDOWN_TICKS = 50;
    private static final int DEFENSIVE_PEARL_COOLDOWN_TICKS = 100;
    private static final int GAPPLE_REENTRY_COOLDOWN_TICKS = 40;
    private static final double RETREAT_HEAL_SAFE_HP = 16.0;
    private static final double MELEE_THREAT_RANGE = 4.0;
    private static final int MIN_PASSIVE_MELEE_NEUTRAL_TICKS = 10;
    private static final double MAX_EPISODE_WASTE_PENALTY = SkillEpisodeRecorder.MAX_WASTE_PENALTY;
    private static final double AGGRESSIVE_PEARL_SAFE_HP = 12.0;

    /** Exact pearl-throw intents logged as {@code reason=...} in BOTDBG. */
    public enum PearlIntent {
        FLASH_CRYSTAL("flash_crystal", true),
        FLASH_ANCHOR("flash_anchor", true),
        PEARL_MACE("pearl_mace", true),
        ESCAPE_LOW_HP("escape_low_hp", false),
        PEARL_CATCH("pearl_catch", false);

        public final String reason;
        public final boolean aggressive;

        PearlIntent(String reason, boolean aggressive) {
            this.reason = reason;
            this.aggressive = aggressive;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final Match match;
    private final BotTierProfile tier;
    private final Random random;
    private final KitCapabilities capabilities;
    @Nullable
    private final KitCombatModule primary;
    @Nullable
    private final SurvivalHealModule survival;
    private final float swayPhase;
    private final SkillSelector skillSelector;
    private final SkillEpisodeRecorder episodeRecorder;

    // Macro-action skill layer.
    @Nullable
    private CombatSkill activeSkill;
    private long activeSkillStartTick;
    private long nextSkillEvalTick;
    private long skillMinHoldUntilTick;
    private boolean[] activeValidMask = new boolean[CombatSkillId.ORDERED.length];
    private String activeSkillBucket = "";
    private String activeSkillFeatures = "";
    private double episodeDamageDealt;
    private double episodeDamageTaken;
    private double episodeShieldBreakBonus;
    private double episodeMaceSmashBonus;
    private double episodeHealBonus;
    private double episodeWastePenalty;
    private boolean episodeLandedSuccess;
    private final EnumMap<CombatSkillId, Long> skillCooldownUntilTick = new EnumMap<>(CombatSkillId.class);
    private boolean snapValid;
    private double prevTargetHp;
    private double prevBotHp;
    private boolean prevHoldingAxe;
    private boolean prevHoldingMace;
    private boolean prevTargetBlocking;
    private float prevFallDistance;
    private boolean prevBotGround;
    private long lastMaceSmashTick = -1000L;
    private String lastSkillDebug = "skill=NONE";
    private String currentSkillId = "";

    private long tickCounter;
    private long episodesRecorded;
    private Player bot;
    private Player target;
    private float[] currentObs = new float[ObservationExtractor.OBSERVATION_COUNT];
    private float[] delayedObs = new float[ObservationExtractor.OBSERVATION_COUNT];
    @Nullable
    private BotAction modelAction;
    @Nullable
    private BotPrediction prediction;

    // Per-tick plan.
    private boolean movementOverridden;
    private int plannedForward;
    private int plannedStrafe;
    private boolean plannedSprint;
    private boolean plannedJump;
    private boolean plannedSneak;
    private boolean forceJump;
    private boolean forceSprint;
    private boolean suppressAttack;
    private boolean moduleAttackQueued;
    private boolean emergencyOverride;
    private boolean retreating;
    private boolean healing;
    private boolean wasRetreating;
    private boolean wasHealing;
    private boolean hotbarLockedThisTick;
    private boolean moduleItemHandled;
    private boolean externalShieldHold;
    private boolean suppressShieldRaise;
    private boolean rotationLocked;
    private float lockedYaw;
    private float lockedPitch;
    @Nullable
    private Location aimPointOverride;
    private String moduleState = "IDLE";
    private String lastHotbarDebug = "";
    private String lastAttackGuard = "";
    private float lastFinalPitch;
    private boolean releaseActiveQueued;

    // Persistent state.
    private long lastHotbarSwapTick = Long.MIN_VALUE / 4;
    private long hotbarSwapCount;
    private long nextSTapTick;
    private long sTapUntilTick;
    private long placeCooldownUntilTick;
    private boolean offhandHadTotem;
    private boolean totemGuardActive;
    private ItemStack totemGuardOldOffHand;
    private int totemGuardTotemSourceSlot = -1;
    private long activeItemStartTick;
    private long healReentryUntilTick = Long.MIN_VALUE / 8;
    private long lastAggressivePearlTick = Long.MIN_VALUE / 8;
    private long lastDefensivePearlTick = Long.MIN_VALUE / 8;
    private boolean aggressivePearlNeedsDamage;
    private double lastAggressivePearlTargetHp;
    private String lastPearlReason = "none";
    private long lastWindChargeThrowTick = Long.MIN_VALUE / 8;
    private String lastWindChargeReason = "none";
    private long lastElytraEquipTick = Long.MIN_VALUE / 8;
    @Nullable
    private Material activeHealConsumeType;
    private boolean attackExecutedLastTick;
    private boolean attackExecutedPreviousTick;
    private long attackAttempts;
    private long attackExecuted;
    private long windChargeThrows;
    private long pearlsThrown;
    private long blocksPlaced;
    private long crystalsSpawned;
    private long anchorsCharged;
    private long cartsSpawned;
    private long detonations;
    private long activeReleases;

    public HybridCombatRuntime(@NotNull AxolotlPvPPlugin plugin,
                               @NotNull Match match,
                               @NotNull BotTierProfile tier,
                               @NotNull Random random,
                               @Nullable KitCombatModule primary,
                               @Nullable SurvivalHealModule survival,
                               float swayPhase) {
        this.plugin = plugin;
        this.match = match;
        this.tier = tier;
        this.random = random;
        this.capabilities = match.getKit().getCapabilities();
        this.primary = primary;
        this.survival = survival;
        this.swayPhase = swayPhase;
        java.nio.file.Path dataFolder = plugin.getDataFolder().toPath();
        this.skillSelector = new SkillSelector(match.getKit().getId(),
                dataFolder.resolve("models"), tier, random,
                message -> plugin.getLogger().warning(message));
        this.episodeRecorder = new SkillEpisodeRecorder(
                dataFolder.resolve("training_data").resolve("skill_episodes.csv"));
    }

    /** Flushes and closes skill-layer resources when the controller stops. */
    public void shutdown() {
        // Record the in-flight macro skill before closing the async writer so
        // /selfplay stop and plugin disable do not discard the final episode.
        try {
            if (activeSkill != null) {
                recordActiveEpisode();
                activeSkill = null;
                currentSkillId = "";
                snapValid = false;
                episodeHealBonus = 0.0;
            }
        } catch (Throwable ignored) {
        }
        try {
            skillSelector.close();
        } catch (Throwable ignored) {
        }
        try {
            episodeRecorder.close();
        } catch (Throwable ignored) {
        }
    }

    /** Number of completed skill episodes successfully enqueued for disk flush. */
    public long episodesRecorded() {
        return episodesRecorded;
    }

    // ------------------------------------------------------------------
    // Tick driver
    // ------------------------------------------------------------------

    /** Runs before observation extraction: recovery, totem and consume guards. */
    public void beforeObservation(long tickCounter, @NotNull Player bot) {
        this.tickCounter = tickCounter;
        this.bot = bot;
        recoverIfFallen(bot);
        updateTotemHazardGuard(bot);
        ensureTotemInOffHand(bot);
        guardActiveConsumable(bot);
        tickActiveItem(bot);
    }

    /** Executes one full hybrid tick after observation/model inference. */
    public void tick(@NotNull Player bot,
                     @NotNull Player target,
                     @NotNull float[] currentObs,
                     @NotNull float[] delayedObs,
                     @Nullable BotAction modelAction,
                     @Nullable BotPrediction prediction) {
        this.bot = bot;
        this.target = target;
        this.currentObs = currentObs;
        this.delayedObs = delayedObs;
        this.modelAction = modelAction;
        this.prediction = prediction;
        resetTickPlan();
        attackExecutedPreviousTick = attackExecutedLastTick;
        attackExecutedLastTick = false;
        updateTotemHazardGuard(bot);
        enforceChestplateGuard(bot);

        // Resolve the previous tick's damage against the pre-action snapshot
        // while the previous skill episode is still active.
        updateEpisodeFromPreviousTick(bot, target);
        capturePreActionSnapshot(bot, target);

        // Baseline aims at the reaction-delayed opponent chest (eyeY - 0.4).
        Location baselineAim = baselineAimPoint(bot);
        if (aimPointOverride == null) {
            aimPointOverride = baselineAim;
        }

        if (primary != null && primary == survival) {
            // Survival kit: the skill selector requests RETREAT_HEAL when
            // needed and the shared survival module performs the heal.
            boolean urgent = tickSkills(bot, target);
            emergencyOverride = urgent;
        } else {
            boolean urgent = survival != null && survival.tick(this);
            if (urgent) {
                emergencyOverride = true;
                // A survival overlay interrupt ends the active macro episode.
                if (activeSkill != null) {
                    finishActiveSkill(bot, target);
                    currentSkillId = "";
                }
            } else {
                tickSkills(bot, target);
            }
        }

        // Aim/rotation is resolved before throwable item use so projectiles use
        // the freshly computed orientation.
        applyFinalRotation(bot);
        if (releaseActiveQueued) {
            releaseActiveQueued = false;
            releaseActiveItem();
        }
        lastHotbarDebug = applyHotbar(bot);
        if (!hotbarLockedThisTick && !moduleItemHandled && !emergencyOverride) {
            applyModelItemUse(bot, target, modelAction);
        }
        applyFinalMovement(bot, target);
        lastAttackGuard = applyFinalAttack(bot, target);
        // Global chestplate protection: never remain in an Elytra outside an
        // active, committed ELYTRA_MACE glide.
        enforceChestplateGuard(bot);
    }

    private void resetTickPlan() {
        wasRetreating = retreating;
        wasHealing = healing;
        movementOverridden = false;
        plannedForward = 0;
        plannedStrafe = 0;
        plannedSprint = false;
        plannedJump = false;
        plannedSneak = false;
        forceJump = false;
        forceSprint = false;
        suppressAttack = false;
        moduleAttackQueued = false;
        emergencyOverride = false;
        retreating = false;
        healing = false;
        hotbarLockedThisTick = false;
        moduleItemHandled = false;
        externalShieldHold = false;
        suppressShieldRaise = false;
        rotationLocked = false;
        aimPointOverride = null;
        releaseActiveQueued = false;
        moduleState = "IDLE";
    }

    // ------------------------------------------------------------------
    // Module-facing planning API
    // ------------------------------------------------------------------

    @NotNull
    public Player bot() {
        return bot;
    }

    @NotNull
    public Player target() {
        return target;
    }

    @NotNull
    public BotTierProfile tier() {
        return tier;
    }

    @NotNull
    public Random random() {
        return random;
    }

    @NotNull
    public KitCapabilities capabilities() {
        return capabilities;
    }

    @NotNull
    public Match match() {
        return match;
    }

    public long tick() {
        return tickCounter;
    }

    public double distanceToTarget() {
        return bot.getLocation().distance(target.getLocation());
    }

    public boolean isTargetGrounded() {
        return target != null && target.isValid()
                && (target.isOnGround() || currentObs[OBS_ENEMY_GROUND] > 0.5f);
    }

    public boolean hasClearLineOfSight() {
        return target != null && target.isValid() && bot.hasLineOfSight(target);
    }

    public boolean hasPrimaryModule() {
        return primary != null && primary != survival;
    }

    public void setModuleState(@NotNull String state) {
        this.moduleState = state;
    }

    @NotNull
    public String getModuleState() {
        return moduleState;
    }

    /** Debug representation such as {@code MACE(WIND_LAUNCH_SMASH:LAUNCH)}. */
    @NotNull
    public String debugModule() {
        if (emergencyOverride && survival != null && primary != survival) {
            return "SURVIVAL(" + moduleState + ")";
        }
        if (primary != null) {
            String tag = activeSkill != null
                    ? activeSkill.id().name() + ":" + moduleState
                    : moduleState;
            return primary.id() + "(" + tag + ")";
        }
        if (emergencyOverride && survival != null) {
            return "SURVIVAL(" + moduleState + ")";
        }
        return "NONE";
    }

    @NotNull
    public String currentSkillId() {
        return currentSkillId;
    }

    @NotNull
    public String lastSkillDebug() {
        return lastSkillDebug;
    }

    @NotNull
    public float[] currentObservation() {
        return currentObs;
    }

    public long lastMaceSmashTick() {
        return lastMaceSmashTick;
    }

    public void setMovementOverride(int forward, int strafe,
                                    boolean sprint, boolean jump, boolean sneak) {
        movementOverridden = true;
        plannedForward = clampInt(forward, -1, 1);
        plannedStrafe = clampInt(strafe, -1, 1);
        plannedSprint = sprint;
        plannedJump = jump;
        plannedSneak = sneak;
    }

    public void requestJump() {
        forceJump = true;
    }

    public void requestSprint() {
        forceSprint = true;
    }

    public void queueAttack() {
        moduleAttackQueued = true;
    }

    /** True while {@code id} is serving its post-attempt/failure cooldown. */
    public boolean isSkillOnCooldown(@NotNull CombatSkillId id) {
        Long until = skillCooldownUntilTick.get(id);
        return until != null && tickCounter < until;
    }

    /** Masks {@code id} from selection for at least {@code ticks} ticks. */
    public void markSkillCooldown(@NotNull CombatSkillId id, int ticks) {
        long until = tickCounter + Math.max(1, ticks);
        Long previous = skillCooldownUntilTick.get(id);
        if (previous == null || until > previous) {
            skillCooldownUntilTick.put(id, until);
        }
    }

    public void suppressAttack() {
        suppressAttack = true;
    }

    public void markRetreating(boolean retreat, boolean healingNow) {
        this.retreating = retreat || healingNow;
        this.healing = healing || healingNow;
    }

    public void lockHotbar() {
        hotbarLockedThisTick = true;
    }

    public void markItemHandled() {
        moduleItemHandled = true;
    }

    public void setModuleShieldActive(boolean active) {
        externalShieldHold = active;
    }

    public void suppressShieldRaise(boolean suppress) {
        suppressShieldRaise = suppress;
    }

    public void setAimPoint(@NotNull Location point) {
        aimPointOverride = point.clone();
    }

    /** Snaps the bot's rotation immediately and locks it for this tick. */
    public void lookImmediate(float yaw, float pitch) {
        rotationLocked = true;
        lockedYaw = (float) wrapDegrees(yaw);
        lockedPitch = (float) clamp(pitch, -90.0, 90.0);
        bot.setRotation(lockedYaw, lockedPitch);
    }

    public boolean wasAttackExecutedLastTick() {
        return attackExecutedPreviousTick;
    }

    @NotNull
    public String lastHotbarDebug() {
        return lastHotbarDebug;
    }

    @NotNull
    public String lastAttackGuard() {
        return lastAttackGuard;
    }

    public long attackAttempts() {
        return attackAttempts;
    }

    public long attackExecuted() {
        return attackExecuted;
    }

    public float lastFinalPitch() {
        return lastFinalPitch;
    }

    /** Compact action counter summary appended to {@code BOTDBG} lines. */
    @NotNull
    public String debugActions() {
        return "wind=" + windChargeThrows
                + " reason=" + lastWindChargeReason
                + " pearl=" + pearlsThrown
                + " pearlReason=" + lastPearlReason
                + " placed=" + blocksPlaced
                + " crystal=" + crystalsSpawned
                + " anchor=" + anchorsCharged
                + " cart=" + cartsSpawned
                + " det=" + detonations
                + " release=" + activeReleases;
    }

    // ------------------------------------------------------------------
    // Macro-action skill layer
    // ------------------------------------------------------------------

    /**
     * Selects, interrupts and ticks the active {@link CombatSkill}. Returns
     * true when a RESTORE_HEAL skill requested emergency control (survival
     * kit path).
     */
    private boolean tickSkills(@NotNull Player bot, @NotNull Player target) {
        BotContext ctx = new BotContext(this);
        if (activeSkill != null) {
            // A running macro normally re-checks its start gate each tick. A
            // few combos consume the pearl/crystal/base their gate looks for,
            // so they keep control until their own isFinished() timeout.
            boolean preconditionLost = !continuesAfterGateChanges(activeSkill.id())
                    && !activeSkill.canExecute(ctx);
            if (preconditionLost || activeSkill.isFinished(ctx)) {
                finishActiveSkill(bot, target);
            }
        }

        // An unfinished macro skill keeps control until it completes or its
        // precondition fails. Only persistent / neutral skills are re-evaluated
        // on the tier reaction interval, which is also when a safety skill
        // (RETREAT_HEAL, PEARL_CATCH, STUN_SLAM...) can pre-empt them.
        boolean evaluate = activeSkill == null;
        if (evaluate) {
            nextSkillEvalTick = tickCounter + Math.max(1, tier.reactionDelayTicks());
        } else if (isReevaluableSkill(activeSkill.id()) && tickCounter >= nextSkillEvalTick) {
            evaluate = true;
            nextSkillEvalTick = tickCounter + Math.max(1, tier.reactionDelayTicks());
        }
        if (evaluate) {
            boolean[] valid = SkillRegistry.validMask(ctx);
            SkillSelector.Selection selection = skillSelector.select(currentObs, valid, ctx);
            boolean canSwitch = activeSkill == null
                    || (selection.skillId() != activeSkill.id()
                    && tickCounter >= skillMinHoldUntilTick);
            if (canSwitch) {
                if (activeSkill != null) {
                    finishActiveSkill(bot, target);
                }
                startSkill(ctx, selection, valid, bot, target);
            }
        }

        if (activeSkill != null) {
            try {
                activeSkill.tick(ctx);
            } catch (Throwable t) {
                // A failing macro must never leave the bot holding a utility
                // item: restore the weapon and hand control back to selection.
                finishActiveSkill(bot, target);
            }
            if (activeSkill != null && activeSkill.id() == CombatSkillId.RETREAT_HEAL
                    && ("HEAL".equals(moduleState) || "RETREAT".equals(moduleState)
                    || "WATER".equals(moduleState))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Combos whose start gate depends on a pearl/crystal/base they consume
     * mid-action. They are bounded by isFinished() timeouts instead.
     */
    private static boolean continuesAfterGateChanges(@NotNull CombatSkillId id) {
        return id == CombatSkillId.PEARL_FLASH_COMBO
                || id == CombatSkillId.DTAP_CRYSTAL
                || id == CombatSkillId.HIT_CRYSTAL
                || id == CombatSkillId.PEARL_MACE;
    }

    private static boolean isReevaluableSkill(@NotNull CombatSkillId id) {
        return id == CombatSkillId.MELEE_NEUTRAL
                || id == CombatSkillId.CRYSTAL_COMBO
                || id == CombatSkillId.LUNGE_SWAP
                || id == CombatSkillId.WIND_BURST_CHAIN;
    }

    private void startSkill(@NotNull BotContext ctx,
                            @NotNull SkillSelector.Selection selection,
                            @NotNull boolean[] validMask,
                            @NotNull Player bot,
                            @NotNull Player target) {
        CombatSkillId id = selection.skillId();
        activeSkill = SkillRegistry.create(id);
        activeSkillStartTick = tickCounter;
        activeValidMask = validMask.clone();
        activeSkillBucket = episodeBucket(bot, target);
        activeSkillFeatures = episodeFeatures(bot, target);
        episodeDamageDealt = 0.0;
        episodeDamageTaken = 0.0;
        episodeShieldBreakBonus = 0.0;
        episodeMaceSmashBonus = 0.0;
        episodeHealBonus = 0.0;
        episodeWastePenalty = 0.0;
        episodeLandedSuccess = false;
        currentSkillId = id.name();
        nextSkillEvalTick = tickCounter + Math.max(1, tier.reactionDelayTicks());
        skillMinHoldUntilTick = tickCounter + Math.max(1, tier.reactionDelayTicks());
        activeSkill.start(ctx);

        StringBuilder probs = new StringBuilder();
        for (int i = 0; i < selection.probabilities().length; i++) {
            if (i > 0) {
                probs.append(',');
            }
            probs.append(String.format(Locale.ROOT, "%.3f", selection.probabilities()[i]));
        }
        lastSkillDebug = "skill=" + id.name()
                + " skillSrc=" + selection.source()
                + " skillT=" + String.format(Locale.ROOT, "%.2f", selection.temperature())
                + " skillBucket=" + selection.bucket()
                + " skillP=[" + probs + "]";
    }

    private void recordActiveEpisode() {
        if (activeSkill == null) {
            return;
        }
        CombatSkillId id = activeSkill.id();
        int ticks = (int) Math.max(1, tickCounter - activeSkillStartTick);
        boolean zeroAction = episodeDamageDealt <= 0.0 && episodeDamageTaken <= 0.0
                && episodeShieldBreakBonus <= 0.0 && episodeMaceSmashBonus <= 0.0
                && episodeHealBonus <= 0.0;
        // Passive spacing ticks that immediately re-enter MELEE_NEUTRAL used to
        // flood the dataset with identical 1-tick zero-reward rows.
        if (id == CombatSkillId.MELEE_NEUTRAL && zeroAction
                && ticks < MIN_PASSIVE_MELEE_NEUTRAL_TICKS) {
            return;
        }
        // Failed ANCHOR_COMBO plans that exit within a couple of ticks and did
        // nothing only add noise; the failure cooldown throttles re-selection.
        if (id == CombatSkillId.ANCHOR_COMBO && zeroAction && ticks <= 2) {
            return;
        }
        // Round every component first so the logged reward always reproduces
        // from the CSV columns in ml/inspect_episodes.py.
        double dealt = round3(episodeDamageDealt);
        double taken = round3(episodeDamageTaken);
        double shield = round3(episodeShieldBreakBonus);
        double mace = round3(episodeMaceSmashBonus);
        double heal = round3(episodeHealBonus);
        double waste = round3(SkillEpisodeRecorder.clampWaste(episodeWastePenalty));
        double reward = SkillEpisodeRecorder.computeReward(
                dealt, taken, shield, mace, heal, waste);
        try {
            if (episodeRecorder.record(
                    match.getKit().getId(), tier.id(), activeSkillBucket, activeSkillFeatures,
                    id, activeValidMask, reward,
                    dealt, taken, shield, mace, heal, waste, ticks)) {
                episodesRecorded++;
            }
        } catch (Throwable ignored) {
        }
    }

    private void finishActiveSkill(@NotNull Player bot, @NotNull Player target) {
        if (activeSkill == null) {
            snapValid = false;
            currentSkillId = "";
            return;
        }
        recordActiveEpisode();
        // Guaranteed Chestplate + weapon restore before handing control back
        // to the selector or another macro skill.
        try {
            restoreBestChestplate(bot);
            restoreBestCombatWeapon(bot);
            if (totemGuardActive) {
                // Let the regular totem guard/ensure logic resume cleanly.
                syncEquipment(bot);
            }
        } catch (Throwable ignored) {
        }
        activeSkill = null;
        currentSkillId = "";
        snapValid = false;
        episodeDamageDealt = 0.0;
        episodeDamageTaken = 0.0;
        episodeShieldBreakBonus = 0.0;
        episodeMaceSmashBonus = 0.0;
        episodeHealBonus = 0.0;
        episodeWastePenalty = 0.0;
        episodeLandedSuccess = false;
    }

    private void updateEpisodeFromPreviousTick(@NotNull Player bot, @NotNull Player target) {
        if (!snapValid || activeSkill == null) {
            snapValid = false;
            return;
        }
        double dmgDealt = Math.max(0.0, prevTargetHp - target.getHealth());
        double dmgTaken = Math.max(0.0, prevBotHp - bot.getHealth());
        episodeDamageDealt += dmgDealt;
        episodeDamageTaken += dmgTaken;
        if (dmgDealt > 0.0) {
            aggressivePearlNeedsDamage = false;
            boolean shieldBreak = prevTargetBlocking && prevHoldingAxe;
            boolean maceSmash = prevHoldingMace
                    && (prevFallDistance > 1.5f || !prevBotGround);
            if (shieldBreak) {
                episodeShieldBreakBonus += 2.0;
            }
            if (maceSmash) {
                episodeMaceSmashBonus += 2.0;
            }
            // Any landed damage (Mace smash, shield break, crystal/anchor
            // explosion hit, etc.) is a successful action rather than wasted
            // setup: clear accumulated penalties and ignore later setup ticks.
            episodeLandedSuccess = true;
            episodeWastePenalty = 0.0;
        }
        if (activeSkill != null && activeSkill.id() == CombatSkillId.RETREAT_HEAL) {
            double hpGain = Math.max(0.0, bot.getHealth() - prevBotHp);
            if (hpGain > 0.0) {
                episodeHealBonus = Math.min(2.0, episodeHealBonus
                        + SkillEpisodeRecorder.healBonusForHpGain(hpGain));
            }
        }
        snapValid = false;
    }

    private void capturePreActionSnapshot(@NotNull Player bot, @NotNull Player target) {
        prevTargetHp = target.getHealth();
        prevBotHp = bot.getHealth();
        prevHoldingAxe = isHolding(type -> type.name().endsWith("_AXE"));
        prevHoldingMace = isHolding(Material.MACE);
        prevTargetBlocking = target.isBlocking();
        prevFallDistance = bot.getFallDistance();
        prevBotGround = bot.isOnGround();
        snapValid = activeSkill != null;
    }

    private static String episodeFeatures(@NotNull Player bot, @NotNull Player target) {
        Location b = bot.getLocation();
        Location t = target.getLocation();
        double dx = round2(t.getX() - b.getX());
        double dy = round2(t.getY() - b.getY());
        double dz = round2(t.getZ() - b.getZ());
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return String.format(Locale.ROOT,
                "dx:%.2f;dy:%.2f;dz:%.2f;dist:%.2f;selfHp:%.1f;enemyHp:%.1f;"
                        + "selfGround:%d;enemyGround:%d;selfFall:%.2f;enemyBlocking:%d",
                dx, dy, dz, dist, bot.getHealth(), target.getHealth(),
                bot.isOnGround() ? 1 : 0, target.isOnGround() ? 1 : 0,
                bot.getFallDistance(), target.isBlocking() ? 1 : 0);
    }

    private static String episodeBucket(@NotNull Player bot, @NotNull Player target) {
        Location b = bot.getLocation();
        Location t = target.getLocation();
        double dx = round2(t.getX() - b.getX());
        double dz = round2(t.getZ() - b.getZ());
        return SkillConditions.bucketFor(dx, dz, target.isOnGround(), target.isBlocking());
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    // ------------------------------------------------------------------
    // Inventory / item primitives
    // ------------------------------------------------------------------

    public int countMaterial(@NotNull Material type) {
        int count = 0;
        PlayerInventory inv = bot.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && stack.getType() == type) {
                count += stack.getAmount();
            }
        }
        return count;
    }

    public boolean hasMaterial(@NotNull Material type) {
        return findMaterial(m -> m == type) != null;
    }

    @Nullable
    public Material findMaterial(@NotNull Predicate<Material> predicate) {
        PlayerInventory inv = bot.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && !stack.getType().isAir() && predicate.test(stack.getType())) {
                return stack.getType();
            }
        }
        return null;
    }

    public boolean hasMaterialMatching(@NotNull Predicate<Material> predicate) {
        return findMaterial(predicate) != null;
    }

    public boolean swapToMaterial(@NotNull Material type) {
        return swapToMaterial(m -> m == type);
    }

    /**
     * Equips an item from the hotbar (or moves it from storage into the held
     * slot). Deliberate kit swaps bypass the 7-tick model hysteresis cooldown.
     */
    public boolean swapToMaterial(@NotNull Predicate<Material> predicate) {
        PlayerInventory inv = bot.getInventory();
        int held = inv.getHeldItemSlot();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack != null && !stack.getType().isAir() && predicate.test(stack.getType())) {
                if (slot != held) {
                    inv.setHeldItemSlot(slot);
                    syncEquipment(bot);
                    lastHotbarSwapTick = tickCounter;
                    hotbarSwapCount++;
                }
                lockHotbar();
                return true;
            }
        }
        for (int slot = 9; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack != null && !stack.getType().isAir() && predicate.test(stack.getType())) {
                ItemStack old = inv.getItem(held);
                inv.setItem(held, stack.clone());
                inv.setItem(slot, old == null ? null : old.clone());
                syncEquipment(bot);
                lastHotbarSwapTick = tickCounter;
                hotbarSwapCount++;
                lockHotbar();
                return true;
            }
        }
        return false;
    }

    public boolean swapToMeleeWeapon() {
        Material sword = findMaterial(m -> m.name().endsWith("_SWORD"));
        if (sword != null) {
            return swapToMaterial(sword);
        }
        Material axe = findMaterial(m -> m.name().endsWith("_AXE"));
        if (axe != null) {
            return swapToMaterial(axe);
        }
        return false;
    }

    @Nullable
    public Material findSpearOrTrident() {
        return findMaterial(type -> type == Material.TRIDENT || type.name().endsWith("_SPEAR"));
    }

    public boolean isHolding(@NotNull Material type) {
        ItemStack main = bot.getInventory().getItemInMainHand();
        return main != null && main.getType() == type;
    }

    public boolean isHolding(@NotNull Predicate<Material> predicate) {
        ItemStack main = bot.getInventory().getItemInMainHand();
        return main != null && !main.getType().isAir() && predicate.test(main.getType());
    }

    public boolean startUsingMainHand() {
        if (bot.hasActiveItem() && bot.getActiveItemHand() == EquipmentSlot.HAND) {
            return true;
        }
        if (bot.hasActiveItem()) {
            bot.clearActiveItem();
        }
        bot.startUsingItem(EquipmentSlot.HAND);
        return true;
    }

    public boolean startUsingOffHand() {
        if (bot.hasActiveItem() && bot.getActiveItemHand() == EquipmentSlot.OFF_HAND) {
            return true;
        }
        if (bot.hasActiveItem()) {
            bot.clearActiveItem();
        }
        bot.startUsingItem(EquipmentSlot.OFF_HAND);
        return true;
    }

    public void clearActiveItem() {
        if (bot.hasActiveItem()) {
            bot.clearActiveItem();
        }
        activeItemStartTick = 0;
    }

    /**
     * Queues a release of the held use item so it executes after this tick's
     * final aim rotation has been applied (important for trident throws).
     */
    public void queueReleaseActiveItem() {
        releaseActiveQueued = true;
    }

    /** Releases a held spear/trident use without flickering a new right-click. */
    public boolean releaseActiveItem() {
        if (!bot.hasActiveItem()) {
            return false;
        }
        try {
            bot.completeUsingActiveItem();
        } catch (Throwable ignored) {
            bot.clearActiveItem();
        }
        if (bot.hasActiveItem()) {
            bot.clearActiveItem();
        }
        activeItemStartTick = 0;
        bot.swingMainHand();
        activeReleases++;
        return true;
    }

    public boolean isConsuming() {
        if (!bot.hasActiveItem()) {
            return false;
        }
        ItemStack active = bot.getActiveItem();
        return active != null && isConsumable(active.getType());
    }

    public boolean hasActiveItem() {
        return bot.hasActiveItem();
    }

    public boolean activeItemIs(@NotNull EquipmentSlot hand, @NotNull Material type) {
        if (!bot.hasActiveItem() || bot.getActiveItemHand() != hand) {
            return false;
        }
        ItemStack active = bot.getActiveItem();
        return active != null && active.getType() == type;
    }

    /** Throws a wind charge along an explicit look direction and consumes one. */
    public boolean throwWindCharge(float yaw, float pitch) {
        return throwWindCharge(yaw, pitch, "unspecified");
    }

    /** Throws a wind charge with a BOTDBG reason, enforcing the shared gate. */
    public boolean throwWindCharge(float yaw, float pitch, @NotNull String reason) {
        return throwWindCharge(yaw, pitch, reason, false);
    }

    /**
     * Shared Wind Charge throw entry point. All skill and model/fallback
     * throws pass through here so cooldown, airborne, single-attempt and
     * purposeful-state gates can never be bypassed.
     */
    public boolean throwWindCharge(float yaw, float pitch, @NotNull String reason,
                                   boolean alreadyThrownThisAttempt) {
        if (!isHolding(Material.WIND_CHARGE)) {
            return false;
        }
        if (!canThrowWindCharge(alreadyThrownThisAttempt)) {
            return false;
        }
        String safeReason = reason == null || reason.isBlank() ? "unspecified" : reason.trim();
        lookImmediate(yaw, pitch);
        try {
            bot.launchProjectile(WindCharge.class);
        } catch (Throwable ignored) {
            return false;
        }
        consumeHeldOne();
        windChargeThrows++;
        lastWindChargeThrowTick = tickCounter;
        lastWindChargeReason = safeReason;
        bot.swingMainHand();
        syncEquipment(bot);
        markItemHandled();
        try {
            if (plugin != null && plugin.getLogger() != null) {
                plugin.getLogger().info("BOTDBG wind_throw tick=" + tickCounter
                        + " reason=" + safeReason + " count=" + windChargeThrows);
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    /** Shared Wind Charge gate (see {@link SkillConditions#canThrowWindCharge}). */
    public boolean canThrowWindCharge() {
        return canThrowWindCharge(false);
    }

    /** Shared Wind Charge gate with per-attempt one-throw enforcement. */
    public boolean canThrowWindCharge(boolean alreadyThrownThisAttempt) {
        boolean grounded = false;
        boolean gliding = false;
        float fallDistance = 0f;
        int vanillaCooldown = 0;
        try {
            if (bot != null) {
                grounded = bot.isOnGround();
                gliding = bot.isGliding();
                fallDistance = bot.getFallDistance();
                vanillaCooldown = bot.getCooldown(Material.WIND_CHARGE);
            }
        } catch (Throwable ignored) {
        }
        long sinceThrow = tickCounter - lastWindChargeThrowTick;
        boolean recentLaunchOrBurstAirborne = false;
        try {
            boolean airborne = !grounded || gliding || fallDistance > 0.05f;
            long sinceSmash = tickCounter - lastMaceSmashTick;
            boolean recentWindow = (sinceThrow >= 0
                    && sinceThrow < SkillConditions.WIND_CHARGE_RECENT_LAUNCH_TICKS)
                    || (sinceSmash >= 0
                    && sinceSmash < SkillConditions.WIND_CHARGE_RECENT_LAUNCH_TICKS);
            recentLaunchOrBurstAirborne = airborne && recentWindow;
        } catch (Throwable ignored) {
        }
        int tierCooldown = tier != null ? tier.windChargeCooldownTicks()
                : SkillConditions.WIND_CHARGE_MIN_INTERVAL_TICKS;
        return SkillConditions.canThrowWindCharge(
                grounded, gliding, fallDistance, sinceThrow, tierCooldown,
                vanillaCooldown, alreadyThrownThisAttempt,
                recentLaunchOrBurstAirborne, hasActiveWindSkillCooldown());
    }

    private boolean hasActiveWindSkillCooldown() {
        for (java.util.Map.Entry<CombatSkillId, Long> entry : skillCooldownUntilTick.entrySet()) {
            if (entry.getValue() == null || tickCounter >= entry.getValue()) {
                continue;
            }
            // PEARL_CATCH marks its own attempt cooldown just before using a
            // Wind Charge reset; every other active skill cooldown blocks.
            if (entry.getKey() != CombatSkillId.PEARL_CATCH) {
                return true;
            }
        }
        return false;
    }

    /** Launches an Ender Pearl from the currently held slot toward a point. */
    public boolean throwPearlAt(@NotNull Location aimPoint) {
        return throwPearlAt(aimPoint, PearlIntent.PEARL_MACE);
    }

    /** Context-checked Ender Pearl throw toward an aim point. */
    public boolean throwPearlAt(@NotNull Location aimPoint, @NotNull PearlIntent intent) {
        if (!isHolding(Material.ENDER_PEARL) || !canThrowPearl(intent)) {
            return false;
        }
        float[] aim = aimToward(bot.getEyeLocation(), aimPoint);
        lookImmediate(aim[0], aim[1]);
        consumeHeldOne();
        try {
            bot.launchProjectile(EnderPearl.class);
        } catch (Throwable ignored) {
            return false;
        }
        onPearlThrown(intent);
        return true;
    }

    /** Splash-heals at the bot's feet from the currently held splash potion. */
    public boolean throwHealingSplashDown() {
        if (!isHolding(Material.SPLASH_POTION)) {
            return false;
        }
        lookImmediate(bot.getLocation().getYaw(), 82.0f);
        consumeHeldOne();
        try {
            bot.launchProjectile(ThrownPotion.class);
        } catch (Throwable ignored) {
            return false;
        }
        bot.swingMainHand();
        syncEquipment(bot);
        markItemHandled();
        return true;
    }

    /** Replaces a cobweb/lava block at the bot's feet with water. */
    public boolean placeWaterAtFeet() {
        if (!isHolding(Material.WATER_BUCKET)) {
            return false;
        }
        Location loc = bot.getLocation();
        Block feet = loc.getBlock();
        Block body = feet.getRelative(BlockFace.UP);
        Block hazard = isWaterClearableHazard(feet.getType()) ? feet
                : (isWaterClearableHazard(body.getType()) ? body : null);
        if (hazard == null) {
            return false;
        }
        try {
            hazard.setType(Material.WATER, true);
            PlayerInventory inv = bot.getInventory();
            if (bot.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                inv.setItemInMainHand(new ItemStack(Material.BUCKET));
            }
            blocksPlaced++;
            bot.swingMainHand();
            syncEquipment(bot);
            markItemHandled();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean placeBlockAt(@NotNull Block targetBlock, @NotNull Material placeType) {
        World world = targetBlock.getWorld();
        if (!isReplaceableForPlacement(targetBlock)) {
            return false;
        }
        Location center = targetBlock.getLocation().add(0.5, 0.5, 0.5);
        if (bot.getEyeLocation().distanceSquared(center) > 4.75 * 4.75) {
            return false;
        }
        if (intersectsEntitySpace(targetBlock, bot)
                || (target != null && target.isValid() && intersectsEntitySpace(targetBlock, target))) {
            return false;
        }
        if (!hasSolidNeighbor(targetBlock)) {
            return false;
        }
        try {
            targetBlock.setType(placeType, true);
            if (placeType == Material.COBWEB || placeType == Material.LAVA) {
                match.getArena().getHazardIndex().addIfHazard(targetBlock);
            }
            consumeHeldOne();
            blocksPlaced++;
            bot.swingMainHand();
            syncEquipment(bot);
            markItemHandled();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean spawnCrystalOn(@NotNull Block support) {
        if (!isCrystalBase(support.getType())) {
            return false;
        }
        Block above = support.getRelative(BlockFace.UP);
        if (!above.isEmpty() && !above.isLiquid()) {
            return false;
        }
        Location spawn = above.getLocation().add(0.5, 0.0, 0.5);
        if (bot.getEyeLocation().distanceSquared(spawn) > 5.0 * 5.0) {
            return false;
        }
        World world = support.getWorld();
        for (Entity entity : world.getNearbyEntities(spawn, 0.8, 1.4, 0.8)) {
            if (entity instanceof EnderCrystal) {
                return false;
            }
        }
        try {
            world.spawn(spawn, EnderCrystal.class, crystal -> crystal.setShowingBottom(false));
            crystalsSpawned++;
            bot.swingMainHand();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean chargeAnchor(@NotNull Block anchorBlock) {
        if (anchorBlock.getType() != Material.RESPAWN_ANCHOR) {
            return false;
        }
        try {
            if (!(anchorBlock.getBlockData() instanceof RespawnAnchor anchor)) {
                return false;
            }
            anchor.setCharges(Math.min(anchor.getMaximumCharges(), Math.max(1, anchor.getCharges() + 1)));
            anchorBlock.setBlockData(anchor, true);
            consumeHeldOne();
            anchorsCharged++;
            bot.swingMainHand();
            syncEquipment(bot);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Nullable
    public ExplosiveMinecart spawnMinecartOn(@NotNull Block railBlock) {
        if (railBlock.getType() != Material.RAIL) {
            return null;
        }
        Location spawn = railBlock.getLocation().add(0.5, 0.0625, 0.5);
        if (bot.getEyeLocation().distanceSquared(spawn) > 5.0 * 5.0) {
            return null;
        }
        try {
            // Long enough that the module's manual, non-destructive detonation
            // fires first and an abandoned cart can be discarded before fuse end.
            ExplosiveMinecart cart = railBlock.getWorld().spawn(spawn, ExplosiveMinecart.class, entity -> {
                entity.setFuseTicks(80);
                entity.setVelocity(new Vector(0, 0, 0));
            });
            cartsSpawned++;
            return cart;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Non-destructive explosion helper for selftest-safe crystal/anchor/cart detonations. */
    public void detonateAt(@NotNull Location loc, @Nullable Entity sourceEntity, float power) {
        if (sourceEntity != null && sourceEntity.isValid()) {
            sourceEntity.remove();
        }
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        detonations++;
        world.createExplosion(loc, power, false, false);
    }

    /** Removes an orphaned entity without exploding. */
    public void discard(@Nullable Entity entity) {
        if (entity != null && entity.isValid()) {
            entity.remove();
        }
    }

    public boolean consumeHeldOne() {
        PlayerInventory inv = bot.getInventory();
        ItemStack held = inv.getItemInMainHand();
        if (held == null || held.getType().isAir()) {
            return false;
        }
        if (bot.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            return true;
        }
        if (held.getAmount() <= 1) {
            inv.setItemInMainHand(new ItemStack(Material.AIR));
        } else {
            held.setAmount(held.getAmount() - 1);
            inv.setItemInMainHand(held);
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Target / environment helpers for modules
    // ------------------------------------------------------------------

    public boolean targetBlocking() {
        if (target == null || !target.isValid()) {
            return false;
        }
        if (target.isBlocking()) {
            return true;
        }
        ItemStack active = target.hasActiveItem() ? target.getActiveItem() : null;
        if (active != null && active.getType() == Material.SHIELD) {
            return true;
        }
        return currentObs[OBS_ENEMY_BLOCKING] > 0.5f;
    }

    public boolean hasLineOfSightToTarget() {
        return target != null && target.isValid() && bot.hasLineOfSight(target);
    }

    public Material targetMainHandType() {
        if (target == null) {
            return Material.AIR;
        }
        ItemStack main = target.getInventory().getItemInMainHand();
        return main == null ? Material.AIR : main.getType();
    }

    public double groundDistanceBelow() {
        Location loc = bot.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return 99.0;
        }
        int bx = loc.getBlockX();
        int bz = loc.getBlockZ();
        int startY = loc.getBlockY() - 1;
        for (int i = 0; i < 6; i++) {
            int by = startY - i;
            if (world.getBlockAt(bx, by, bz).getType().isSolid()) {
                return Math.max(0.0, loc.getY() - (by + 1.0));
            }
        }
        return 99.0;
    }

    public static boolean isWaterClearableHazard(@NotNull Material type) {
        return type == Material.COBWEB || type == Material.LAVA;
    }

    // ------------------------------------------------------------------
    // Rotation / aim
    // ------------------------------------------------------------------

    private @NotNull Location baselineAimPoint(@NotNull Player bot) {
        Location loc = bot.getLocation();
        double dx;
        double dy;
        double dz;
        if (delayedObs != null && delayedObs.length >= ObservationExtractor.OBSERVATION_COUNT
                && target != null) {
            dx = delayedObs[OBS_DX];
            dy = delayedObs[OBS_DY];
            dz = delayedObs[OBS_DZ];
        } else if (target != null) {
            dx = target.getLocation().getX() - loc.getX();
            dy = target.getLocation().getY() - loc.getY();
            dz = target.getLocation().getZ() - loc.getZ();
        } else {
            dx = 0;
            dy = 0;
            dz = 1;
        }
        // Opponent chest: eyeY - 0.4 => feet + ~1.22.
        return new Location(loc.getWorld(), loc.getX() + dx, loc.getY() + dy + 1.22, loc.getZ() + dz);
    }

    private void applyFinalRotation(@NotNull Player bot) {
        if (rotationLocked) {
            return;
        }
        Location eye = bot.getEyeLocation();
        Location point = aimPointOverride != null ? aimPointOverride : baselineAimPoint(bot);
        float[] desired = aimToward(eye, point);
        double desiredYaw = desired[0];
        double desiredPitch = desired[1];

        // Subtle sway/noise and occasional tier-scaled tracking mistakes.
        double sway = Math.sin(tickCounter * 0.37 + swayPhase) * tier.aimSwayDegrees() * 0.5;
        double noiseYaw = random.nextGaussian() * tier.aimNoiseDegrees() * 0.35;
        double noisePitch = random.nextGaussian() * tier.aimNoiseDegrees() * 0.25;
        desiredYaw += sway + noiseYaw;
        desiredPitch += sway * 0.4 + noisePitch;
        if (tier.aimMistakeChance() > 0.0f && tier.aimMistakeDegrees() > 0.0f
                && random.nextFloat() < tier.aimMistakeChance()) {
            double mistake = tier.aimMistakeDegrees() * (0.5 + random.nextDouble() * 0.5);
            desiredYaw += random.nextBoolean() ? mistake : -mistake;
        }

        Location loc = bot.getLocation();
        double currentYaw = finite(loc.getYaw());
        double currentPitch = finite(loc.getPitch());
        double yawDelta = wrapDegrees(desiredYaw - currentYaw);
        double pitchDelta = clamp(desiredPitch, -90.0, 90.0) - currentPitch;
        double yawStep = clamp(yawDelta, -tier.maxYawStepDegrees(), tier.maxYawStepDegrees());
        double pitchStep = clamp(pitchDelta, -tier.maxPitchStepDegrees(), tier.maxPitchStepDegrees());
        float newYaw = (float) wrapDegrees(currentYaw + yawStep);
        float newPitch = (float) clamp(currentPitch + pitchStep, -90.0, 90.0);
        bot.setRotation(newYaw, newPitch);
    }

    public static float[] aimToward(@NotNull Location eye, @NotNull Location point) {
        double dx = point.getX() - eye.getX();
        double dy = point.getY() - eye.getY();
        double dz = point.getZ() - eye.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(horizontal, 1e-6)));
        return new float[]{yaw, (float) clamp(pitch, -90.0, 90.0)};
    }

    // ------------------------------------------------------------------
    // Hotbar
    // ------------------------------------------------------------------

    private String applyHotbar(@NotNull Player bot) {
        PlayerInventory inv = bot.getInventory();
        int heldSlot = inv.getHeldItemSlot();
        if (hotbarLockedThisTick) {
            return "held=" + heldSlot + " locked_by_module lastSwapAgo="
                    + (tickCounter - lastHotbarSwapTick) + " swaps=" + hotbarSwapCount;
        }
        if (modelAction == null) {
            return "held=" + heldSlot + " no_model";
        }
        int desiredSlot = modelAction.hotbarSlot();
        if (desiredSlot < 0 || desiredSlot > 8) {
            return "slot_out_of_range=" + desiredSlot;
        }
        long ticksSinceLastSwap = tickCounter - lastHotbarSwapTick;
        if (heldSlot == desiredSlot) {
            return "held=" + heldSlot + " desired=" + desiredSlot + " swapped=false sameSlot"
                    + " lastSwapAgo=" + ticksSinceLastSwap + " swaps=" + hotbarSwapCount;
        }
        ItemStack heldStack = inv.getItem(heldSlot);
        ItemStack desiredStack = inv.getItem(desiredSlot);
        boolean heldEmpty = heldStack == null || heldStack.getType().isAir();
        boolean desiredNonEmpty = desiredStack != null && !desiredStack.getType().isAir();
        boolean urgent = heldEmpty && desiredNonEmpty;
        if (!urgent && ticksSinceLastSwap < HOTBAR_MIN_SWAP_INTERVAL_TICKS) {
            return "held=" + heldSlot + " desired=" + desiredSlot + " swapped=false cooldown("
                    + ticksSinceLastSwap + "/" + HOTBAR_MIN_SWAP_INTERVAL_TICKS + ")"
                    + " lastSwapAgo=" + ticksSinceLastSwap + " swaps=" + hotbarSwapCount;
        }
        inv.setHeldItemSlot(desiredSlot);
        syncEquipment(bot);
        lastHotbarSwapTick = tickCounter;
        hotbarSwapCount++;
        return "held=" + heldSlot + "->" + desiredSlot + " swapped=true"
                + (urgent ? " urgent(emptyHeld)" : "")
                + " lastSwapAgo=" + ticksSinceLastSwap + " swaps=" + hotbarSwapCount;
    }

    // ------------------------------------------------------------------
    // Movement
    // ------------------------------------------------------------------

    private void applyFinalMovement(@NotNull Player bot, @NotNull Player target) {
        BotAction action = modelAction;
        int forward = action != null ? clampInt(action.forward(), -1, 1) : 0;
        int strafe = action != null ? clampInt(action.strafe(), -1, 1) : fallbackStrafe();
        boolean jump = action != null && action.jump();
        boolean sprint = action != null && action.sprint();
        boolean sneak = action != null && action.sneak();

        if (movementOverridden) {
            forward = plannedForward;
            strafe = plannedStrafe;
            jump = plannedJump;
            sprint = plannedSprint;
            sneak = plannedSneak;
        } else {
            double dist = bot.getLocation().distance(target.getLocation());
            double approachRange = (retreating || healing) ? 4.5 : 3.2;
            if (dist > approachRange) {
                // Never stand still outside combat range: approach even when
                // the ONNX forward argmax says 0.
                forward = 1;
                sprint = true;
            } else if (dist < 2.6) {
                // Brief S-tap spacing when hugging the opponent.
                if (tickCounter >= nextSTapTick) {
                    sTapUntilTick = tickCounter + 4;
                    nextSTapTick = tickCounter + 18 + random.nextInt(22);
                }
                if (tickCounter < sTapUntilTick) {
                    forward = -1;
                    if (strafe == 0) {
                        strafe = random.nextBoolean() ? 1 : -1;
                    }
                }
            }
            if (action == null && dist <= approachRange) {
                if (strafe == 0) {
                    strafe = fallbackStrafe();
                }
                if (tickCounter % 55 == 0) {
                    jump = true;
                }
            }
        }
        if (forceJump && bot.isOnGround()) {
            jump = true;
        }
        if (forceSprint) {
            sprint = true;
        }

        boolean moving = forward != 0 || strafe != 0;
        boolean sprinting = sprint && moving;
        boolean sneaking = sneak && !sprinting;

        try {
            bot.setSprinting(sprinting);
            bot.setSneaking(sneaking);
        } catch (Throwable ignored) {
        }

        double dx = 0.0;
        double dz = 0.0;
        if (moving) {
            double yawRad = Math.toRadians(bot.getLocation().getYaw());
            double sin = Math.sin(yawRad);
            double cos = Math.cos(yawRad);
            double vx = (-sin * forward) + (cos * strafe);
            double vz = (cos * forward) + (sin * strafe);
            double length = Math.hypot(vx, vz);
            if (length > 1e-6) {
                vx /= length;
                vz /= length;
            }
            boolean consuming = bot.hasActiveItem()
                    && isConsumable(bot.getActiveItem() != null ? bot.getActiveItem().getType() : Material.AIR);
            double speed = consuming
                    ? CONSUME_MOVE_SPEED
                    : (sprinting ? SPRINT_SPEED : (sneaking ? SNEAK_SPEED : WALK_SPEED));
            dx = vx * speed;
            dz = vz * speed;
        }

        Location loc = bot.getLocation();
        if (moving && !isSafeHorizontalStep(bot, loc, dx, dz)) {
            dx = 0.0;
            dz = 0.0;
        }
        Vector velocity = bot.getVelocity();
        double vy = velocity.getY();
        if (!Double.isFinite(vy)) {
            vy = 0.0;
        }
        if (jump && bot.isOnGround()) {
            vy = JUMP_VELOCITY;
        }
        bot.setVelocity(new Vector(dx, vy, dz));
    }

    private int fallbackStrafe() {
        long phase = (tickCounter / 18) % 4;
        return phase == 2 ? 0 : (phase == 0 || phase == 3 ? 1 : -1);
    }

    private boolean isSafeHorizontalStep(@NotNull Player bot,
                                         @NotNull Location loc,
                                         double dx,
                                         double dz) {
        ArenaInstance arena = match.getArena();
        ArenaBounds bounds = arena.getBounds();
        double nextX = loc.getX() + dx * 2.0;
        double nextZ = loc.getZ() + dz * 2.0;
        if (nextX < bounds.getMinX() + 0.3 || nextX > bounds.getMaxX() + 0.7
                || nextZ < bounds.getMinZ() + 0.3 || nextZ > bounds.getMaxZ() + 0.7) {
            return false;
        }
        World world = loc.getWorld();
        if (world == null) {
            return false;
        }
        int bx = (int) Math.floor(nextX);
        int bz = (int) Math.floor(nextZ);
        int startY = (int) Math.floor(loc.getY());
        for (int dy = 0; dy >= -4; dy--) {
            if (world.getBlockAt(bx, startY + dy, bz).getType().isSolid()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Safety guards / active item
    // ------------------------------------------------------------------

    private void recoverIfFallen(@NotNull Player bot) {
        ArenaInstance arena = match.getArena();
        ArenaBounds bounds = arena.getBounds();
        Location loc = bot.getLocation();
        boolean belowArena = loc.getY() < bounds.getMinY() - 3.0;
        boolean outside = loc.getX() < bounds.getMinX() - 4.0 || loc.getX() > bounds.getMaxX() + 5.0
                || loc.getZ() < bounds.getMinZ() - 4.0 || loc.getZ() > bounds.getMaxZ() + 5.0;
        if (belowArena || outside) {
            Location spawn = arena.getTeamSpawn(1);
            bot.teleport(spawn);
            bot.setVelocity(new Vector(0, 0, 0));
            bot.setFallDistance(0.0f);
        }
    }

    /**
     * Re-equips an offhand Totem of Undying after it pops. We never replace a
     * non-empty offhand item (e.g. a kit's shield) unless this bot previously
     * carried a totem there, so the kit's intended offhand is preserved.
     */
    private void ensureTotemInOffHand(@NotNull Player bot) {
        if (totemGuardActive) {
            return;
        }
        PlayerInventory inv = bot.getInventory();
        ItemStack off = inv.getItemInOffHand();
        boolean offIsTotem = off != null && off.getType() == Material.TOTEM_OF_UNDYING;
        if (offIsTotem) {
            offhandHadTotem = true;
            return;
        }
        boolean offEmpty = off == null || off.getType().isAir();
        if (!offhandHadTotem && !offEmpty) {
            return;
        }
        int totemSlot = -1;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack != null && stack.getType() == Material.TOTEM_OF_UNDYING) {
                totemSlot = slot;
                break;
            }
        }
        if (totemSlot < 0) {
            offhandHadTotem = false;
            return;
        }
        ItemStack totem = inv.getItem(totemSlot);
        if (totem == null) {
            return;
        }
        ItemStack oldOff = off == null ? new ItemStack(Material.AIR) : off.clone();
        inv.setItemInOffHand(totem.clone());
        inv.setItem(totemSlot, oldOff);
        offhandHadTotem = true;
        syncEquipment(bot);
    }

    private void guardActiveConsumable(@NotNull Player bot) {
        if (!bot.hasActiveItem()) {
            endHealingConsumeTracking();
            return;
        }
        ItemStack active = bot.getActiveItem();
        Material activeType = active != null ? active.getType() : Material.AIR;
        boolean shieldActive = bot.getActiveItemHand() == EquipmentSlot.OFF_HAND
                && activeType == Material.SHIELD;
        if (shieldActive) {
            return;
        }
        if (!isConsumable(activeType)) {
            endHealingConsumeTracking();
            return;
        }
        if (bot.getActiveItemHand() == EquipmentSlot.HAND) {
            if (shouldStopHealingConsume(bot)) {
                cancelHealConsume(bot);
                return;
            }
            if (!needsConsumable(bot, activeType)) {
                bot.clearActiveItem();
                activeItemStartTick = 0;
                if (isGapple(activeType)) {
                    markGappleCooldown();
                }
                activeHealConsumeType = null;
                return;
            }
            activeHealConsumeType = activeType;
        } else if (!needsConsumable(bot, activeType)) {
            bot.clearActiveItem();
            activeItemStartTick = 0;
        }
    }

    private void endHealingConsumeTracking() {
        if (activeHealConsumeType != null) {
            if (isGapple(activeHealConsumeType)) {
                markGappleCooldown();
            }
            activeHealConsumeType = null;
        }
    }

    /**
     * Fallback completion for NPC item use if the server's player tick loop
     * does not finish the consume animation on the Citizens entity.
     */
    private void tickActiveItem(@NotNull Player bot) {
        if (!bot.hasActiveItem()) {
            activeItemStartTick = 0;
            return;
        }
        ItemStack active = bot.getActiveItem();
        if (active == null || bot.getActiveItemHand() != EquipmentSlot.HAND
                || !isConsumable(active.getType())) {
            activeItemStartTick = 0;
            return;
        }
        if (activeItemStartTick == 0) {
            activeItemStartTick = tickCounter;
            return;
        }
        long elapsed = tickCounter - activeItemStartTick;
        if ((elapsed >= 3 && bot.getActiveItemRemainingTime() <= 0)
                || elapsed >= MAX_CONSUME_FALLBACK_TICKS) {
            Material consumedType = active.getType();
            try {
                bot.completeUsingActiveItem();
            } catch (Throwable ignored) {
                bot.clearActiveItem();
            }
            activeItemStartTick = 0;
            activeHealConsumeType = null;
            if (isGapple(consumedType)) {
                markGappleCooldown();
            }
        }
    }

    // ------------------------------------------------------------------
    // Model item use / placement (ONNX path)
    // ------------------------------------------------------------------

    private void applyModelItemUse(@NotNull Player bot,
                                   @NotNull Player target,
                                   @Nullable BotAction action) {
        if (action == null) {
            return;
        }
        PlayerInventory inv = bot.getInventory();
        ItemStack mainStack = inv.getItemInMainHand();
        ItemStack offStack = inv.getItemInOffHand();
        Material mainType = mainStack != null ? mainStack.getType() : Material.AIR;
        Material offType = offStack != null ? offStack.getType() : Material.AIR;

        boolean use = action.useItemOrPlace();
        if (!use) {
            if (!externalShieldHold && !suppressShieldRaise
                    && bot.hasActiveItem() && bot.getActiveItemHand() == EquipmentSlot.OFF_HAND
                    && offType == Material.SHIELD) {
                bot.clearActiveItem();
            }
            return;
        }

        // 1. Eat / drink only while beneficial and gapple re-entry is ready.
        if (isConsumable(mainType) && needsConsumable(bot, mainType)
                && (!isGapple(mainType) || canReenterGapple())) {
            if (!bot.hasActiveItem()) {
                bot.startUsingItem(EquipmentSlot.HAND);
            } else if (bot.getActiveItemHand() == EquipmentSlot.OFF_HAND) {
                bot.clearActiveItem();
                bot.startUsingItem(EquipmentSlot.HAND);
            }
            return;
        }

        // 2. Shield blocking with the offhand.
        if (offType == Material.SHIELD && !suppressShieldRaise) {
            boolean threatClose = target.isValid() && !target.isDead()
                    && bot.getLocation().distanceSquared(target.getLocation()) <= 16.0;
            if (threatClose || action.sneak()) {
                if (!bot.hasActiveItem() || bot.getActiveItemHand() != EquipmentSlot.OFF_HAND) {
                    if (bot.hasActiveItem()) {
                        bot.clearActiveItem();
                    }
                    bot.startUsingItem(EquipmentSlot.OFF_HAND);
                }
                return;
            }
        }

        // 3. Throwables that are common in crystal/custom kits.
        if (mainStack != null && mainType == Material.WIND_CHARGE) {
            // Model-driven Wind Charge throws go through the same shared gate
            // and reason logging as macro skills; never launch raw.
            float yaw = bot.getLocation().getYaw();
            float pitch = bot.getLocation().getPitch();
            throwWindCharge(yaw, pitch, "model");
            return;
        }
        if (mainStack != null && mainType == Material.ENDER_PEARL) {
            // Model-driven pearl throws are routed through the same context
            // rules as skills so pearls are not wasted blindly.
            PearlIntent intent = chooseModelPearlIntent(bot, target);
            if (intent == null) {
                return;
            }
            if (intent == PearlIntent.ESCAPE_LOW_HP) {
                float away = (float) wrapDegrees(bot.getLocation().getYaw() + 180.0);
                throwPearlAlong(away, -20.0f, intent);
            } else {
                Location aim = target.getLocation().clone()
                        .add(0.0, target.getHeight() * 0.5, 0.0);
                throwPearlAt(aim, intent);
            }
            return;
        }
        if (mainStack != null && (mainType == Material.SPLASH_POTION || mainType == Material.LINGERING_POTION)) {
            if (tickCounter >= placeCooldownUntilTick) {
                placeCooldownUntilTick = tickCounter + 6;
                ItemStack thrown = consumeOne(bot, inv, EquipmentSlot.HAND, mainStack);
                try {
                    ThrownPotion potion = bot.launchProjectile(ThrownPotion.class);
                    if (potion != null && thrown != null) {
                        thrown.setAmount(1);
                        potion.setItem(thrown);
                    }
                } catch (Throwable ignored) {
                }
                bot.swingMainHand();
                syncEquipment(bot);
            }
            return;
        }

        // 4. End crystal / block placement (model provides relative target + face).
        if (tickCounter < placeCooldownUntilTick || mainStack == null || mainStack.getType().isAir()) {
            return;
        }
        if (mainType == Material.END_CRYSTAL) {
            if (tryPlaceCrystal(bot, action)) {
                placeCooldownUntilTick = tickCounter + 3;
                consumeOne(bot, inv, EquipmentSlot.HAND, mainStack);
                bot.swingMainHand();
                syncEquipment(bot);
            }
            return;
        }
        if (mainType.isBlock() || mainType == Material.WATER_BUCKET || mainType == Material.LAVA_BUCKET) {
            if (tryPlaceBlock(bot, action, mainType)) {
                placeCooldownUntilTick = tickCounter + 3;
                if (mainType == Material.WATER_BUCKET || mainType == Material.LAVA_BUCKET) {
                    inv.setItemInMainHand(bot.getGameMode() == org.bukkit.GameMode.CREATIVE
                            ? mainStack : new ItemStack(Material.BUCKET));
                } else {
                    consumeOne(bot, inv, EquipmentSlot.HAND, mainStack);
                }
                bot.swingMainHand();
                syncEquipment(bot);
            }
        }
    }

    @Nullable
    private PearlIntent chooseModelPearlIntent(@NotNull Player bot, @NotNull Player target) {
        if (target == null || !target.isValid() || target.isDead()) {
            return null;
        }
        double dist;
        try {
            dist = bot.getLocation().distance(target.getLocation());
        } catch (Throwable ignored) {
            return null;
        }
        double hp = bot.getHealth();
        if (hp <= 9.0 && dist < 5.0 && canThrowDefensivePearl()) {
            return PearlIntent.ESCAPE_LOW_HP;
        }
        if (!canThrowAggressivePearl()) {
            return null;
        }
        if (hp < AGGRESSIVE_PEARL_SAFE_HP && !hasOffhandTotem()) {
            return null;
        }
        boolean closeOk = dist >= 4.0 && dist <= 18.0;
        boolean retreatOk = dist < 4.0 && (isRetreatingOrHealing()
                || (bot.hasLineOfSight(target) == false));
        if ((closeOk || retreatOk)
                && (hasMaterial(Material.OBSIDIAN) || hasMaterial(Material.CRYING_OBSIDIAN))
                && hasMaterial(Material.END_CRYSTAL)) {
            return PearlIntent.FLASH_CRYSTAL;
        }
        if ((closeOk || retreatOk) && hasMaterial(Material.RESPAWN_ANCHOR)
                && hasMaterial(Material.GLOWSTONE)) {
            return PearlIntent.FLASH_ANCHOR;
        }
        boolean windReady = hasMaterial(Material.WIND_CHARGE) && !isWindChargeOnCooldown();
        if (hasMaterial(Material.MACE) && !windReady && dist >= 4.5 && dist <= 14.0) {
            return PearlIntent.PEARL_MACE;
        }
        return null;
    }

    private boolean tryPlaceCrystal(@NotNull Player bot, @NotNull BotAction action) {
        Location base = relativeTarget(bot, action);
        if (base == null) {
            return false;
        }
        World world = base.getWorld();
        if (world == null) {
            return false;
        }
        int bx = (int) Math.floor(base.getX());
        int by = (int) Math.floor(base.getY());
        int bz = (int) Math.floor(base.getZ());
        Block support = world.getBlockAt(bx, by, bz);
        if (!isCrystalBase(support.getType())) {
            Block below = support.getRelative(BlockFace.DOWN);
            if (support.isEmpty() && isCrystalBase(below.getType())) {
                support = below;
            } else {
                return false;
            }
        }
        return spawnCrystalOn(support);
    }

    private boolean tryPlaceBlock(@NotNull Player bot, @NotNull BotAction action, @NotNull Material material) {
        Location base = relativeTarget(bot, action);
        if (base == null) {
            return false;
        }
        World world = base.getWorld();
        if (world == null) {
            return false;
        }
        int bx = (int) Math.floor(base.getX());
        int by = (int) Math.floor(base.getY());
        int bz = (int) Math.floor(base.getZ());
        Block targetBlock = world.getBlockAt(bx, by, bz);
        BlockFace face = faceFromId(action.useTargetFace());
        if (!isReplaceableForPlacement(targetBlock) && face != null) {
            Block adjacent = targetBlock.getRelative(face);
            if (isReplaceableForPlacement(adjacent)) {
                targetBlock = adjacent;
            } else {
                return false;
            }
        }
        if (!isReplaceableForPlacement(targetBlock)) {
            return false;
        }
        Location targetCenter = targetBlock.getLocation().add(0.5, 0.5, 0.5);
        if (bot.getEyeLocation().distanceSquared(targetCenter) > 4.75 * 4.75) {
            return false;
        }
        if (intersectsEntitySpace(targetBlock, bot)
                || (target != null && intersectsEntitySpace(targetBlock, target))) {
            return false;
        }
        if (!hasSolidNeighbor(targetBlock)) {
            return false;
        }
        Material placeType = switch (material) {
            case WATER_BUCKET -> Material.WATER;
            case LAVA_BUCKET -> Material.LAVA;
            default -> material;
        };
        try {
            targetBlock.setType(placeType, true);
            if (placeType == Material.COBWEB || placeType == Material.LAVA) {
                match.getArena().getHazardIndex().addIfHazard(targetBlock);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Nullable
    private Location relativeTarget(@NotNull Player bot, @NotNull BotAction action) {
        double dx = finiteOrZero(action.useTargetDx());
        double dy = finiteOrZero(action.useTargetDy());
        double dz = finiteOrZero(action.useTargetDz());
        if (Math.abs(dx) < 1e-4 && Math.abs(dy) < 1e-4 && Math.abs(dz) < 1e-4) {
            return null;
        }
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length > 6.0) {
            double scale = 6.0 / length;
            dx *= scale;
            dy *= scale;
            dz *= scale;
        }
        Location loc = bot.getLocation();
        if (loc.getWorld() == null) {
            return null;
        }
        return new Location(loc.getWorld(), loc.getX() + dx, loc.getY() + dy, loc.getZ() + dz);
    }

    public static boolean isCrystalBase(@NotNull Material type) {
        return type == Material.OBSIDIAN || type == Material.BEDROCK
                || type == Material.CRYING_OBSIDIAN || type == Material.RESPAWN_ANCHOR;
    }

    private static boolean isReplaceableForPlacement(@NotNull Block block) {
        return block.isEmpty() || block.isLiquid() || block.isReplaceable();
    }

    private static boolean hasSolidNeighbor(@NotNull Block block) {
        BlockFace[] faces = {
                BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH,
                BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST
        };
        for (BlockFace face : faces) {
            if (block.getRelative(face).getType().isSolid()) {
                return true;
            }
        }
        return false;
    }

    private static boolean intersectsEntitySpace(@NotNull Block block, @Nullable Player player) {
        if (player == null) {
            return false;
        }
        Location loc = player.getLocation();
        int px = loc.getBlockX();
        int py = loc.getBlockY();
        int pz = loc.getBlockZ();
        int bx = block.getX();
        int by = block.getY();
        int bz = block.getZ();
        return bx == px && bz == pz && (by == py || by == py + 1);
    }

    @Nullable
    private static BlockFace faceFromId(int faceId) {
        return switch (faceId) {
            case 1 -> BlockFace.DOWN;
            case 2 -> BlockFace.UP;
            case 3 -> BlockFace.NORTH;
            case 4 -> BlockFace.SOUTH;
            case 5 -> BlockFace.WEST;
            case 6 -> BlockFace.EAST;
            default -> null;
        };
    }

    private static ItemStack consumeOne(@NotNull Player bot,
                                        @NotNull PlayerInventory inv,
                                        @NotNull EquipmentSlot hand,
                                        @NotNull ItemStack stack) {
        ItemStack consumed = stack.clone();
        consumed.setAmount(1);
        if (bot.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            return consumed;
        }
        if (stack.getAmount() <= 1) {
            if (hand == EquipmentSlot.HAND) {
                inv.setItemInMainHand(new ItemStack(Material.AIR));
            } else {
                inv.setItemInOffHand(new ItemStack(Material.AIR));
            }
        } else {
            stack.setAmount(stack.getAmount() - 1);
            if (hand == EquipmentSlot.HAND) {
                inv.setItemInMainHand(stack);
            } else {
                inv.setItemInOffHand(stack);
            }
        }
        return consumed;
    }

    public static boolean isConsumable(@Nullable Material type) {
        if (type == null || type.isAir()) {
            return false;
        }
        if (type == Material.GOLDEN_APPLE || type == Material.ENCHANTED_GOLDEN_APPLE) {
            return true;
        }
        if (type == Material.POTION) {
            return true;
        }
        try {
            return type.isEdible();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean needsConsumable(@NotNull Player bot, @Nullable Material type) {
        if (type == null || type.isAir()) {
            return false;
        }
        double maxHealth = maxHealth(bot);
        if (type == Material.GOLDEN_APPLE || type == Material.ENCHANTED_GOLDEN_APPLE) {
            return bot.getHealth() < maxHealth - 0.01;
        }
        if (type == Material.POTION) {
            return true;
        }
        return bot.getFoodLevel() < 20;
    }

    public static double maxHealth(@NotNull Player bot) {
        AttributeInstance attribute = bot.getAttribute(Attribute.MAX_HEALTH);
        return attribute != null ? attribute.getValue() : 20.0;
    }

    // ------------------------------------------------------------------
    // Attack
    // ------------------------------------------------------------------

    private String applyFinalAttack(@NotNull Player bot, @NotNull Player target) {
        if (suppressAttack) {
            return "blocked_module_suppress";
        }
        if (healing || (bot.hasActiveItem() && isConsumable(
                bot.getActiveItem() != null ? bot.getActiveItem().getType() : Material.AIR))) {
            return "blocked_active_consumable";
        }
        // Central melee weapon guard: utility/food/throwable items may never be
        // used for a standard melee swing. Abort this tick and force-swap to the
        // best weapon (bypasses the 7-tick hotbar hysteresis).
        ItemStack meleeHeld = bot.getInventory().getItemInMainHand();
        Material meleeHeldType = meleeHeld == null ? Material.AIR : meleeHeld.getType();
        if (SkillConditions.blocksMeleeSwing(meleeHeldType)) {
            restoreBestCombatWeapon(bot);
            return "blocked_nonweapon_swap(held=" + meleeHeldType.name() + ")";
        }
        attackAttempts++;
        Location botLoc = bot.getLocation();
        Location targetLoc = target.getLocation();
        if (botLoc.getWorld() != targetLoc.getWorld()) {
            return "blocked_world";
        }
        double distSq = botLoc.distanceSquared(targetLoc);
        double maxLocationReach = ATTACK_LOCATION_REACH + ATTACK_REACH_EPSILON;
        if (distSq > maxLocationReach * maxLocationReach) {
            noteWaste();
            return "blocked_location_reach(dist=" + fmt(distSq == 0 ? 0 : Math.sqrt(distSq))
                    + " max=" + fmt(maxLocationReach) + ")";
        }
        Location eye = bot.getEyeLocation();
        Location targetCenter = targetLoc.clone().add(0.0, target.getHeight() * 0.5, 0.0);
        double eyeDistSq = eye.distanceSquared(targetCenter);
        double maxEyeReach = ATTACK_EYE_REACH + ATTACK_REACH_EPSILON;
        if (eyeDistSq > maxEyeReach * maxEyeReach) {
            noteWaste();
            return "blocked_eye_reach(eyeDist=" + fmt(Math.sqrt(eyeDistSq))
                    + " max=" + fmt(maxEyeReach) + ")";
        }
        if (!bot.hasLineOfSight(target)) {
            noteWaste();
            return "blocked_no_los";
        }
        Vector toTarget = targetCenter.toVector().subtract(eye.toVector());
        if (toTarget.lengthSquared() > 1e-6) {
            double facing = eye.getDirection().dot(toTarget.normalize());
            if (facing < ATTACK_MIN_FACING_DOT) {
                noteWaste();
                return "blocked_facing(dot=" + fmt(facing) + " min=" + ATTACK_MIN_FACING_DOT + ")";
            }
        }
        double cooldown = bot.getAttackCooldown();
        float minCooldown = tier.minAttackCooldown();
        if (cooldown < minCooldown) {
            return "blocked_cooldown(cd=" + fmt(cooldown) + " min=" + fmt(minCooldown) + ")";
        }
        if (isHolding(Material.MACE) && (!bot.isOnGround() || bot.getFallDistance() > 1.5f)) {
            lastMaceSmashTick = tickCounter;
        }
        bot.swingMainHand();
        bot.attack(target);
        attackExecuted++;
        attackExecutedLastTick = true;
        return "executed(cd=" + fmt(cooldown) + ")";
    }

    // ------------------------------------------------------------------
    // Extended skill helpers & shared safeguards
    // ------------------------------------------------------------------

    /**
     * Force-swaps (bypassing hotbar hysteresis) to the best combat weapon:
     * airborne MACE, then SWORD > AXE > SPEAR/TRIDENT; Mace is only a grounded
     * fallback when no better weapon exists.
     */
    public boolean restoreBestCombatWeapon(@NotNull Player bot) {
        boolean airborne = !bot.isOnGround();
        PlayerInventory inv = bot.getInventory();
        Material best = null;
        int bestPriority = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            int priority = SkillConditions.weaponPriority(stack.getType(), airborne);
            if (priority > bestPriority) {
                bestPriority = priority;
                best = stack.getType();
            }
        }
        if (best == null) {
            return false;
        }
        Material target = best;
        ItemStack current = inv.getItemInMainHand();
        if (current != null && current.getType() == target) {
            lockHotbar();
            return true;
        }
        return swapToMaterial(target);
    }

    /** True when the chest slot currently holds an Elytra. */
    public static boolean isWearingElytra(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        try {
            PlayerInventory inv = player.getInventory();
            ItemStack chest = inv != null ? inv.getChestplate() : null;
            return chest != null && chest.getType() == Material.ELYTRA;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isWearingElytra() {
        return isWearingElytra(bot);
    }

    /** True when the arena ceiling is close enough that aerial launches are risky. */
    public boolean isNearArenaCeiling() {
        try {
            if (bot == null || match == null || match.getArena() == null) {
                return false;
            }
            ArenaBounds bounds = match.getArena().getBounds();
            if (bounds == null || bot.getLocation() == null) {
                return false;
            }
            return bot.getLocation().getY() > bounds.getMaxY() - 3.0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when the bot is pinned against two arena walls (a corner). */
    public boolean isNearArenaCorner() {
        try {
            if (bot == null || match == null || match.getArena() == null) {
                return false;
            }
            ArenaBounds bounds = match.getArena().getBounds();
            if (bounds == null || bot.getLocation() == null) {
                return false;
            }
            Location loc = bot.getLocation();
            boolean nearX = loc.getX() - bounds.getMinX() <= 1.5
                    || bounds.getMaxX() - loc.getX() <= 1.5;
            boolean nearZ = loc.getZ() - bounds.getMinZ() <= 1.5
                    || bounds.getMaxZ() - loc.getZ() <= 1.5;
            return nearX && nearZ;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Force-swaps the best Chestplate from inventory/hotbar into the chest
     * slot when the bot is currently wearing an Elytra. The Elytra is kept in
     * the freed inventory slot so it can be re-equipped on a later glide.
     */
    public boolean restoreBestChestplate() {
        return restoreBestChestplate(bot);
    }

    public boolean restoreBestChestplate(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        PlayerInventory inv;
        ItemStack chest;
        try {
            inv = player.getInventory();
            if (inv == null) {
                return false;
            }
            chest = inv.getChestplate();
        } catch (Throwable ignored) {
            return false;
        }
        if (chest == null || chest.getType() != Material.ELYTRA) {
            return false;
        }
        int bestSlot = -1;
        int bestRank = -1;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            int rank = chestplateRank(stack.getType());
            if (rank > bestRank) {
                bestRank = rank;
                bestSlot = slot;
            }
        }
        if (bestSlot < 0) {
            return false;
        }
        ItemStack stack = inv.getItem(bestSlot);
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        ItemStack equipped = stack.clone();
        equipped.setAmount(1);
        ItemStack elytra = chest.clone();
        elytra.setAmount(1);
        if (stack.getAmount() > 1) {
            ItemStack remainder = stack.clone();
            remainder.setAmount(stack.getAmount() - 1);
            inv.setItem(bestSlot, remainder);
            int emptySlot = -1;
            for (int slot = 0; slot < 36; slot++) {
                ItemStack candidate = inv.getItem(slot);
                if (candidate == null || candidate.getType().isAir()) {
                    emptySlot = slot;
                    break;
                }
            }
            if (emptySlot >= 0) {
                inv.setItem(emptySlot, elytra);
            }
        } else {
            inv.setItem(bestSlot, elytra);
        }
        inv.setChestplate(equipped);
        syncEquipment(player);
        return true;
    }

    private static int chestplateRank(@NotNull Material type) {
        if (type == Material.NETHERITE_CHESTPLATE) return 60;
        if (type == Material.DIAMOND_CHESTPLATE) return 50;
        if (type == Material.IRON_CHESTPLATE) return 40;
        if (type == Material.CHAINMAIL_CHESTPLATE) return 30;
        if (type == Material.GOLDEN_CHESTPLATE) return 20;
        if (type == Material.LEATHER_CHESTPLATE) return 10;
        return -1;
    }

    /**
     * Global chestplate guard: outside an active, committed ELYTRA_MACE glide
     * (or while grounded/not gliding), immediately restore the best
     * Chestplate so the bot never trades hits wearing an Elytra.
     */
    public boolean enforceChestplateGuard(@Nullable Player player) {
        if (player == null || !isWearingElytra(player)) {
            return false;
        }
        boolean activeElytra = activeSkill != null
                && activeSkill.id() == CombatSkillId.ELYTRA_MACE;
        boolean committedGlide = false;
        if (activeElytra) {
            boolean allowedState = "TAKEOFF_BOOST".equals(moduleState)
                    || "DIVE_TRACK".equals(moduleState)
                    || "STUN_CHECK".equals(moduleState);
            boolean airborneOrGliding = false;
            boolean descending = false;
            try {
                airborneOrGliding = !player.isOnGround() || player.isGliding();
                org.bukkit.util.Vector velocity = player.getVelocity();
                descending = velocity != null && velocity.getY() <= 0.05;
            } catch (Throwable ignored) {
            }
            boolean takeoffGrace = "TAKEOFF_BOOST".equals(moduleState)
                    && tickCounter - lastElytraEquipTick <= 8L;
            // In the dive, once descending, restore the Chestplate immediately.
            boolean descentProtected = "DIVE_TRACK".equals(moduleState) && descending;
            committedGlide = allowedState && !descentProtected
                    && (airborneOrGliding || takeoffGrace);
        }
        if (committedGlide) {
            return false;
        }
        return restoreBestChestplate(player);
    }

    /** Swaps the Elytra into the chestplate slot if it is in the inventory. */
    public boolean equipElytra() {
        PlayerInventory inv = bot.getInventory();
        ItemStack chest = inv.getChestplate();
        if (chest != null && chest.getType() == Material.ELYTRA) {
            lastElytraEquipTick = tickCounter;
            return true;
        }
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack != null && stack.getType() == Material.ELYTRA) {
                ItemStack elytra = stack.clone();
                elytra.setAmount(1);
                if (stack.getAmount() > 1) {
                    ItemStack rest = stack.clone();
                    rest.setAmount(stack.getAmount() - 1);
                    inv.setItem(slot, rest);
                } else {
                    ItemStack oldChest = chest == null ? new ItemStack(Material.AIR) : chest.clone();
                    inv.setItem(slot, oldChest);
                }
                inv.setChestplate(elytra);
                lastElytraEquipTick = tickCounter;
                syncEquipment(bot);
                return true;
            }
        }
        return false;
    }

    /** Consumes and launches a held Firework Rocket as an Elytra boost. */
    public boolean useFireworkBoost() {
        if (!isHolding(Material.FIREWORK_ROCKET)) {
            return false;
        }
        PlayerInventory inv = bot.getInventory();
        ItemStack held = inv.getItemInMainHand();
        if (held == null || held.getType() != Material.FIREWORK_ROCKET) {
            return false;
        }
        ItemStack one = held.clone();
        one.setAmount(1);
        try {
            bot.boostElytra(one);
        } catch (Throwable ignored) {
            return false;
        }
        consumeHeldOne();
        syncEquipment(bot);
        markItemHandled();
        return true;
    }

    /** Defensive pearl launch along an explicit yaw/pitch (pitch away). */
    public boolean throwPearlAlong(float yaw, float pitch) {
        return throwPearlAlong(yaw, pitch, PearlIntent.ESCAPE_LOW_HP);
    }

    /** Context-checked Ender Pearl throw along an explicit look direction. */
    public boolean throwPearlAlong(float yaw, float pitch, @NotNull PearlIntent intent) {
        if (!isHolding(Material.ENDER_PEARL) || !canThrowPearl(intent)) {
            return false;
        }
        lookImmediate(yaw, (float) clamp(pitch, -90.0, 90.0));
        consumeHeldOne();
        try {
            bot.launchProjectile(EnderPearl.class);
        } catch (Throwable ignored) {
            return false;
        }
        onPearlThrown(intent);
        return true;
    }

    private void onPearlThrown(@NotNull PearlIntent intent) {
        pearlsThrown++;
        lastPearlReason = intent.reason;
        if (intent.aggressive) {
            lastAggressivePearlTick = tickCounter;
            aggressivePearlNeedsDamage = true;
            lastAggressivePearlTargetHp = target != null && target.isValid()
                    ? target.getHealth() : 0.0;
        } else if (intent == PearlIntent.ESCAPE_LOW_HP) {
            lastDefensivePearlTick = tickCounter;
        }
        double dist = 0.0;
        double hp = 0.0;
        try {
            if (bot != null && target != null && target.isValid()
                    && bot.getWorld() == target.getWorld()) {
                dist = bot.getLocation().distance(target.getLocation());
            }
            if (bot != null) {
                hp = bot.getHealth();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (plugin != null && plugin.getLogger() != null) {
                plugin.getLogger().info("BOTDBG pearl_throw tick=" + tickCounter
                        + " reason=" + intent.reason
                        + " dist=" + fmt(dist) + " hp=" + fmt(hp));
            }
        } catch (Throwable ignored) {
        }
        bot.swingMainHand();
        syncEquipment(bot);
        markItemHandled();
    }

    public boolean canThrowDefensivePearl() {
        return tickCounter - lastDefensivePearlTick >= DEFENSIVE_PEARL_COOLDOWN_TICKS;
    }

    public boolean canThrowAggressivePearl() {
        long since = tickCounter - lastAggressivePearlTick;
        if (since < AGGRESSIVE_PEARL_COOLDOWN_TICKS) {
            return false;
        }
        // Spam guard: a second aggressive pearl without intervening damage
        // waits twice the cooldown so pearls are not dumped blindly.
        return !aggressivePearlNeedsDamage
                || since >= AGGRESSIVE_PEARL_COOLDOWN_TICKS * 2L;
    }

    public boolean canThrowPearl(@NotNull PearlIntent intent) {
        return switch (intent) {
            case ESCAPE_LOW_HP -> canThrowDefensivePearl();
            case FLASH_CRYSTAL, FLASH_ANCHOR, PEARL_MACE -> canThrowAggressivePearl();
            case PEARL_CATCH -> true;
        };
    }

    @NotNull
    public String lastPearlReason() {
        return lastPearlReason;
    }

    public boolean isRetreatingOrHealing() {
        return retreating || healing || wasRetreating || wasHealing;
    }

    public boolean hasOffhandTotem() {
        try {
            ItemStack off = bot.getInventory().getItemInOffHand();
            return off != null && off.getType() == Material.TOTEM_OF_UNDYING;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isWindChargeOnCooldown() {
        int interval = Math.max(SkillConditions.WIND_CHARGE_MIN_INTERVAL_TICKS,
                tier != null ? tier.windChargeCooldownTicks() : 0);
        if (tickCounter - lastWindChargeThrowTick < Math.max(1, interval)) {
            return true;
        }
        try {
            if (bot != null && bot.getCooldown(Material.WIND_CHARGE) > 0) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @NotNull
    public String lastWindChargeReason() {
        return lastWindChargeReason;
    }

    public boolean canReenterGapple() {
        return tickCounter >= healReentryUntilTick;
    }

    public void markGappleCooldown() {
        healReentryUntilTick = tickCounter + GAPPLE_REENTRY_COOLDOWN_TICKS;
    }

    private static boolean isGapple(@Nullable Material type) {
        return type == Material.GOLDEN_APPLE || type == Material.ENCHANTED_GOLDEN_APPLE;
    }

    /**
     * True when an active healing consume must stop immediately: HP reached
     * the safe threshold (16) or melee threat closed in without cover/pearl.
     */
    public boolean shouldStopHealingConsume(@NotNull Player player) {
        if (!player.hasActiveItem()) {
            return false;
        }
        ItemStack active = player.getActiveItem();
        if (active == null || player.getActiveItemHand() != EquipmentSlot.HAND
                || !isConsumable(active.getType())) {
            return false;
        }
        if (player.getHealth() >= RETREAT_HEAL_SAFE_HP - 1e-6) {
            return true;
        }
        return isHealThreatened(player);
    }

    public boolean isHealThreatened(@NotNull Player player) {
        if (target == null || !target.isValid() || target.isDead()) {
            return false;
        }
        try {
            if (player.getWorld() != target.getWorld()) {
                return false;
            }
            double dist = player.getLocation().distance(target.getLocation());
            if (dist >= MELEE_THREAT_RANGE) {
                return false;
            }
            // Cover (no line of sight) or a pearl to escape makes eating safe.
            return player.hasLineOfSight(target) && !hasMaterial(Material.ENDER_PEARL);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Stops a heal consume immediately, set re-entry cooldown and force weapon. */
    public boolean cancelHealConsume(@NotNull Player player) {
        if (!player.hasActiveItem()) {
            return false;
        }
        ItemStack active = player.getActiveItem();
        Material type = active != null ? active.getType() : Material.AIR;
        if (player.getActiveItemHand() != EquipmentSlot.HAND || !isConsumable(type)) {
            return false;
        }
        player.clearActiveItem();
        activeItemStartTick = 0;
        activeHealConsumeType = null;
        if (isGapple(type)) {
            markGappleCooldown();
        }
        restoreBestCombatWeapon(player);
        lockHotbar();
        return true;
    }

    /** Loads/launches a held Bow or Crossbow arrow toward a point. */
    public boolean shootArrowAt(@NotNull Location aimPoint, boolean crossbow) {
        Material weapon = crossbow ? Material.CROSSBOW : Material.BOW;
        if (!isHolding(weapon) || !consumeInventoryItem(Material.ARROW, Material.SPECTRAL_ARROW, Material.TIPPED_ARROW)) {
            return false;
        }
        float[] aim = aimToward(bot.getEyeLocation(), aimPoint);
        lookImmediate(aim[0], aim[1]);
        try {
            Arrow arrow = bot.launchProjectile(Arrow.class);
            if (arrow != null) {
                Vector direction = aimPoint.toVector().subtract(bot.getEyeLocation().toVector());
                if (direction.lengthSquared() > 1e-6) {
                    direction.normalize().multiply(Math.max(2.2, Math.min(4.0, aimPoint.distance(bot.getEyeLocation()) * 0.25)));
                    arrow.setVelocity(direction);
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
        bot.swingMainHand();
        syncEquipment(bot);
        markItemHandled();
        return true;
    }

    private boolean consumeInventoryItem(@NotNull Material... types) {
        if (bot.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            return true;
        }
        PlayerInventory inv = bot.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            for (Material type : types) {
                if (stack.getType() == type) {
                    if (stack.getAmount() <= 1) {
                        inv.setItem(i, i == inv.getHeldItemSlot()
                                ? new ItemStack(Material.AIR) : null);
                    } else {
                        stack.setAmount(stack.getAmount() - 1);
                        inv.setItem(i, stack);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Explosive offhand / Totem double-hand guard: while an opponent-owned End
     * Crystal, charged Respawn Anchor or TNT Minecart sits within 6 blocks and
     * the bot carries a Totem, temporarily force the Totem into the offhand.
     */
    private void updateTotemHazardGuard(@NotNull Player bot) {
        boolean hazard = hasNearbyExplosiveHazard(bot);
        PlayerInventory inv = bot.getInventory();
        if (hazard) {
            if (totemGuardActive) {
                return;
            }
            ItemStack off = inv.getItemInOffHand();
            if (off != null && off.getType() == Material.TOTEM_OF_UNDYING) {
                totemGuardActive = true;
                return;
            }
            int totemSlot = findInventorySlot(inv, Material.TOTEM_OF_UNDYING);
            if (totemSlot < 0) {
                return;
            }
            ItemStack totem = inv.getItem(totemSlot);
            if (totem == null) {
                return;
            }
            totemGuardOldOffHand = off == null ? new ItemStack(Material.AIR) : off.clone();
            totemGuardTotemSourceSlot = totemSlot;
            inv.setItemInOffHand(totem.clone());
            inv.setItem(totemSlot, totemGuardOldOffHand.clone());
            totemGuardActive = true;
            syncEquipment(bot);
            return;
        }
        if (!totemGuardActive) {
            return;
        }
        totemGuardActive = false;
        ItemStack off = inv.getItemInOffHand();
        boolean offTotem = off != null && off.getType() == Material.TOTEM_OF_UNDYING;
        ItemStack oldOff = totemGuardOldOffHand;
        int sourceSlot = totemGuardTotemSourceSlot;
        if (offTotem && oldOff != null && oldOff.getType() != Material.AIR) {
            inv.setItemInOffHand(oldOff.clone());
            int slot = sourceSlot;
            if (slot < 0 || slot >= 36) {
                slot = findEmptySlot(inv);
            }
            if (slot >= 0) {
                ItemStack current = inv.getItem(slot);
                if (current == null || current.getType().isAir()) {
                    inv.setItem(slot, off.clone());
                } else {
                    int empty = findEmptySlot(inv);
                    if (empty >= 0) {
                        inv.setItem(empty, off.clone());
                    }
                }
            }
        } else if (!offTotem && oldOff != null && oldOff.getType() != Material.AIR) {
            // The temporary Totem popped; restore the original offhand item.
            inv.setItemInOffHand(oldOff.clone());
        }
        totemGuardOldOffHand = null;
        totemGuardTotemSourceSlot = -1;
        syncEquipment(bot);
    }

    private boolean hasNearbyExplosiveHazard(@NotNull Player bot) {
        Location loc = bot.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return false;
        }
        try {
            for (Entity entity : world.getNearbyEntities(loc, 6.0, 6.0, 6.0)) {
                if (entity instanceof EnderCrystal || entity instanceof ExplosiveMinecart) {
                    if (entity.isValid() && !entity.isDead()
                            && entity.getLocation().distanceSquared(loc) <= 36.0) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                if (dx * dx + dz * dz > 36) {
                    continue;
                }
                for (int dy = -2; dy <= 3; dy++) {
                    Block block = world.getBlockAt(bx + dx, by + dy, bz + dz);
                    if (block.getType() != Material.RESPAWN_ANCHOR) {
                        continue;
                    }
                    try {
                        if (block.getBlockData() instanceof RespawnAnchor anchor
                                && anchor.getCharges() > 0) {
                            return true;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return false;
    }

    private static int findInventorySlot(@NotNull PlayerInventory inv, @NotNull Material type) {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && stack.getType() == type) {
                return i;
            }
        }
        return -1;
    }

    private static int findEmptySlot(@NotNull PlayerInventory inv) {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) {
                return i;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // Equipment sync / math helpers
    // ------------------------------------------------------------------

    private void noteWaste() {
        if (activeSkill != null && !episodeLandedSuccess && !isNormalSetupState(moduleState)) {
            episodeWastePenalty = Math.min(MAX_EPISODE_WASTE_PENALTY,
                    episodeWastePenalty + 0.25);
        }
    }

    /** Boost/swap/setup phases are normal macro steps, never wasted attempts. */
    private static boolean isNormalSetupState(@Nullable String state) {
        if (state == null) {
            return false;
        }
        return switch (state) {
            case "TAKEOFF_BOOST", "DIVE_TRACK", "CHESTPLATE_SWAP_OR_HOLD",
                 "AIR_TRACK", "PREP_DASH", "GAP_CLOSE", "PLACE_ANCHOR",
                 "CHARGE", "CHARGE_ANCHOR", "SAFE_BACKSTEP", "SAFE_ANCHOR_COVER",
                 "PLACE_OBSIDIAN", "PLACE_CRYSTAL", "AIM_THROW_PEARL", "WAIT_LAND" -> true;
            default -> false;
        };
    }

    private void syncEquipment(@NotNull Player bot) {
        Location loc = bot.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        PlayerInventory inv = bot.getInventory();
        ItemStack main = inv.getItemInMainHand();
        ItemStack off = inv.getItemInOffHand();
        for (Player viewer : world.getPlayers()) {
            if (viewer.getUniqueId().equals(bot.getUniqueId()) || !viewer.isOnline()) {
                continue;
            }
            if (viewer.getLocation().distanceSquared(loc) > 96.0 * 96.0) {
                continue;
            }
            try {
                viewer.sendEquipmentChange(bot, EquipmentSlot.HAND, main);
                viewer.sendEquipmentChange(bot, EquipmentSlot.OFF_HAND, off);
            } catch (Throwable ignored) {
            }
        }
    }

    public static double finite(double value) {
        return Double.isFinite(value) ? value : 0.0;
    }

    public static double finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0;
    }

    public static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return 0.0;
        }
        return Math.max(min, Math.min(max, value));
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static double wrapDegrees(double angle) {
        double wrapped = angle % 360.0;
        if (wrapped >= 180.0) {
            wrapped -= 360.0;
        }
        if (wrapped < -180.0) {
            wrapped += 360.0;
        }
        return wrapped;
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
