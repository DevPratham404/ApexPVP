package com.axolotlpvp.training.bot;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parsed arguments for {@code /axelbot selfplay start <kits> [matchesPerKit]
 * [tierPair] [maxTicks]}.
 */
public final class SelfPlayConfig {

    public static final int DEFAULT_MATCHES_PER_KIT = 20;
    public static final int DEFAULT_MAX_TICKS = 1200;
    public static final int MAX_MATCHES_PER_KIT = 1_000_000;
    public static final int MAX_TICKS_LIMIT = 1_000_000;

    public record TierPair(@NotNull BotTierProfile first, @NotNull BotTierProfile second) {
        @NotNull
        public String label() {
            return first.id() + ":" + second.id();
        }
    }

    /**
     * Either one fixed tier pair or a deterministic mixed rotation covering
     * mirror and cross-tier matchups so the policy observes varied skill levels.
     */
    public static final class TierPairSpec {
        private static final TierPair[] MIXED_ROTATION = {
                new TierPair(BotTierProfile.LT5, BotTierProfile.LT5),
                new TierPair(BotTierProfile.LT4, BotTierProfile.LT4),
                new TierPair(BotTierProfile.LT3, BotTierProfile.LT3),
                new TierPair(BotTierProfile.LT2, BotTierProfile.LT2),
                new TierPair(BotTierProfile.LT1, BotTierProfile.LT1),
                new TierPair(BotTierProfile.HT1, BotTierProfile.HT1),
                new TierPair(BotTierProfile.HT2, BotTierProfile.HT2),
                new TierPair(BotTierProfile.HT3, BotTierProfile.HT3),
                new TierPair(BotTierProfile.HT4, BotTierProfile.HT4),
                new TierPair(BotTierProfile.HT5, BotTierProfile.HT5),
                new TierPair(BotTierProfile.LT3, BotTierProfile.HT1),
                new TierPair(BotTierProfile.LT1, BotTierProfile.HT2),
                new TierPair(BotTierProfile.HT1, BotTierProfile.HT3),
                new TierPair(BotTierProfile.HT2, BotTierProfile.HT4),
                new TierPair(BotTierProfile.LT5, BotTierProfile.HT1),
                new TierPair(BotTierProfile.HT1, BotTierProfile.HT5),
        };

        private final boolean mixed;
        private final TierPair fixed;

        private TierPairSpec(boolean mixed, TierPair fixed) {
            this.mixed = mixed;
            this.fixed = fixed;
        }

        @NotNull
        public static TierPairSpec fixed(@NotNull BotTierProfile first, @NotNull BotTierProfile second) {
            return new TierPairSpec(false, new TierPair(first, second));
        }

        @NotNull
        public static TierPairSpec mixed() {
            return new TierPairSpec(true, null);
        }

        public boolean isMixed() {
            return mixed;
        }

        @NotNull
        public TierPair fixedPair() {
            if (fixed == null) {
                throw new IllegalStateException("mixed tier pair has no single fixed pair");
            }
            return fixed;
        }

        @NotNull
        public TierPair pairFor(int matchIndex) {
            if (fixed != null) {
                return fixed;
            }
            int index = Math.floorMod(matchIndex, MIXED_ROTATION.length);
            return MIXED_ROTATION[index];
        }

        @NotNull
        public String label() {
            return fixed != null ? fixed.label() : "mixed";
        }
    }

    private final List<String> kits;
    private final int matchesPerKit;
    private final TierPairSpec tierPair;
    private final int maxTicks;

    public SelfPlayConfig(@NotNull List<String> kits,
                          int matchesPerKit,
                          @NotNull TierPairSpec tierPair,
                          int maxTicks) {
        if (kits == null || kits.isEmpty()) {
            throw new IllegalArgumentException("At least one kit is required");
        }
        if (matchesPerKit <= 0 || matchesPerKit > MAX_MATCHES_PER_KIT) {
            throw new IllegalArgumentException("matchesPerKit must be between 1 and " + MAX_MATCHES_PER_KIT);
        }
        if (tierPair == null) {
            throw new IllegalArgumentException("tierPair cannot be null");
        }
        if (maxTicks <= 0 || maxTicks > MAX_TICKS_LIMIT) {
            throw new IllegalArgumentException("maxTicks must be between 1 and " + MAX_TICKS_LIMIT);
        }
        this.kits = List.copyOf(kits);
        this.matchesPerKit = matchesPerKit;
        this.tierPair = tierPair;
        this.maxTicks = maxTicks;
    }

    @NotNull
    public List<String> kits() {
        return kits;
    }

    public int matchesPerKit() {
        return matchesPerKit;
    }

    @NotNull
    public TierPairSpec tierPair() {
        return tierPair;
    }

