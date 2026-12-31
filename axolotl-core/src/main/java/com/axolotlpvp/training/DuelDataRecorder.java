package com.axolotlpvp.training;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.match.types.BotMatch;
import com.axolotlpvp.match.types.DuelMatch;
import com.axolotlpvp.match.types.RankedMatch;
import com.axolotlpvp.match.types.SimulatedDuelMatch;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Coordinates behavior-cloning data capture.
 *
 * <p>One global tick task advances every active session, and a single background
 * writer owns all file I/O. The recorder never keeps match history in memory; a
 * session is discarded as soon as its match leaves the ACTIVE state.</p>
 */
public final class DuelDataRecorder {

    private static final int MATCHES_FILE_ID = 0;

    private final AxolotlPvPPlugin plugin;
    private final boolean enabled;
    private final boolean recordBots;
    private final boolean gzip;

    private final CsvWriterPool writer;
    private final Map<UUID, MatchRecordingSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, MatchRecordingSession> byPlayer = new ConcurrentHashMap<>();
    private final Map<String, Integer> fileIds = new ConcurrentHashMap<>();
    private final AtomicInteger nextFileId = new AtomicInteger(1);

    private BukkitTask tickTask;

    public DuelDataRecorder(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfig().getBoolean("training-recorder.enabled", false);
        this.recordBots = plugin.getConfig().getBoolean("training-recorder.record-bots", false);
        this.gzip = plugin.getConfig().getBoolean("training-recorder.compression-gzip", false);
        this.writer = enabled ? new CsvWriterPool("AxolotlPvP-TrainingWriter") : null;

        if (!enabled) {
            plugin.getLogger().info("Training data recorder disabled.");
            return;
        }

        Path dataRoot = plugin.getDataFolder().toPath().resolve("training_data");
        writer.register(MATCHES_FILE_ID, dataRoot.resolve("matches.csv"),
                RecorderSchema.META_HEADER, false);
        writer.start();
        plugin.getLogger().info("Training data recorder enabled (bots=" + recordBots
                + ", gzip=" + gzip + ").");
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Registers (or reuses) the output file for a kit/rank pair.
     *
     * @return the file id, or {@code -1} when recording is disabled.
     */
    int fileId(@NotNull String kitId, @NotNull String rank) {
        if (!enabled) {
            return -1;
        }
        String key = kitId + '/' + rank;
        Integer existing = fileIds.get(key);
        if (existing != null) {
            return existing;
        }
        return fileIds.computeIfAbsent(key, ignored -> {
            int id = nextFileId.getAndIncrement();
            String fileName = rank + (gzip ? ".csv.gz" : ".csv");
            Path path = plugin.getDataFolder().toPath()
                    .resolve("training_data")
                    .resolve(sanitize(kitId))
                    .resolve(fileName);
            writer.register(id, path, RecorderSchema.HEADER, gzip);
            return id;
        });
    }

    boolean enqueue(int fileId, @NotNull CharSequence row) {
        if (!enabled || fileId < 0) {
            return true;
        }
        return writer.offer(fileId, row);
    }

    /**
     * Checks whether the bounded queue can accept {@code rows} more entries. Used
     * to drop a whole tick (both players) instead of writing half of it.
     */
    boolean hasCapacity(int rows) {
        return !enabled || writer.remainingCapacity() >= rows;
    }

    void enqueueMeta(@NotNull CharSequence row) {
        if (!enabled) {
            return;
        }
        writer.offer(MATCHES_FILE_ID, row);
    }

    /**
     * Starts the per-tick capture loop. Safe to call once after construction.
     */
    public void start() {
        if (!enabled || tickTask != null) {
            return;
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void tick() {
        int now = Bukkit.getCurrentTick();

        List<MatchRecordingSession> snapshot = new ArrayList<>(sessions.values());
        for (MatchRecordingSession session : snapshot) {
            Match match = session.getMatch();
            MatchState state = match.getState();
            boolean registered = plugin.getMatchManager().getMatchById(match.getMatchId()) != null;
            if (!registered || state == MatchState.ENDING || state == MatchState.CLEANUP) {
                session.finish(!registered || state == MatchState.CLEANUP);
            } else if (state == MatchState.ACTIVE) {
                session.tick(now);
            }
        }

        for (Match match : plugin.getMatchManager().getActiveMatches()) {
            if (match.getState() != MatchState.ACTIVE || !eligible(match)
                    || sessions.containsKey(match.getMatchId())) {
                continue;
            }
            MatchRecordingSession session = new MatchRecordingSession(this, match, now);
            if (!session.isValid()) {
                continue;
            }
            Player human = session.getPlayer(0);
            plugin.getLogger().info("Recording " + match.getClass().getSimpleName()
                    + " (" + session.getKitId() + ") for "
                    + (human != null ? human.getName() : "unknown") + ".");
            sessions.put(match.getMatchId(), session);
            for (MatchParticipant participant : match.getParticipants()) {
                // Resolve through the session so Citizens practice bots (not in
                // Bukkit's online-player list) are registered too; this keeps
                // damage/attack events flowing into the same session.
                Player player = session.getPlayer(participant.getTeamIndex());
                if (player == null) {
                    player = Bukkit.getPlayer(participant.getUuid());
                }
                if (player != null) {
                    byPlayer.put(player.getUniqueId(), session);
                }
            }
        }
    }

    private boolean eligible(@NotNull Match match) {
        if (match instanceof DuelMatch || match instanceof RankedMatch) {
            return true;
        }
        return recordBots && (match instanceof BotMatch || match instanceof SimulatedDuelMatch);
    }

    @Nullable
    MatchRecordingSession getSession(@NotNull Player player) {
        return byPlayer.get(player.getUniqueId());
    }

    void onSessionFinished(@NotNull MatchRecordingSession session) {
        Match match = session.getMatch();
        sessions.remove(match.getMatchId(), session);
        for (MatchParticipant participant : match.getParticipants()) {
            byPlayer.remove(participant.getUuid(), session);
        }
        plugin.getLogger().info("Finished recording " + match.getClass().getSimpleName()
                + " (" + session.getKitId() + "): " + session.getTicksRecorded()
                + " ticks, " + session.getDroppedTicks() + " dropped.");
    }

    @NotNull
    AxolotlPvPPlugin getPlugin() {
        return plugin;
    }

    /**
     * Flushes every pending row and closes all files. Cancels the tick task first.
     */
    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (MatchRecordingSession session : new ArrayList<>(sessions.values())) {
            session.finish(true);
        }
        sessions.clear();
        byPlayer.clear();
        if (writer != null) {
            writer.shutdown();
        }
    }

    @NotNull
    private static String sanitize(@NotNull String value) {
        return value.toLowerCase().replaceAll("[^a-z0-9_\\-]", "_");
    }
}
