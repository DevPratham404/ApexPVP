package com.axolotlpvp.practice.drills;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Pure ordered-sequence grader for a single drill rep. It has no Bukkit
 * dependencies so every pass/fail path is unit-testable.
 */
public final class DrillGrader {

    public enum Status {
        /** A correct signal advanced the sequence but the drill is not finished. */
        ADVANCED,
        /** The final required signal was received. */
        COMPLETED,
        /** A signal outside the drill sequence was received; ignore it. */
        IGNORED,
        /** A drill signal arrived out of order. */
        FAILED
    }

    public record Result(@NotNull Status status,
                         @Nullable DrillSignal expected,
                         @Nullable DrillSignal received) {
        public boolean failed() {
            return status == Status.FAILED;
        }

        public boolean completed() {
            return status == Status.COMPLETED;
        }
    }

    private final List<DrillSignal> sequence;
    private int index;
    private boolean failed;

    public DrillGrader(@NotNull DrillDefinition definition) {
        this(Objects.requireNonNull(definition, "definition").sequence());
    }

    public DrillGrader(@NotNull List<DrillSignal> sequence) {
        if (Objects.requireNonNull(sequence, "sequence").isEmpty()) {
            throw new IllegalArgumentException("sequence cannot be empty");
        }
        this.sequence = List.copyOf(sequence);
    }

    @NotNull
    public Result record(@NotNull DrillSignal signal) {
        Objects.requireNonNull(signal, "signal");
        if (failed) {
            return new Result(Status.FAILED, expected(), signal);
        }
        if (index >= sequence.size()) {
            return new Result(Status.COMPLETED, null, signal);
        }

        DrillSignal expected = sequence.get(index);
        DrillSignal effective = normalize(expected, signal);
        if (effective == expected) {
            index++;
            if (index >= sequence.size()) {
                return new Result(Status.COMPLETED, null, signal);
            }
            return new Result(Status.ADVANCED, sequence.get(index), signal);
        }

        // Only a signal that belongs to a *future* step is truly out of order.
        // Repeating an already-consumed action is harmless and ignored.
        for (int i = index + 1; i < sequence.size(); i++) {
            if (sequence.get(i) == signal || sequence.get(i) == effective) {
                failed = true;
                return new Result(Status.FAILED, expected, signal);
            }
        }
        return new Result(Status.IGNORED, expected, signal);
    }


    /**
     * A falling mace smash is also a valid mace hit; any mace strike counts as
     * a generic melee hit when the drill only asks for "hit".
     */
    private static DrillSignal normalize(DrillSignal expected, DrillSignal received) {
        if (expected == DrillSignal.PLAYER_MACE_HIT && received == DrillSignal.PLAYER_MACE_SMASH) {
            return DrillSignal.PLAYER_MACE_HIT;
        }
        if (expected == DrillSignal.PLAYER_HIT
                && (received == DrillSignal.PLAYER_MACE_HIT || received == DrillSignal.PLAYER_MACE_SMASH)) {
            return DrillSignal.PLAYER_HIT;
        }
        return received;
    }

    @Nullable
    public DrillSignal expected() {
        return index < sequence.size() ? sequence.get(index) : null;
    }

    public int progress() {
        return index;
    }

    public int total() {
        return sequence.size();
    }

    public boolean isComplete() {
        return index >= sequence.size();
    }

    public boolean isFailed() {
        return failed;
    }

    public void reset() {
        index = 0;
        failed = false;
    }
}
