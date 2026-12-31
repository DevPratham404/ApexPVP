package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.kit.Kit;
import org.bukkit.Bukkit;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs sequential bot-vs-bot duels for skill-episode collection.
 *
 * <p>Only one duel is active at a time. Each duel uses real active
 * {@link OnnxBotController} fighters, pauses when server TPS drops below 18,
 * and releases/rolls back its arena before the next duel is scheduled.</p>
 */
public final class SelfPlayManager implements Listener {

    private final AxolotlPvPPlugin plugin;

    private volatile boolean running;
    @Nullable
    private SelfPlayConfig config;
    @Nullable
    private SelfPlayMatch activeMatch;
    @Nullable
    private BukkitTask retryTask;
    @Nullable
    private BukkitTask nextDuelTask;

    private int currentKitIndex;
    private int currentMatchIndex;
    private int completedMatches;
    private int totalMatches;
    private long completedEpisodes;
    private long runStartMillis;
    private boolean waitingForArena;

    public SelfPlayManager(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isRunning() {
        return running;
    }

    @Nullable
    public SelfPlayMatch activeMatch() {
        return activeMatch;
    }

    /**
     * Starts a new self-play run on the main thread.
     *
     * @throws IllegalStateException if a session is already active
     */
    public synchronized void start(@NotNull SelfPlayConfig newConfig) {
        if (running) {
            throw new IllegalStateException("A self-play session is already running");
        }
        cancelTasks();
        this.config = newConfig;
        this.currentKitIndex = 0;
        this.currentMatchIndex = 0;
        this.completedMatches = 0;
        this.totalMatches = newConfig.totalMatches();
        this.completedEpisodes = 0L;
        this.runStartMillis = System.currentTimeMillis();
        this.waitingForArena = false;
        this.running = true;
        this.activeMatch = null;
        plugin.getLogger().info(String.format(Locale.ROOT,
                "SELFPLAY start kits=%s matchesPerKit=%d totalMatches=%d tierPair=%s maxTicks=%d",
                String.join(",", newConfig.kits()), newConfig.matchesPerKit(),
                newConfig.totalMatches(), newConfig.tierPair().label(), newConfig.maxTicks()));
        scheduleNextMatch();
    }

    /**
     * Stops any active duel and prints final totals. Safe when idle.
     */
    @NotNull
    public synchronized String stop() {
        boolean wasRunning = running;
        SelfPlayMatch match = activeMatch;
        if (!wasRunning && match == null) {
            return "No self-play session is running.";
        }
        running = false;
        cancelTasks();
        if (match != null) {
            match.abort("stopped");
            if (activeMatch == match) {
                activeMatch = null;
            }
        }
        if (config != null) {
            String summary = summaryLine("stopped");
            plugin.getLogger().info(summary);
            return summary;
        }
        return "Self-play stopped.";
    }

    /** Called during plugin disable to stop the session and remove NPCs. */
    public synchronized void shutdown() {
        running = false;
        cancelTasks();
        SelfPlayMatch match = activeMatch;
        activeMatch = null;
        if (match != null) {
            try {
                match.abort("plugin disabled");
            } catch (Throwable t) {
                plugin.getLogger().warning("SELFPLAY shutdown abort failed: " + t);
            }
        }
        config = null;
    }

    private void cancelTasks() {
        if (retryTask != null) {
            retryTask.cancel();
            retryTask = null;
        }
        if (nextDuelTask != null) {
            nextDuelTask.cancel();
            nextDuelTask = null;
        }
    }

    private void scheduleNextMatch() {
        if (!running || config == null) {
            return;
        }
        while (currentKitIndex < config.kits().size()
                && currentMatchIndex >= config.matchesPerKit()) {
            currentKitIndex++;
            currentMatchIndex = 0;
        }
        if (currentKitIndex >= config.kits().size()) {
            finishRun("completed");
            return;
        }

        String kitId = config.kits().get(currentKitIndex);
        Kit kit = plugin.getKitManager().getKit(kitId);
        if (kit == null) {
            plugin.getLogger().warning("SELFPLAY skipping unknown kit '" + kitId + "'");
            currentKitIndex++;
            currentMatchIndex = 0;
            scheduleNextMatch();
            return;
        }
        if (!hasEligibleArena(kitId)) {
            plugin.getLogger().warning("SELFPLAY skipping kit '" + kitId
                    + "': no enabled arena template accepts it");
            currentKitIndex++;
            currentMatchIndex = 0;
            scheduleNextMatch();
            return;
        }

        ArenaInstance arena = plugin.getArenaManager().findAvailableInstanceForKit(kitId);
        if (arena == null || !arena.acquire(plugin)) {
            if (!waitingForArena) {
                waitingForArena = true;
                plugin.getLogger().info("SELFPLAY waiting for a free arena (kit=" + kitId + ")...");
            }
            retryTask = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                retryTask = null;
                scheduleNextMatch();
            }, 20L);
            return;
        }
        waitingForArena = false;

