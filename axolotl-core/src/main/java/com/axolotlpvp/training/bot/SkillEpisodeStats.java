package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.bot.skills.CombatSkillId;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure, defensive aggregation of {@code plugins/AxolotlPvP/training_data/skill_episodes.csv}.
 *
 * <p>This class never trusts the file contents: missing files, empty files,
 * malformed rows, unknown kits and non-finite numbers are counted and skipped
 * instead of throwing. All returned collections are immutable snapshots.</p>
 */
public final class SkillEpisodeStats {

    public static final String[] EXPECTED_HEADER = {
            "kit", "tier", "bucket", "state_features", "chosen_skill", "valid_mask",
            "reward", "damage_dealt", "damage_taken", "shield_break_bonus",
            "mace_smash_bonus", "heal_bonus", "waste_penalty", "ticks"
    };
    public static final int COLUMN_COUNT = EXPECTED_HEADER.length;
    public static final int MIN_RELIABLE_SAMPLES = 20;
    public static final double DOMINANCE_THRESHOLD = 0.70;

    private SkillEpisodeStats() {
    }

    /** Aggregated statistics for one skill (or an unknown skill label seen in the file). */
    public record SkillSummary(
            @NotNull String skill,
            long count,
            double sharePercent,
            double avgReward,
            double minReward,
            double maxReward,
            double positivePercent,
            double avgWastePenalty) {

        public boolean isLowSample() {
            return count < MIN_RELIABLE_SAMPLES;
        }

        public boolean isDominant() {
            return sharePercent > DOMINANCE_THRESHOLD * 100.0;
        }
    }

    /** Complete snapshot returned by {@link #read(Path, String)}. */
    public static final class Result {
        private final Path path;
        private final boolean present;
        private final long fileSizeBytes;
        private final String kitFilter;
        private final long totalRows;
        private final long malformedRows;
        private final long nonFiniteRows;
        private final double avgReward;
        private final double avgWastePenalty;
        private final long positiveRows;
        private final long negativeRows;
        private final long zeroRows;
        private final Map<String, Long> kitCounts;
        private final Map<String, Long> tierCounts;
        private final Map<String, Long> bucketCounts;
        private final List<SkillSummary> skills;
        private final List<String> warnings;

        private Result(Path path, boolean present, long fileSizeBytes, @Nullable String kitFilter,
                       long totalRows, long malformedRows, long nonFiniteRows,
                       double avgReward, double avgWastePenalty,
                       long positiveRows, long negativeRows, long zeroRows,
                       Map<String, Long> kitCounts, Map<String, Long> tierCounts,
                       Map<String, Long> bucketCounts, List<SkillSummary> skills,
                       List<String> warnings) {
            this.path = path;
            this.present = present;
            this.fileSizeBytes = fileSizeBytes;
            this.kitFilter = kitFilter == null || kitFilter.isBlank()
                    ? null : kitFilter.trim().toLowerCase(Locale.ROOT);
            this.totalRows = totalRows;
            this.malformedRows = malformedRows;
            this.nonFiniteRows = nonFiniteRows;
            this.avgReward = avgReward;
            this.avgWastePenalty = avgWastePenalty;
            this.positiveRows = positiveRows;
            this.negativeRows = negativeRows;
            this.zeroRows = zeroRows;
            this.kitCounts = Map.copyOf(kitCounts);
            this.tierCounts = Map.copyOf(tierCounts);
            this.bucketCounts = Map.copyOf(bucketCounts);
            this.skills = List.copyOf(skills);
            this.warnings = List.copyOf(warnings);
        }

        @NotNull
        public Path path() {
            return path;
        }

        public boolean filePresent() {
            return present;
        }

        public long fileSizeBytes() {
            return fileSizeBytes;
        }

        @Nullable
        public String kitFilter() {
            return kitFilter;
        }

        public long totalRows() {
            return totalRows;
        }

        public long malformedRows() {
            return malformedRows;
        }

        public long nonFiniteRows() {
            return nonFiniteRows;
        }

        public double avgReward() {
            return avgReward;
        }

        public double avgWastePenalty() {
            return avgWastePenalty;
        }

