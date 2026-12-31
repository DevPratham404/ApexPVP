package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.bot.skills.CombatSkillId;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Non-blocking bounded-queue logger for finished/interrupted combat-skill
 * episodes consumed by {@code ml/tune_skill_policy.py}.
 */
public final class SkillEpisodeRecorder {

    public static final String HEADER = "kit,tier,bucket,state_features,chosen_skill,"
            + "valid_mask,reward,damage_dealt,damage_taken,shield_break_bonus,"
            + "mace_smash_bonus,heal_bonus,waste_penalty,ticks";

    /** Hard cap on per-episode waste penalty so one failed macro cannot dominate. */
    public static final double MAX_WASTE_PENALTY = 4.0;

    private static final int QUEUE_CAPACITY = 4096;
    private static final Object FILE_OPEN_LOCK = new Object();

    private final Path path;
    private final ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private final Thread writer;
    private volatile boolean running = true;
    private long dropped;

    public SkillEpisodeRecorder(@NotNull Path path) {
        this.path = path;
        this.writer = new Thread(this::runWriter, "AxolotlPvP-SkillEpisodeWriter");
        this.writer.setDaemon(true);
        this.writer.start();
    }

    /**
     * Episode reward:
     * {@code damageDealt*1.5 - damageTaken*1.2 + shieldBreakBonus + maceSmashBonus
     * + healBonus - clampedWastePenalty}.
     */
    public static double computeReward(double damageDealt,
                                       double damageTaken,
                                       double shieldBreakBonus,
                                       double maceSmashBonus,
                                       double wastePenalty) {
        return computeReward(damageDealt, damageTaken, shieldBreakBonus,
                maceSmashBonus, 0.0, wastePenalty);
    }

    public static double computeReward(double damageDealt,
                                       double damageTaken,
                                       double shieldBreakBonus,
                                       double maceSmashBonus,
                                       double healBonus,
                                       double wastePenalty) {
        return damageDealt * 1.5 - damageTaken * 1.2
                + shieldBreakBonus + maceSmashBonus + healBonus
                - clampWaste(wastePenalty);
    }

    /** Small positive reward per HP actually restored during RETREAT_HEAL. */
    public static double healBonusForHpGain(double hpGain) {
        if (!Double.isFinite(hpGain) || hpGain <= 0.0) {
            return 0.0;
        }
        return Math.min(2.0, hpGain * 0.5);
    }

    /** Clamps waste to a non-negative, bounded per-episode penalty. */
    public static double clampWaste(double wastePenalty) {
        if (!Double.isFinite(wastePenalty) || wastePenalty <= 0.0) {
            return 0.0;
        }
        return Math.min(wastePenalty, MAX_WASTE_PENALTY);
    }

    /** Enqueues one episode; drops silently when the bounded queue is full. */
    public boolean record(@NotNull String kit,
                          @NotNull String tier,
                          @NotNull String bucket,
                          @NotNull String stateFeatures,
                          @NotNull CombatSkillId chosenSkill,
                          @NotNull boolean[] validMask,
                          double reward,
                          double damageDealt,
                          double damageTaken,
                          double shieldBreakBonus,
                          double maceSmashBonus,
                          double healBonus,
                          double wastePenalty,
                          int ticks) {
        StringBuilder mask = new StringBuilder();
        for (int i = 0; i < validMask.length; i++) {
            if (!validMask[i]) {
                continue;
            }
            if (mask.length() > 0) {
                mask.append('|');
            }
            mask.append(CombatSkillId.ORDERED[i].name());
        }
        String row = String.format(Locale.ROOT,
                "%s,%s,%s,%s,%s,%s,%.4f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%d",
                csv(kit), csv(tier), csv(bucket), csv(stateFeatures), chosenSkill.name(),
                csv(mask.toString()), reward, damageDealt, damageTaken,
                shieldBreakBonus, maceSmashBonus, healBonus, wastePenalty, ticks);
        if (!queue.offer(row)) {
            dropped++;
            return false;
        }
        return true;
    }

    public long droppedCount() {
        return dropped;
    }

    public int remainingCapacity() {
        return queue.remainingCapacity();
    }

    public void close() {
        running = false;
        try {
            writer.join(2000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void runWriter() {
        BufferedWriter out = null;
        try {
            synchronized (FILE_OPEN_LOCK) {
                Path parent = path.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                boolean fresh = !Files.exists(path) || Files.size(path) == 0L;
                out = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                if (fresh) {
                    out.write(HEADER);
                    out.newLine();
                    out.flush();
                }
            }
            while (running || !queue.isEmpty()) {
                String row = queue.poll(250, TimeUnit.MILLISECONDS);
                if (row != null) {
                    out.write(row);
                    out.newLine();
                }
                if (out != null) {
                    out.flush();
                }
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String csv(String value) {
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0
                && value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
