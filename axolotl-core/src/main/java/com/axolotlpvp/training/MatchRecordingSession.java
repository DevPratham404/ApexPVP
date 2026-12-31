package com.axolotlpvp.training;

import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.HazardIndex;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.match.types.BotMatch;
import com.axolotlpvp.match.types.SimulatedDuelMatch;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.Rank;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.entity.WindCharge;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.RayTraceResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

/**
 * Records one active human-vs-human match.
 *
 * <p>All methods run on the server thread. A row is finalized at the start of the
 * next tick, which pairs the observation captured at the beginning of a tick with
 * the actions that were reported by event listeners during that same tick.</p>
 */
final class MatchRecordingSession {

    /** Ticks without damage/place/use before recording pauses (10 seconds). */
    private static final int AFK_LIMIT_TICKS = 200;
    private static final double ENTITY_RADAR_RADIUS = 8.0;
    private static final double BLOCK_RADAR_RADIUS = 8.0;

    private final DuelDataRecorder recorder;
    private final Match match;
    private final Kit kit;
    private final ArenaInstance arena;

    private final Player[] players = new Player[2];
    private final UUID[] playerIds = new UUID[2];
    private final String[] ranks = new String[2];
    private final int[] elos = new int[2];
    private final int[] fileIds = new int[2];
    /** Which participant indices produce CSV rows. Practice bots do not. */
    private final boolean[] recordRow = {true, true};

    private final PlayerTickState[] obs = {
            new PlayerTickState(), new PlayerTickState()
    };
    private final PendingActions[] pending = {
            new PendingActions(), new PendingActions()
    };

    private final StringBuilder row = new StringBuilder(768);
    private final HazardIndex.Nearest nearest = new HazardIndex.Nearest();

    private final String matchIdString;
    private final String kitId;
    private final String mode;
    private final String arenaId;
    private final String arenaInstance;

    private final boolean radarEntities;
    private final boolean radarBlocks;

    private final int startTick;
    private final long startMillis;
    private int lastCapturedTick;
    private int lastFinalizedTick;
    private int lastActivityTick;
    private int segment;
    private boolean paused;
    private boolean finished;
    private long ticksRecorded;
    private long droppedTicks;

    MatchRecordingSession(@NotNull DuelDataRecorder recorder,
                          @NotNull Match match,
                          int startTick) {
        this.recorder = recorder;
        this.match = match;
        this.kit = match.getKit();
        this.arena = match.getArena();
        this.matchIdString = match.getMatchId().toString();
        this.kitId = kit.getId();
        this.mode = match.getClass().getSimpleName();
        this.arenaId = arena.getTemplate().getId();
        this.arenaInstance = arena.getInstanceIdentifier();
        this.startTick = startTick;
        this.lastCapturedTick = startTick;
        this.lastFinalizedTick = startTick - 1;
        this.lastActivityTick = startTick;
        this.startMillis = System.currentTimeMillis();

        KitCapabilities caps = kit.getCapabilities();
        this.radarEntities = caps.entityRadar();
        this.radarBlocks = caps.blockRadar();

        // Practice matches (/practice and simulated duels) have exactly one human.
        // Keep the bot as the opponent observation, but never write bot rows into
        // the human behavior-cloning dataset.
        boolean practice = match instanceof BotMatch || match instanceof SimulatedDuelMatch;
        this.recordRow[0] = true;
        this.recordRow[1] = !practice;

        for (MatchParticipant participant : match.getParticipants()) {
            int index = participant.getTeamIndex();
            if (index != 0 && index != 1) {
                continue;
            }
            playerIds[index] = participant.getUuid();
            players[index] = resolvePlayer(participant.getUuid());

            PlayerProfile profile = recorder.getPlugin().getProfileManager()
                    .getProfile(participant.getUuid());
            Rank rank = profile != null ? profile.getRank() : null;
            ranks[index] = rank != null ? rank.name().toLowerCase() : "unranked";
            elos[index] = profile != null ? profile.getElo() : 0;
            fileIds[index] = recordRow[index] ? recorder.fileId(kitId, ranks[index]) : -1;
        }

        captureAll(startTick);
    }