        public long positiveRows() {
            return positiveRows;
        }

        public long negativeRows() {
            return negativeRows;
        }

        public long zeroRows() {
            return zeroRows;
        }

        @NotNull
        public Map<String, Long> kitCounts() {
            return kitCounts;
        }

        @NotNull
        public Map<String, Long> tierCounts() {
            return tierCounts;
        }

        @NotNull
        public Map<String, Long> bucketCounts() {
            return bucketCounts;
        }

        @NotNull
        public List<SkillSummary> skills() {
            return skills;
        }

        @NotNull
        public List<String> warnings() {
            return warnings;
        }

        /** Returns up to {@code topN} rows; {@code topN <= 0} means all. */
        @NotNull
        public List<SkillSummary> topSkills(int topN) {
            if (topN <= 0 || topN >= skills.size()) {
                return skills;
            }
            return skills.subList(0, topN);
        }
    }

    /** Parsed numeric row used by the aggregator and tests. */
    public record Row(
            @NotNull String kit,
            @NotNull String tier,
            @NotNull String bucket,
            @NotNull String skill,
            double reward,
            double damageDealt,
            double damageTaken,
            double shieldBreakBonus,
            double maceSmashBonus,
            double wastePenalty,
            long ticks) {
    }

    /**
     * Reads and aggregates the episode CSV. Missing files yield an empty result
     * flagged with {@link Result#filePresent()} == false; IO errors are also
     * converted into a warning rather than thrown.
     */
    @NotNull
    public static Result read(@NotNull Path path, @Nullable String kitFilter) {
        Path normalized = path;
        boolean present = Files.isRegularFile(path);
        long size = 0L;
        if (present) {
            try {
                size = Files.size(path);
            } catch (IOException ignored) {
            }
        }
        if (!present) {
            List<String> warnings = new ArrayList<>();
            warnings.add("Episode file not found: " + path);
            return new Result(normalized, false, size, kitFilter,
                    0, 0, 0, 0.0, 0.0, 0, 0, 0,
                    new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(),
                    new ArrayList<>(), warnings);
        }
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        } catch (IOException e) {
            List<String> warnings = new ArrayList<>();
            warnings.add("Could not read episode file " + path + ": " + e.getMessage());
            return new Result(normalized, true, size, kitFilter,
                    0, 0, 0, 0.0, 0.0, 0, 0, 0,
                    new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>(),
                    new ArrayList<>(), warnings);
        }
        Result result = aggregate(lines, kitFilter);
        return new Result(path, true, size, kitFilter,
                result.totalRows(), result.malformedRows(), result.nonFiniteRows(),
                result.avgReward(), result.avgWastePenalty(),
                result.positiveRows(), result.negativeRows(), result.zeroRows(),
                new LinkedHashMap<>(result.kitCounts()), new LinkedHashMap<>(result.tierCounts()),
                new LinkedHashMap<>(result.bucketCounts()), result.skills(),
                new ArrayList<>(result.warnings()));
    }

    /** Aggregates raw CSV lines (header optional). Never throws on bad rows. */
    @NotNull
    public static Result aggregate(@NotNull List<String> lines, @Nullable String kitFilter) {
        String normalizedFilter = kitFilter == null || kitFilter.isBlank()
                ? null : kitFilter.trim().toLowerCase(Locale.ROOT);

        long malformed = 0;
        long nonFinite = 0;
        long rowCount = 0;
        double rewardSum = 0.0;
        double wasteSum = 0.0;
        long positive = 0;
        long negative = 0;
        long zero = 0;

        Map<String, Long> kitCounts = new LinkedHashMap<>();
        Map<String, Long> tierCounts = new LinkedHashMap<>();
        Map<String, Long> bucketCounts = new LinkedHashMap<>();
        Map<String, SkillAccumulator> skillAcc = new LinkedHashMap<>();

        boolean firstNonBlank = true;
        for (String rawLine : lines) {
            if (rawLine == null) {
                malformed++;
                continue;
            }
            String line = rawLine.strip();
            if (line.isEmpty()) {
                // Blank trailing lines are not rows; interior blank lines are ignored.
                continue;
            }
            List<String> columns = splitCsv(line);
            if (firstNonBlank && isHeader(columns)) {
                firstNonBlank = false;
                continue;
            }
            firstNonBlank = false;
            Row row = parseRow(columns);
            if (row == null) {
                if (looksLikeNonFiniteRow(columns)) {
                    nonFinite++;
                } else {
                    malformed++;
                }
                continue;
            }
            if (normalizedFilter != null && !row.kit().equalsIgnoreCase(normalizedFilter)) {
                continue;
            }
            rowCount++;
            rewardSum += row.reward();
            wasteSum += row.wastePenalty();
            if (row.reward() > 0.0) {
                positive++;
            } else if (row.reward() < 0.0) {
                negative++;
            } else {
                zero++;
            }
            if (normalizedFilter == null) {
                kitCounts.merge(row.kit(), 1L, Long::sum);
            } else {
                kitCounts.merge(row.kit(), 1L, Long::sum);
            }
            tierCounts.merge(row.tier(), 1L, Long::sum);
            if (!row.bucket().isEmpty()) {
                bucketCounts.merge(row.bucket(), 1L, Long::sum);
            }
            skillAcc.computeIfAbsent(row.skill(), k -> new SkillAccumulator()).add(row);
        }

        List<SkillSummary> skillSummaries = new ArrayList<>();
        for (Map.Entry<String, SkillAccumulator> entry : skillAcc.entrySet()) {
            SkillAccumulator acc = entry.getValue();
            skillSummaries.add(acc.toSummary(entry.getKey(), rowCount));
        }
        skillSummaries.sort(Comparator
                .comparingLong(SkillSummary::count).reversed()
                .thenComparing(SkillSummary::skill));

        List<String> warnings = new ArrayList<>();
        if (rowCount == 0) {
            warnings.add(normalizedFilter == null
                    ? "No valid episode rows found."
                    : "No valid episode rows found for kit '" + normalizedFilter + "'.");
        } else {
            for (SkillSummary summary : skillSummaries) {
                if (summary.isDominant()) {
                    warnings.add(String.format(Locale.ROOT,
                            "Dominance: %s is %.1f%% of episodes (>70%%), low skill diversity.",
                            summary.skill(), summary.sharePercent()));
                }
                if (summary.count() < MIN_RELIABLE_SAMPLES) {
                    warnings.add(String.format(Locale.ROOT,
                            "Low sample: %s has %d episodes (<%d).",
                            summary.skill(), summary.count(), MIN_RELIABLE_SAMPLES));
                }
            }
            List<String> missing = new ArrayList<>();
            for (CombatSkillId id : CombatSkillId.ORDERED) {
                if (!skillAcc.containsKey(id.name())) {
                    missing.add(id.name());
                }
            }
            if (!missing.isEmpty()) {
                warnings.add("Missing expected skills (" + missing.size() + "): "
                        + String.join(", ", missing));
            }
        }
        if (!skillAcc.isEmpty()) {
            java.util.Set<String> known = new java.util.HashSet<>();
            for (CombatSkillId id : CombatSkillId.ORDERED) {
                known.add(id.name());
            }
            List<String> unknown = new ArrayList<>();
            for (String skill : skillAcc.keySet()) {
                if (!known.contains(skill)) {
                    unknown.add(skill);
                }
            }
            if (!unknown.isEmpty()) {
                warnings.add("Unknown skill labels (" + unknown.size() + "): "
                        + String.join(", ", unknown));
            }
        }

        double avgReward = rowCount > 0 ? rewardSum / rowCount : 0.0;
        double avgWaste = rowCount > 0 ? wasteSum / rowCount : 0.0;
        return new Result(Path.of("skill_episodes.csv"), true, 0L, normalizedFilter,
                rowCount, malformed, nonFinite, avgReward, avgWaste,
                positive, negative, zero,
                kitCounts, tierCounts, bucketCounts, skillSummaries, warnings);
    }

    /** Convenience for tests: aggregates an in-memory CSV body. */
    @NotNull
    public static Result aggregateText(@NotNull String csv, @Nullable String kitFilter) {
        return aggregate(List.of(csv.split("\\R", -1)), kitFilter);
    }

    @Nullable
    private static Row parseRow(@NotNull List<String> columns) {
        boolean legacy = columns.size() == COLUMN_COUNT - 1;
        if (columns.size() != COLUMN_COUNT && !legacy) {
            return null;
        }
        String kit = columns.get(0).trim();
        String tier = columns.get(1).trim();
        String bucket = columns.get(2).trim();
        String skill = columns.get(4).trim();
        if (kit.isEmpty() || tier.isEmpty() || skill.isEmpty()) {
            return null;
        }
        try {
            double reward = Double.parseDouble(columns.get(6).trim());
            double damageDealt = Double.parseDouble(columns.get(7).trim());
            double damageTaken = Double.parseDouble(columns.get(8).trim());
            double shieldBreak = Double.parseDouble(columns.get(9).trim());
            double maceSmash = Double.parseDouble(columns.get(10).trim());
            int healIndex = legacy ? -1 : 11;
            double healBonus = healIndex < 0 ? 0.0 : Double.parseDouble(columns.get(healIndex).trim());
            double wastePenalty = Double.parseDouble(columns.get(legacy ? 11 : 12).trim());
            double ticksRaw = Double.parseDouble(columns.get(legacy ? 12 : 13).trim());
            if (!Double.isFinite(reward) || !Double.isFinite(damageDealt) || !Double.isFinite(damageTaken)
                    || !Double.isFinite(shieldBreak) || !Double.isFinite(maceSmash)
                    || !Double.isFinite(healBonus)
                    || !Double.isFinite(wastePenalty) || !Double.isFinite(ticksRaw)) {
                return null;
            }
            long ticks = (long) Math.max(0.0, Math.min(Integer.MAX_VALUE, ticksRaw));
            return new Row(kit, tier, bucket, skill, reward, damageDealt, damageTaken,
                    shieldBreak, maceSmash, wastePenalty, ticks);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean looksLikeNonFiniteRow(@NotNull List<String> columns) {
        if (columns.size() != COLUMN_COUNT && columns.size() != COLUMN_COUNT - 1) {
            return false;
        }
        for (int i = 6; i < columns.size(); i++) {
            String value = columns.get(i) == null ? "" : columns.get(i).trim().toLowerCase(Locale.ROOT);
            if (value.equals("nan") || value.equals("infinity") || value.equals("+infinity")
                    || value.equals("-infinity") || value.equals("inf") || value.equals("-inf")
                    || value.equals("+inf") || value.equals("na") || value.equals("null")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHeader(@NotNull List<String> columns) {
        if (columns.isEmpty()) {
            return false;
        }
        String first = columns.get(0).trim().toLowerCase(Locale.ROOT);
        return first.equals("kit") && (columns.size() < 2
                || columns.get(1).trim().equalsIgnoreCase("tier"));
    }

    /** RFC-4180-style split that keeps commas inside quoted fields together. */
    @NotNull
    static List<String> splitCsv(@NotNull String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    private static final class SkillAccumulator {
        private long count;
        private double rewardSum;
        private double minReward = Double.POSITIVE_INFINITY;
        private double maxReward = Double.NEGATIVE_INFINITY;
        private long positive;
        private double wasteSum;

        void add(@NotNull Row row) {
            count++;
            rewardSum += row.reward();
            minReward = Math.min(minReward, row.reward());
            maxReward = Math.max(maxReward, row.reward());
            if (row.reward() > 0.0) {
                positive++;
            }
            wasteSum += row.wastePenalty();
        }

        @NotNull
        SkillSummary toSummary(@NotNull String skill, long totalRows) {
            double countSafe = Math.max(1L, count);
            return new SkillSummary(
                    skill,
                    count,
                    totalRows > 0 ? count * 100.0 / totalRows : 0.0,
                    rewardSum / countSafe,
                    count > 0 ? minReward : 0.0,
                    count > 0 ? maxReward : 0.0,
                    count > 0 ? positive * 100.0 / countSafe : 0.0,
                    wasteSum / countSafe);
        }
    }

    /** Small helper exposed for tests / callers that only have counts. */
    public static long countIterable(@Nullable Collection<?> values) {
        return values == null ? 0L : values.size();
    }
}
