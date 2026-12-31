package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchState;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * One synchronous, head-to-head active bot duel used by {@code /axelbot selfplay}.
 *
 * <p>Both fighters are real Citizens player NPCs driven by full
 * {@link OnnxBotController} + skill/hybrid runtimes. The match owns its tick
 * task, damage counters, NPC teardown, lingering-entity purge, and arena
 * rollback so sequential duels cannot leak entities or blocks.</p>
 */
public final class SelfPlayMatch extends Match {

    /** TPS threshold below which the duel pauses instead of adding more load. */
    public static final double MIN_HEALTHY_TPS = 18.0;

    private final BotTierProfile tierA;
    private final BotTierProfile tierB;
    private final int maxTicks;
    private final Consumer<SelfPlayResult> onFinished;

    @Nullable
    private NPC npcA;
    @Nullable
    private NPC npcB;
    @Nullable
    private Player botA;
    @Nullable
    private Player botB;
    @Nullable
    private OnnxBotController controllerA;
    @Nullable
    private OnnxBotController controllerB;
    @Nullable
    private BukkitTask tickTask;

    private int elapsedTicks;
    private double damageFromAToB;
    private double damageFromBToA;
    private boolean paused;
    private boolean pauseLogged;
    private boolean finished;

    public SelfPlayMatch(@NotNull AxolotlPvPPlugin plugin,
                         @NotNull ArenaInstance arena,
                         @NotNull Kit kit,
                         @NotNull BotTierProfile tierA,
                         @NotNull BotTierProfile tierB,
                         int maxTicks,
                         @NotNull Consumer<SelfPlayResult> onFinished) {
        super(plugin, arena, kit);
        this.tierA = tierA;
        this.tierB = tierB;
        this.maxTicks = Math.max(1, maxTicks);
        this.onFinished = onFinished;
    }

    @NotNull
    public BotTierProfile tierA() {
        return tierA;
    }

    @NotNull
    public BotTierProfile tierB() {
        return tierB;
    }

    public int elapsedTicks() {
        return elapsedTicks;
    }

    public boolean isPaused() {
        return paused;
    }

    public boolean isFinished() {
        return finished;
    }

    /** Live count of episodes already handed to the async recorders. */
    public long episodesSoFar() {
        return (controllerA != null ? controllerA.episodesRecorded() : 0L)
                + (controllerB != null ? controllerB.episodesRecorded() : 0L);
    }

    public int teamOf(@Nullable UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        if (botA != null && uuid.equals(botA.getUniqueId())) {
            return 0;
        }
        if (botB != null && uuid.equals(botB.getUniqueId())) {
            return 1;
        }
        return -1;
    }

    public boolean isDuelPlayer(@Nullable UUID uuid) {
        return teamOf(uuid) >= 0;
    }

    public synchronized void recordDamage(int attackerTeam, double amount) {
        if (finished || !(amount > 0.0) || !Double.isFinite(amount)) {
            return;
        }
        if (attackerTeam == 0) {
            damageFromAToB += amount;
        } else if (attackerTeam == 1) {
            damageFromBToA += amount;
        }
    }

    /**
     * Spawns both player NPCs, registers them as participants, and starts both
     * active controllers. Failures clean up partial resources and finish as a draw.
     */
    public void start() {
        try {
            state.set(MatchState.PREPARING);
            Location spawnA = arena.getTeamSpawn(0);
            Location spawnB = arena.getTeamSpawn(1);

            npcA = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER,
                    "SelfPlay_A_" + kit.getId() + "_" + tierA.id());
            npcA.setProtected(false);
            npcA.spawn(spawnA);
            if (!(npcA.getEntity() instanceof Player playerA)) {
                throw new IllegalStateException("selfplay bot A did not spawn as a Player");
            }
            botA = playerA;

            npcB = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER,
                    "SelfPlay_B_" + kit.getId() + "_" + tierB.id());
            npcB.setProtected(false);
            npcB.spawn(spawnB);
            if (!(npcB.getEntity() instanceof Player playerB)) {
                throw new IllegalStateException("selfplay bot B did not spawn as a Player");
            }
            botB = playerB;