    @Nullable
    private static Player resolvePlayer(@NotNull UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null) {
            return player;
        }
        // Citizens practice bots are real player entities but are not in the
        // server's online-player list, so fall back to the world entity lookup.
        Entity entity = Bukkit.getEntity(uuid);
        return entity instanceof Player bot ? bot : null;
    }

    boolean isValid() {
        // Practice matches only need the human; the bot is optional.
        return players[0] != null && (players[1] != null || !recordRow[1])
                && kit != null && arena != null;
    }

    @Nullable
    Player getPlayer(int teamIndex) {
        return teamIndex == 0 || teamIndex == 1 ? players[teamIndex] : null;
    }

    @NotNull
    Match getMatch() {
        return match;
    }

    @NotNull
    String getKitId() {
        return kitId;
    }

    /**
     * Advances the recording clock. Must be called once per server tick while the
     * match is active.
     */
    void tick(int serverTick) {
        if (serverTick <= lastCapturedTick) {
            return;
        }
        finalizeTick(serverTick - 1);
        captureAll(serverTick);
        lastCapturedTick = serverTick;
    }

    private void captureAll(int serverTick) {
        for (int i = 0; i < 2; i++) {
            Player player = players[i];
            if (player == null) {
                continue;
            }
            PendingActions p = pending[i];
            p.reset();
            p.tick = serverTick;
            capture(i, player);
        }
    }

    private void capture(int index, @NotNull Player player) {
        ObservationExtractor.captureState(
                obs[index], player, players[1 - index], kit, arena, nearest);
    }

    private void finalizeTick(int tick) {
        if (tick <= lastFinalizedTick) {
            return;
        }
        lastFinalizedTick = tick;

        // Only actions from recorded participants count as activity. A practice bot
        // moving or swinging must not keep an AFK human's match recording alive.
        boolean activity = false;
        for (int i = 0; i < 2; i++) {
            if (recordRow[i] && pending[i].activity) {
                activity = true;
                break;
            }
        }
        if (activity) {
            lastActivityTick = tick;
        }
        if (tick - lastActivityTick > AFK_LIMIT_TICKS) {
            paused = true;
            return;
        }
        if (paused) {
            paused = false;
            segment++;
        }

        ticksRecorded++;
        int needed = 0;
        for (int i = 0; i < 2; i++) {
            if (recordRow[i] && players[i] != null && fileIds[i] >= 0) {
                needed++;
            }
        }
        if (needed == 0) {
            return;
        }
        if (!recorder.hasCapacity(needed)) {
            // Drop the whole tick so a match never has only one side of a frame.
            droppedTicks++;
            return;
        }
        for (int i = 0; i < 2; i++) {
            if (!recordRow[i] || players[i] == null || fileIds[i] < 0) {
                continue;
            }
            formatRow(i, tick);
            recorder.enqueue(fileIds[i], row);
        }
    }

    private void formatRow(int index, int tick) {
        Player self = players[index];
        Player enemy = players[1 - index];
        PlayerTickState s = obs[index];
        PlayerTickState e = obs[1 - index];
        PendingActions actions = pending[index];
        StringBuilder sb = row;
        sb.setLength(0);

        sb.append(matchIdString).append(',')
                .append(tick).append(',')
                .append(kitId).append(',')
                .append(ranks[index]).append(',')
                .append(elos[index]).append(',')
                .append(index).append(',')
                .append(1 - index).append(',');

        appendFixed(sb, s.dx, 4); sb.append(',');
        appendFixed(sb, s.dy, 4); sb.append(',');
        appendFixed(sb, s.dz, 4); sb.append(',');
        appendFixed(sb, s.dvx, 5); sb.append(',');
        appendFixed(sb, s.dvy, 5); sb.append(',');
        appendFixed(sb, s.dvz, 5); sb.append(',');
        appendFixed(sb, s.targetYawDelta, 4); sb.append(',');
        appendFixed(sb, s.targetPitchDelta, 4); sb.append(',');
        appendFixed(sb, s.selfFallDist, 4); sb.append(',');
        appendFixed(sb, e.selfFallDist, 4); sb.append(',');
        appendFixed(sb, s.selfVx, 5); sb.append(',');
        appendFixed(sb, s.selfVy, 5); sb.append(',');
        appendFixed(sb, s.selfVz, 5); sb.append(',');
        appendFixed(sb, s.selfYaw, 3); sb.append(',');
        appendFixed(sb, s.selfPitch, 3); sb.append(',');

        appendFixed(sb, s.selfHp, 3); sb.append(',');
        appendFixed(sb, s.enemyHp, 3); sb.append(',');
        appendBool(sb, s.selfGround); sb.append(',');
        appendBool(sb, s.enemyGround); sb.append(',');
        appendBool(sb, s.selfRiptiding); sb.append(',');
        appendBool(sb, s.enemyRiptiding); sb.append(',');
        appendBool(sb, s.selfGliding); sb.append(',');
        appendBool(sb, s.enemyGliding); sb.append(',');
        appendFixed(sb, s.attackCooldown, 4); sb.append(',');
        appendBool(sb, s.selfUsingItem); sb.append(',');
        appendBool(sb, s.enemyUsingItem); sb.append(',');
        sb.append(s.selfNoDamageTicks).append(',');
        sb.append(s.enemyNoDamageTicks).append(',');
        sb.append(s.selfFood).append(',');
        appendFixed(sb, s.selfSaturation, 3); sb.append(',');
        appendFixed(sb, s.selfArmorPoints, 3); sb.append(',');
        appendFixed(sb, s.selfToughness, 3); sb.append(',');
        appendBool(sb, s.selfBlocking); sb.append(',');
        appendBool(sb, s.enemyBlocking); sb.append(',');
        sb.append(s.selfActiveItemUsedTime).append(',');
        sb.append(s.selfActiveItemRemainingTime).append(',');
        sb.append(s.selfPearlCooldown).append(',');
        sb.append(s.selfGappleCooldown).append(',');
        sb.append(s.selfMainItemCooldown).append(',');
        sb.append(s.selfEffectMask).append(',');
        sb.append(s.enemyEffectMask).append(',');
        appendBool(sb, s.selfSprinting); sb.append(',');
        appendBool(sb, s.enemySprinting); sb.append(',');
        appendBool(sb, s.selfOnFire); sb.append(',');
        appendBool(sb, s.enemyOnFire); sb.append(',');

        sb.append(s.selfMainItem).append(',');
        sb.append(s.enemyMainItem).append(',');
        sb.append(s.selfOffhandItem).append(',');
        sb.append(s.enemyOffhandItem).append(',');

        sb.append(s.nearHazardType).append(',');
        appendFixed(sb, s.nearHazardDx, 4); sb.append(',');
        appendFixed(sb, s.nearHazardDy, 4); sb.append(',');
        appendFixed(sb, s.nearHazardDz, 4); sb.append(',');
        appendBool(sb, s.lookingAtAnchorOrObsidian); sb.append(',');
        appendBool(sb, s.selfInCobwebOrLiquid); sb.append(',');
        appendBool(sb, s.enemyVisible); sb.append(',');
        sb.append(s.selfFeetBlock).append(',');
        sb.append(s.enemyFeetBlock).append(',');

        double currentYaw = self != null ? self.getLocation().getYaw() : s.selfYaw;
        double currentPitch = self != null ? self.getLocation().getPitch() : s.selfPitch;
        appendFixed(sb, ObservationExtractor.wrapDegrees(currentYaw - s.selfYaw), 4); sb.append(',');
        appendFixed(sb, currentPitch - s.selfPitch, 4); sb.append(',');

        sb.append(s.inputForward).append(',');
        sb.append(s.inputStrafe).append(',');
        appendBool(sb, actions.jump); sb.append(',');
        appendBool(sb, s.selfSprinting); sb.append(',');
        appendBool(sb, s.selfSneaking); sb.append(',');
        appendBool(sb, actions.attack); sb.append(',');
        appendBool(sb, actions.useItemOrPlace); sb.append(',');
        sb.append(self != null ? self.getInventory().getHeldItemSlot() : 0).append(',');
        appendBool(sb, actions.hit); sb.append(',');
        appendBool(sb, actions.crit); sb.append(',');
        appendFixed(sb, actions.damageDealt, 3); sb.append(',');
        appendFixed(sb, actions.damageTaken, 3); sb.append(',');

        if (actions.hasUseTarget) {
            appendFixed(sb, actions.useTargetX - s.selfX, 3); sb.append(',');
            appendFixed(sb, actions.useTargetY - s.selfY, 3); sb.append(',');
            appendFixed(sb, actions.useTargetZ - s.selfZ, 3); sb.append(',');
            sb.append(actions.useTargetFace).append(',');
            sb.append(actions.useTargetBlockType).append(',');
            sb.append(actions.useActionType).append(',');
        } else {
            sb.append("0,0,0,0,0,").append(actions.useActionType).append(',');
        }

        sb.append(segment);
    }

    // ------------------------------------------------------------------
    // Action hooks (called by TrainingDataListener on the server thread)
    // ------------------------------------------------------------------

    void onJump(@NotNull Player player) {
        PendingActions p = actionsFor(player);
        if (p != null) {
            p.jump = true;
        }
    }

    void onAttack(@NotNull Player player) {
        PendingActions p = actionsFor(player);
        if (p != null) {
            p.attack = true;
        }
    }

    void onUseItem(@NotNull Player player, int actionType) {
        PendingActions p = actionsFor(player);
        if (p != null) {
            p.useItemOrPlace = true;
            p.useActionType = actionType;
            p.activity = true;
        }
    }

    void onUseTarget(@NotNull Player player,
                     double x, double y, double z,
                     int faceId, int blockType, int actionType) {
        PendingActions p = actionsFor(player);
        if (p == null) {
            return;
        }
        p.useItemOrPlace = true;
        p.useActionType = actionType;
        p.hasUseTarget = true;
        p.useTargetX = x;
        p.useTargetY = y;
        p.useTargetZ = z;
        p.useTargetFace = faceId;
        p.useTargetBlockType = blockType;
        p.activity = true;
        p.activityNanos = System.nanoTime();
    }

    void onUseEntity(@NotNull Player player) {
        PendingActions p = actionsFor(player);
        if (p != null) {
            p.useItemOrPlace = true;
            p.useActionType = RecorderSchema.USE_ENTITY;
            p.activity = true;
        }
    }

    void onConsume(@NotNull Player player) {
        PendingActions p = actionsFor(player);
        if (p != null) {
            p.useItemOrPlace = true;
            p.useActionType = RecorderSchema.USE_CONSUME;
            p.activity = true;
        }
    }

    void onProjectile(@NotNull Player player) {
        PendingActions p = actionsFor(player);
        if (p != null) {
            p.useItemOrPlace = true;
            p.useActionType = RecorderSchema.USE_PROJECTILE;
            p.activity = true;
        }
    }

    void onDamageDealt(@NotNull Player attacker, double damage, boolean crit) {
        PendingActions p = actionsFor(attacker);
        if (p != null) {
            p.attack = true;
            p.hit = true;
            p.crit = crit;
            p.damageDealt += damage;
            p.activity = true;
        }
    }

    void onDamageTaken(@NotNull Player victim, double damage) {
        PendingActions p = actionsFor(victim);
        if (p != null) {
            p.damageTaken += damage;
            p.activity = true;
        }
    }

    @Nullable
    private PendingActions actionsFor(@NotNull Player player) {
        UUID id = player.getUniqueId();
        if (id.equals(playerIds[0])) {
            return pending[0];
        }
        if (id.equals(playerIds[1])) {
            return pending[1];
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Lifetime
    // ------------------------------------------------------------------

    void finish(boolean aborted) {
        if (finished) {
            return;
        }
        finished = true;
        if (lastFinalizedTick < lastCapturedTick) {
            finalizeTick(lastCapturedTick);
        }
        writeMeta(aborted);
        recorder.onSessionFinished(this);
    }

    private void writeMeta(boolean aborted) {
        StringBuilder sb = new StringBuilder(384);
        sb.append(RecorderSchema.SCHEMA_VERSION).append(',')
                .append(matchIdString).append(',')
                .append(Instant.ofEpochMilli(startMillis)).append(',')
                .append(Instant.ofEpochMilli(System.currentTimeMillis())).append(',')
                .append((System.currentTimeMillis() - startMillis) / 1000.0).append(',')
                .append(kitId).append(',')
                .append(arenaId).append(',')
                .append(arenaInstance).append(',')
                .append(mode).append(',');

        for (int i = 0; i < 2; i++) {
            UUID id = playerIds[i];
            Player player = players[i];
            sb.append(id != null ? id : "").append(',')
                    .append(player != null ? player.getName() : "").append(',')
                    .append(ranks[i] != null ? ranks[i] : "unranked").append(',')
                    .append(elos[i]).append(',');
        }

        int winner = match.getWinningTeamIndex();
        String winnerRole = winner == 0 || winner == 1
                ? Integer.toString(winner)
                : (winner == -1 ? "draw" : "unknown");
        sb.append(winnerRole).append(',')
                .append(ticksRecorded).append(',')
                .append(droppedTicks).append(',')
                .append(aborted ? 1 : 0);
        recorder.enqueueMeta(sb);
    }

    long getDroppedTicks() {
        return droppedTicks;
    }

    long getTicksRecorded() {
        return ticksRecorded;
    }

    // ------------------------------------------------------------------
    // Formatting helpers (no per-field allocation)
    // ------------------------------------------------------------------

    private static void appendBool(@NotNull StringBuilder sb, boolean value) {
        sb.append(value ? '1' : '0');
    }

    private static void appendFixed(@NotNull StringBuilder sb, double value, int decimals) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            sb.append('0');
            return;
        }
        long scale = 1L;
        for (int i = 0; i < decimals; i++) {
            scale *= 10L;
        }
        boolean negative = value < 0;
        long rounded = Math.round(Math.abs(value) * scale);
        long integerPart = rounded / scale;
        long fraction = rounded % scale;
        if (negative && (integerPart != 0 || fraction != 0)) {
            sb.append('-');
        }
        sb.append(integerPart);
        if (decimals == 0) {
            return;
        }
        sb.append('.');
        long divisor = scale / 10L;
        for (int i = 0; i < decimals; i++) {
            sb.append((char) ('0' + (fraction / divisor) % 10));
            divisor /= 10L;
        }
    }

    private static double armorValue(@NotNull Player player) {
        AttributeInstance instance = player.getAttribute(Attribute.ARMOR);
        return instance != null ? instance.getValue() : 0.0;
    }

    private static double toughnessValue(@NotNull Player player) {
        AttributeInstance instance = player.getAttribute(Attribute.ARMOR_TOUGHNESS);
        return instance != null ? instance.getValue() : 0.0;
    }
}