        SelfPlayConfig.TierPair pair = config.tierPair().pairFor(completedMatches);
        SelfPlayMatch match = new SelfPlayMatch(
                plugin, arena, kit, pair.first(), pair.second(),
                config.maxTicks(), this::onMatchFinished);
        activeMatch = match;
        plugin.getLogger().info(String.format(Locale.ROOT,
                "SELFPLAY duel %d/%d starting kit=%s tiers=%s maxTicks=%d",
                completedMatches + 1, totalMatches, kitId, pair.label(), config.maxTicks()));
        match.start();
    }

    private boolean hasEligibleArena(@NotNull String kitId) {
        for (ArenaTemplate template : plugin.getArenaManager().getAllTemplates()) {
            if (template.isEnabled() && template.isModeAllowed(kitId)) {
                return true;
            }
        }
        return false;
    }

    private synchronized void onMatchFinished(@NotNull SelfPlayResult result) {
        activeMatch = null;
        waitingForArena = false;
        completedMatches++;
        completedEpisodes += result.episodes();

        plugin.getLogger().info(String.format(Locale.ROOT,
                "SELFPLAY match %d/%d finished kit=%s tiers=%s winner=%s reason=%s "
                        + "ticks=%d damageA={dealt=%.2f,taken=%.2f} damageB={dealt=%.2f,taken=%.2f} episodes=%d",
                completedMatches, totalMatches, result.kit(),
                result.tierA().id() + ":" + result.tierB().id(),
                result.winnerLabel(), result.reason(), result.ticks(),
                result.damageDealtA(), result.damageTakenA(),
                result.damageDealtB(), result.damageTakenB(), result.episodes()));

        if (!running || config == null) {
            return;
        }
        if (currentMatchIndex + 1 >= config.matchesPerKit()) {
            currentKitIndex++;
            currentMatchIndex = 0;
        } else {
            currentMatchIndex++;
        }
        if (currentKitIndex >= config.kits().size()) {
            finishRun("completed");
            return;
        }
        nextDuelTask = plugin.getServer().getScheduler().runTask(plugin, () -> {
            nextDuelTask = null;
            scheduleNextMatch();
        });
    }

    private synchronized void finishRun(@NotNull String reason) {
        if (!running) {
            return;
        }
        running = false;
        cancelTasks();
        activeMatch = null;
        plugin.getLogger().info(summaryLine(reason));
    }

    @NotNull
    private String summaryLine(@NotNull String reason) {
        double elapsedSec = Math.max(0.0, (System.currentTimeMillis() - runStartMillis) / 1000.0);
        return String.format(Locale.ROOT,
                "SELFPLAY %s: matches=%d/%d episodes=%d elapsed=%.1fs",
                reason, completedMatches, totalMatches, completedEpisodes, elapsedSec);
    }

    @NotNull
    public List<String> statusLines() {
        List<String> lines = new ArrayList<>();
        if (!running && activeMatch == null) {
            lines.add("State: idle");
            if (config != null && totalMatches > 0) {
                lines.add(String.format(Locale.ROOT,
                        "Last run: matches=%d/%d episodes=%d",
                        completedMatches, totalMatches, completedEpisodes));
            }
            return lines;
        }
        SelfPlayMatch match = activeMatch;
        lines.add("State: " + (running ? (waitingForArena ? "waiting-for-arena" : "running") : "stopping"));
        if (config != null) {
            String kitId = currentKitIndex < config.kits().size()
                    ? config.kits().get(currentKitIndex) : "(done)";
            lines.add(String.format(Locale.ROOT,
                    "Kit: %s | Match: %d/%d in kit | Overall: %d/%d completed",
                    kitId, Math.min(config.matchesPerKit(), currentMatchIndex + 1),
                    config.matchesPerKit(), completedMatches, totalMatches));
            lines.add("Tier pair: " + config.tierPair().label() + " | Max ticks: " + config.maxTicks());
        }
        if (match != null) {
            lines.add(String.format(Locale.ROOT,
                    "Ticks elapsed: %d | Paused(low TPS): %s | Active tiers: %s:%s",
                    match.elapsedTicks(), match.isPaused(),
                    match.tierA().id(), match.tierB().id()));
        } else {
            lines.add("Ticks elapsed: 0 | Paused(low TPS): false");
        }
        long episodesNow = completedEpisodes + (match != null ? match.episodesSoFar() : 0L);
        lines.add("Episodes recorded this run: " + episodesNow);

        double tps = 20.0;
        double mspt = 0.0;
        try {
            double[] recent = Bukkit.getTPS();
            if (recent != null && recent.length > 0) {
                tps = recent[0];
            }
            mspt = Bukkit.getAverageTickTime();
        } catch (Throwable ignored) {
        }
        lines.add(String.format(Locale.ROOT, "Server TPS: %.2f | MSPT: %.2f ms", tps, mspt));

        long now = System.currentTimeMillis();
        int remaining = Math.max(0, totalMatches - completedMatches);
        String eta;
        if (remaining == 0) {
            eta = "0s";
        } else if (completedMatches > 0 && runStartMillis > 0) {
            double avgMillis = Math.max(0.0, (now - runStartMillis)) / completedMatches;
            double etaSec = avgMillis * remaining / 1000.0;
            eta = String.format(Locale.ROOT, "%ds", Math.round(etaSec));
        } else {
            eta = "calculating";
        }
        lines.add("ETA: " + eta);
        return lines;
    }

    // ------------------------------------------------------------------
    // Battle damage attribution for duel summaries
    // ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onEntityDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        SelfPlayMatch match = activeMatch;
        if (match == null || !match.isDuelPlayer(victim.getUniqueId())) {
            return;
        }
        if (!(event instanceof EntityDamageByEntityEvent byEntity)) {
            return;
        }
        Entity damager = byEntity.getDamager();
        Player attacker = resolveAttacker(damager);
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }
        int attackerTeam = match.teamOf(attacker.getUniqueId());
        if (attackerTeam < 0 || attackerTeam == match.teamOf(victim.getUniqueId())) {
            return;
        }
        double damage = event.getFinalDamage();
        if (damage > 0.0 && Double.isFinite(damage)) {
            match.recordDamage(attackerTeam, damage);
        }
    }

    @Nullable
    private static Player resolveAttacker(@NotNull Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile) {
            if (projectile.getShooter() instanceof Player shooter) {
                return shooter;
            }
            return null;
        }
        if (damager instanceof TNTPrimed tnt) {
            Entity source = tnt.getSource();
            return source instanceof Player player ? player : null;
        }
        if (damager instanceof AreaEffectCloud cloud) {
            Object source = cloud.getSource();
            return source instanceof Player player ? player : null;
        }
        return null;
    }
}