            prepareFighter(playerA);
            prepareFighter(playerB);

            addParticipant(playerA, 0);
            addParticipant(playerB, 1);
            plugin.getMatchManager().registerMatch(this);
            plugin.getMatchManager().registerParticipant(npcA.getUniqueId(), this);
            plugin.getMatchManager().registerParticipant(npcB.getUniqueId(), this);

            state.set(MatchState.ACTIVE);
            this.startTime = System.currentTimeMillis();

            controllerA = new OnnxBotController(plugin, this, npcA, playerB, tierA);
            controllerB = new OnnxBotController(plugin, this, npcB, playerA, tierB);
            controllerA.start();
            controllerB.start();

            tickTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        } catch (Throwable t) {
            plugin.getLogger().warning("SELFPLAY duel failed to start (kit=" + kit.getId() + "): " + t);
            finish("start failed: " + t.getMessage(), -1);
        }
    }

    private void prepareFighter(@NotNull Player fighter) {
        fighter.setGameMode(GameMode.SURVIVAL);
        fighter.setInvulnerable(false);
        fighter.setFireTicks(0);
        fighter.setFallDistance(0.0f);
        fighter.setVelocity(new Vector(0, 0, 0));
        kit.apply(fighter, null);
        fighter.setFoodLevel(20);
        fighter.setSaturation(20.0f);
        double maxHealth = HybridCombatRuntime.maxHealth(fighter);
        if (maxHealth > 0.0 && Double.isFinite(maxHealth)) {
            fighter.setHealth(maxHealth);
        }
        fighter.setFallDistance(0.0f);
    }

    private void tick() {
        if (finished) {
            return;
        }
        double tps;
        try {
            double[] recent = Bukkit.getTPS();
            tps = (recent != null && recent.length > 0) ? recent[0] : 20.0;
        } catch (Throwable t) {
            tps = 20.0;
        }
        if (tps < MIN_HEALTHY_TPS) {
            if (!paused) {
                paused = true;
                if (controllerA != null) {
                    controllerA.setPaused(true);
                }
                if (controllerB != null) {
                    controllerB.setPaused(true);
                }
            }
            if (!pauseLogged) {
                pauseLogged = true;
                plugin.getLogger().info(String.format(java.util.Locale.ROOT,
                        "SELFPLAY paused kit=%s tps=%.1f (< %.1f)", kit.getId(), tps, MIN_HEALTHY_TPS));
            }
            return;
        }
        if (paused) {
            paused = false;
            pauseLogged = false;
            if (controllerA != null) {
                controllerA.setPaused(false);
            }
            if (controllerB != null) {
                controllerB.setPaused(false);
            }
        }

        elapsedTicks++;
        if (elapsedTicks >= maxTicks) {
            finish("timeout", -1);
            return;
        }
        if ((botA != null && !botA.isValid()) || (botB != null && !botB.isValid())) {
            finish("fighter invalid", -1);
        }
    }

    /**
     * Lethal damage is routed here by {@code MatchListener}. We record the
     * winner by victim team and finish immediately without the normal lobby
     * celebration countdown.
     */
    @Override
    public synchronized void onPlayerDeath(@NotNull Player victim, @Nullable Player killer) {
        if (finished) {
            return;
        }
        int victimTeam = teamOf(victim.getUniqueId());
        int winner = victimTeam == 0 ? 1 : (victimTeam == 1 ? 0 : -1);
        finish("death", winner);
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        // Self-play results are handled by finish() with its own lightweight summary.
    }

    /** Safely aborts this duel and cleans up its fighters/arena. */
    public void abort(@NotNull String reason) {
        finish(reason, -1);
    }

    private synchronized void finish(@NotNull String reason, int winnerTeam) {
        if (finished) {
            return;
        }
        finished = true;
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (state.get() == MatchState.ACTIVE || state.get() == MatchState.PREPARING) {
            state.set(MatchState.CLEANUP);
        }

        if (controllerA != null) {
            try {
                controllerA.stop();
            } catch (Throwable ignored) {
            }
        }
        if (controllerB != null) {
            try {
                controllerB.stop();
            } catch (Throwable ignored) {
            }
        }
        long episodes = (controllerA != null ? controllerA.episodesRecorded() : 0L)
                + (controllerB != null ? controllerB.episodesRecorded() : 0L);
        controllerA = null;
        controllerB = null;

        UUID uuidA = botA != null ? botA.getUniqueId() : null;
        UUID uuidB = botB != null ? botB.getUniqueId() : null;
        destroyNpc(npcA, uuidA);
        destroyNpc(npcB, uuidB);
        npcA = null;
        npcB = null;
        botA = null;
        botB = null;

        plugin.getMatchManager().unregisterMatch(matchId);
        if (uuidA != null) {
            plugin.getMatchManager().unregisterParticipant(uuidA);
        }
        if (uuidB != null) {
            plugin.getMatchManager().unregisterParticipant(uuidB);
        }
        try {
            participants.clear();
        } catch (Throwable ignored) {
        }

        cleanupLingeringEntities();
        releaseArena();

        SelfPlayResult result = new SelfPlayResult(
                kit.getId(), tierA, tierB, winnerTeam, elapsedTicks,
                damageFromAToB, damageFromBToA,
                damageFromBToA, damageFromAToB,
                episodes, reason);
        try {
            onFinished.accept(result);
        } catch (Throwable t) {
            plugin.getLogger().warning("SELFPLAY finish callback failed: " + t);
        }
    }

    private void destroyNpc(@Nullable NPC npc, @Nullable UUID entityUuid) {
        if (entityUuid != null) {
            plugin.getMatchManager().unregisterParticipant(entityUuid);
        }
        if (npc == null) {
            return;
        }
        try {
            plugin.getMatchManager().unregisterParticipant(npc.getUniqueId());
        } catch (Throwable ignored) {
        }
        try {
            if (npc.isSpawned()) {
                npc.despawn();
            }
        } catch (Throwable ignored) {
        }
        try {
            npc.destroy();
        } catch (Throwable ignored) {
        }
    }

    private void releaseArena() {
        try {
            boolean hasBlockChanges = !arena.getRollbackSnapshot().isEmpty();
            if (arena.getTemplate().isRegeneration() || hasBlockChanges) {
                int blocksPerTick = plugin.getConfig() != null
                        ? plugin.getConfig().getInt("arenas.rollback.blocks-per-tick", 250)
                        : 250;
                arena.startRollback(plugin, blocksPerTick, () -> {
                });
            } else {
                arena.finishWithoutRollback(plugin, () -> {
                });
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("SELFPLAY arena release failed: " + t);
            try {
                arena.finishWithoutRollback(plugin, () -> {
                });
            } catch (Throwable ignored) {
            }
        }
    }

    /** Purges crystals, carts, arrows, drops, clouds and TNT left in the arena. */
    private void cleanupLingeringEntities() {
        try {
            ArenaBounds bounds = arena.getBounds();
            Location center = bounds.getCenter(arena.getWorld());
            double dx = (bounds.getMaxX() - bounds.getMinX() + 1) / 2.0;
            double dy = (bounds.getMaxY() - bounds.getMinY() + 1) / 2.0;
            double dz = (bounds.getMaxZ() - bounds.getMinZ() + 1) / 2.0;
            for (Entity entity : arena.getWorld().getNearbyEntities(center, dx, dy, dz)) {
                if (!bounds.contains(entity.getLocation())) {
                    continue;
                }
                if (entity instanceof Player) {
                    continue;
                }
                if (entity instanceof Item
                        || entity instanceof Projectile
                        || entity instanceof TNTPrimed
                        || entity instanceof AreaEffectCloud
                        || entity instanceof EnderCrystal
                        || entity instanceof ExperienceOrb
                        || entity instanceof Minecart) {
                    entity.remove();
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