    public int maxTicks() {
        return maxTicks;
    }

    public int totalMatches() {
        return kits.size() * matchesPerKit;
    }

    /**
     * Parses the arguments after the {@code start} token:
     * {@code <kits> [matchesPerKit] [tierPair] [maxTicks]}.
     *
     * @throws IllegalArgumentException when a value is missing or invalid
     */
    @NotNull
    public static SelfPlayConfig parseStartArgs(@NotNull String[] args,
                                                @NotNull Collection<String> knownKits) {
        if (args.length == 0 || args[0] == null || args[0].isBlank()) {
            throw new IllegalArgumentException("Usage: /axelbot selfplay start <kits> [matchesPerKit] [tierPair] [maxTicks]");
        }
        if (knownKits == null || knownKits.isEmpty()) {
            throw new IllegalArgumentException("No kits are configured on this server");
        }

        // Canonical known-kit map (lowercase -> configured id) and display order.
        List<String> availableOrder = new ArrayList<>();
        java.util.Map<String, String> canonical = new java.util.LinkedHashMap<>();
        for (String known : knownKits) {
            if (known == null || known.isBlank()) {
                continue;
            }
            String key = known.trim().toLowerCase(Locale.ROOT);
            if (canonical.putIfAbsent(key, known.trim()) == null) {
                availableOrder.add(known.trim());
            }
        }
        if (canonical.isEmpty()) {
            throw new IllegalArgumentException("No kits are configured on this server");
        }

        String rawKits = args[0].trim();
        List<String> resolvedKits = new ArrayList<>();
        if (rawKits.equalsIgnoreCase("all")) {
            resolvedKits.addAll(availableOrder);
        } else {
            Set<String> seen = new LinkedHashSet<>();
            String[] parts = rawKits.split(",", -1);
            for (String part : parts) {
                String token = part == null ? "" : part.trim();
                if (token.isEmpty()) {
                    throw new IllegalArgumentException("Kit list contains an empty entry: '" + rawKits + "'");
                }
                String key = token.toLowerCase(Locale.ROOT);
                String kit = canonical.get(key);
                if (kit == null) {
                    throw new IllegalArgumentException("Unknown kit '" + token + "'. Known kits: "
                            + String.join(", ", availableOrder));
                }
                if (seen.add(key)) {
                    resolvedKits.add(kit);
                }
            }
        }
        if (resolvedKits.isEmpty()) {
            throw new IllegalArgumentException("At least one kit is required");
        }

        int matchesPerKit = DEFAULT_MATCHES_PER_KIT;
        if (args.length >= 2 && args[1] != null && !args[1].isBlank()) {
            matchesPerKit = parsePositiveInt(args[1], "matchesPerKit", MAX_MATCHES_PER_KIT);
        }

        TierPairSpec tierPair = TierPairSpec.fixed(BotTierProfile.HT1, BotTierProfile.HT1);
        if (args.length >= 3 && args[2] != null && !args[2].isBlank()) {
            tierPair = parseTierPair(args[2]);
        }

        int maxTicks = DEFAULT_MAX_TICKS;
        if (args.length >= 4 && args[3] != null && !args[3].isBlank()) {
            maxTicks = parsePositiveInt(args[3], "maxTicks", MAX_TICKS_LIMIT);
        }
        if (args.length > 4) {
            throw new IllegalArgumentException("Too many arguments for selfplay start");
        }

        return new SelfPlayConfig(resolvedKits, matchesPerKit, tierPair, maxTicks);
    }

    @NotNull
    private static TierPairSpec parseTierPair(@NotNull String raw) {
        String value = raw.trim();
        if (value.equalsIgnoreCase("mixed")) {
            return TierPairSpec.mixed();
        }
        String[] parts = value.split(":", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("tierPair must be 'mixed' or '<tierA>:<tierB>' (e.g. HT1:HT3)");
        }
        BotTierProfile first = BotTierProfile.fromStringNullable(parts[0]);
        BotTierProfile second = BotTierProfile.fromStringNullable(parts[1]);
        if (first == null || second == null) {
            String bad = first == null ? parts[0] : parts[1];
            throw new IllegalArgumentException("Unknown tier '" + bad
                    + "'. Valid tiers: LT5, LT4, LT3, LT2, LT1, HT1, HT2, HT3, HT4, HT5, or 'mixed'");
        }
        return TierPairSpec.fixed(first, second);
    }

    private static int parsePositiveInt(@NotNull String raw,
                                        @NotNull String name,
                                        int max) {
        final int parsed;
        try {
            parsed = Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be an integer between 1 and " + max);
        }
        if (parsed <= 0 || parsed > max) {
            throw new IllegalArgumentException(name + " must be between 1 and " + max);
        }
        return parsed;
    }
}
