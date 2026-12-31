package com.axolotlpvp.practice.drills;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Objects;

/**
 * Immutable description of one graded practice drill.
 */
public final class DrillDefinition {

    private final String id;
    private final String displayName;
    private final String description;
    private final DrillCategory category;
    private final String kitId;
    private final Material icon;
    private final DrillBotBehavior behavior;
    private final List<DrillSignal> sequence;
    private final int defaultReps;
    private final long timeoutMillis;

    public DrillDefinition(@NotNull String id,
                           @NotNull String displayName,
                           @NotNull String description,
                           @NotNull DrillCategory category,
                           @NotNull String kitId,
                           @NotNull Material icon,
                           @NotNull DrillBotBehavior behavior,
                           @NotNull List<DrillSignal> sequence,
                           int defaultReps,
                           long timeoutMillis) {
        this.id = Objects.requireNonNull(id, "id").toUpperCase(java.util.Locale.ROOT);
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        this.description = Objects.requireNonNull(description, "description");
        this.category = Objects.requireNonNull(category, "category");
        this.kitId = Objects.requireNonNull(kitId, "kitId").toLowerCase(java.util.Locale.ROOT);
        this.icon = Objects.requireNonNull(icon, "icon");
        this.behavior = Objects.requireNonNull(behavior, "behavior");
        this.sequence = List.copyOf(Objects.requireNonNull(sequence, "sequence"));
        if (this.sequence.isEmpty()) {
            throw new IllegalArgumentException("Drill " + id + " needs at least one signal");
        }
        this.defaultReps = Math.max(1, defaultReps);
        this.timeoutMillis = Math.max(2_000L, timeoutMillis);
    }

    @NotNull public String id() { return id; }
    @NotNull public String displayName() { return displayName; }
    @NotNull public String description() { return description; }
    @NotNull public DrillCategory category() { return category; }
    @NotNull public String kitId() { return kitId; }
    @NotNull public Material icon() { return icon; }
    @NotNull public DrillBotBehavior behavior() { return behavior; }
    @NotNull public List<DrillSignal> sequence() { return sequence; }
    public int defaultReps() { return defaultReps; }
    public long timeoutMillis() { return timeoutMillis; }

    @NotNull
    public String describeSequence() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sequence.size(); i++) {
            if (i > 0) sb.append(" → ");
            sb.append(sequence.get(i).name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT));
        }
        return sb.toString();
    }
}
