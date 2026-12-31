package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.RecorderSchema;
import com.axolotlpvp.training.bot.skills.BotContext;
import com.axolotlpvp.training.bot.skills.CombatSkillId;
import com.axolotlpvp.training.bot.skills.SkillConditions;
import com.axolotlpvp.training.bot.skills.SkillRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Runtime skill policy: optional {@code <kit>_skill_selector.onnx} softmax over
 * the nine {@link CombatSkillId}s with valid-action masking, per-tier
 * temperature, and a lightweight online contextual-bandit bias file
 * ({@code <kit>_skill_bias.json}). Falls back to a deterministic rule priority
 * when no ONNX model is present.
 */
public final class SkillSelector {

    /** Context buckets used by the online bias file. */
    public static final String[] BUCKETS = {
            "close_grounded_blocking", "close_grounded_clear",
            "close_airborne_blocking", "close_airborne_clear",
            "mid_grounded_blocking", "mid_grounded_clear",
            "mid_airborne_blocking", "mid_airborne_clear",
            "far_grounded_blocking", "far_grounded_clear",
            "far_airborne_blocking", "far_airborne_clear"
    };

    /** Relative weight of centered ONNX logits added on top of rule scores. */
    private static final float MODEL_BLEND = 0.05f;
    /** Per-class cap on the ONNX adjustment so it cannot reorder priority tiers. */
    private static final float MODEL_BONUS_CAP = 0.10f;

    /** Rule fallback priority (higher picked first). */
    private static final Map<CombatSkillId, Float> RULE_PRIORITY = new EnumMap<>(CombatSkillId.class);

    static {
        // Safety overrides first.
        RULE_PRIORITY.put(CombatSkillId.RETREAT_HEAL, 100f);
        RULE_PRIORITY.put(CombatSkillId.SAFE_PEARL_ESCAPE, 98f);
        RULE_PRIORITY.put(CombatSkillId.STUN_SLAM, 85f);
        RULE_PRIORITY.put(CombatSkillId.ANTI_STUN_DROP, 84f);
        RULE_PRIORITY.put(CombatSkillId.PEARL_CATCH, 80f);
        // Shield / melee tech.
        RULE_PRIORITY.put(CombatSkillId.SHIELD_BREAKER, 76f);
        // Crystal / anchor / pearl-flash tech. Priorities are spaced two
        // ranks apart so the bounded ONNX bonus cannot invert their order.
        RULE_PRIORITY.put(CombatSkillId.HIT_CRYSTAL, 72f);
        RULE_PRIORITY.put(CombatSkillId.PEARL_FLASH_COMBO, 70f);
        RULE_PRIORITY.put(CombatSkillId.DTAP_CRYSTAL, 68f);
        RULE_PRIORITY.put(CombatSkillId.CRYSTAL_COMBO, 66f);
        // Spacing / aerial mobility tech.
        RULE_PRIORITY.put(CombatSkillId.CREATE_SPACE, 62f);
        RULE_PRIORITY.put(CombatSkillId.WIND_BURST_CHAIN, 61f);
        RULE_PRIORITY.put(CombatSkillId.WIND_LAUNCH_SMASH, 59f);
        RULE_PRIORITY.put(CombatSkillId.ELYTRA_MACE, 57f);
        RULE_PRIORITY.put(CombatSkillId.SPEAR_MACE, 56f);
        RULE_PRIORITY.put(CombatSkillId.PEARL_MACE, 54f);
        RULE_PRIORITY.put(CombatSkillId.ANCHOR_COMBO, 53f);
        // Cart / trap tech.
        RULE_PRIORITY.put(CombatSkillId.CROSSBOW_CART, 52f);
        RULE_PRIORITY.put(CombatSkillId.INSTA_CART, 51f);
        RULE_PRIORITY.put(CombatSkillId.WEB_EXPLOSIVE_TRAP, 50f);
        RULE_PRIORITY.put(CombatSkillId.CART_COMBO, 49f);
        // Remaining lunge / ranged tech.
        RULE_PRIORITY.put(CombatSkillId.HIT_SELECT_SPACING, 46f);
        RULE_PRIORITY.put(CombatSkillId.LUNGE_SWAP, 45f);
        RULE_PRIORITY.put(CombatSkillId.RIPTIDE_DIVE, 44f);
        RULE_PRIORITY.put(CombatSkillId.BOW_CROSSBOW_PRESSURE, 42f);
        RULE_PRIORITY.put(CombatSkillId.WEB_TRAP_LAVA, 38f);
        RULE_PRIORITY.put(CombatSkillId.MELEE_NEUTRAL, 20f);
    }

    private final String kitId;
    @Nullable
    private final Path modelsDir;
    private final BotTierProfile tier;
    private final Random random;
    @Nullable
    private final Consumer<String> warnings;

    @Nullable
    private SkillModelMetadata metadata;
    @Nullable
    private OnnxInferenceEngine engine;
    private boolean loadAttempted;
    private boolean modelAvailable;
    private final Map<String, Map<CombatSkillId, Float>> bias = new HashMap<>();
    private final String modelKey;

    public SkillSelector(@NotNull String kitId,
                         @Nullable Path modelsDir,
                         @NotNull BotTierProfile tier,
                         @NotNull Random random,
                         @Nullable Consumer<String> warnings) {
        this.kitId = kitId.toLowerCase(Locale.ROOT);
        this.modelsDir = modelsDir;
        this.tier = tier;
        this.random = random;
        this.warnings = warnings;
        this.modelKey = this.kitId + "_skill_selector";
    }

    // ------------------------------------------------------------------
    // Metadata / bias
    // ------------------------------------------------------------------

    /** Parsed {@code <kit>_skill_selector.meta.json}. */
    public static final class SkillModelMetadata {
        private final String kit;
        private final List<String> inputColumns;
        private final float[] mean;
        private final float[] std;
        private final List<String> classes;
        private final int outputDim;

        private SkillModelMetadata(String kit, List<String> inputColumns,
                                   float[] mean, float[] std,
                                   List<String> classes, int outputDim) {
            this.kit = kit;
            this.inputColumns = List.copyOf(inputColumns);
            this.mean = mean.clone();
            this.std = std.clone();
            this.classes = List.copyOf(classes);
            this.outputDim = outputDim;
        }

        @NotNull
        public static SkillModelMetadata parse(@NotNull Path metaPath) throws IOException {
            return parseJson(Files.readString(metaPath, StandardCharsets.UTF_8));
        }

        @NotNull
        public static SkillModelMetadata parseJson(@NotNull String json) {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            String kit = requireString(root, "kit");
            JsonElement inputs = root.get("input_columns");
            if (inputs == null || !inputs.isJsonArray()) {
                throw new IllegalArgumentException("missing array 'input_columns'");
            }
            List<String> inputColumns = new ArrayList<>();
            for (JsonElement el : inputs.getAsJsonArray()) {
                inputColumns.add(el.getAsString());
            }
            if (inputColumns.size() != RecorderSchema.OBSERVATION_COUNT
                    || !inputColumns.equals(Arrays.asList(RecorderSchema.OBSERVATION_COLUMNS))) {
                throw new IllegalArgumentException("skill selector input_columns must match the 58 "
                        + "RecorderSchema observation columns in order");
            }
            JsonObject scaler = requireObject(root, "scaler");
            float[] mean = readFloats(scaler, "mean", inputColumns.size());
            float[] std = readFloats(scaler, "std", inputColumns.size());

            JsonObject output = requireObject(root, "output");
            JsonElement classesEl = output.get("classes");
            if (classesEl == null || !classesEl.isJsonArray()) {
                throw new IllegalArgumentException("missing array 'output.classes'");
            }
            List<String> classes = new ArrayList<>();
            for (JsonElement el : classesEl.getAsJsonArray()) {
                String cls = el.getAsString();
                CombatSkillId id = CombatSkillId.fromName(cls); // validates the class name
                if (classes.contains(id.name())) {
                    throw new IllegalArgumentException("duplicate skill class '" + cls + "'");
                }
                classes.add(id.name());
            }
            if (classes.isEmpty() || classes.size() > CombatSkillId.ORDERED.length) {
                throw new IllegalArgumentException("skill selector must declare 1.."
                        + CombatSkillId.ORDERED.length + " classes, found " + classes.size());
            }
            // Legacy selectors may declare a subset (e.g. the original 9 trained
            // classes). Unknown/unmapped skills are scored by rule priority.
            int outputDim = output.has("total_dim") ? output.get("total_dim").getAsInt() : classes.size();
            if (outputDim != classes.size()) {
                throw new IllegalArgumentException("output.total_dim must equal classes size");
            }
            return new SkillModelMetadata(kit, inputColumns, mean, std, classes, outputDim);
        }

        @NotNull
        public String kit() {
            return kit;
        }

        public int outputDim() {
            return outputDim;
        }

        @NotNull
        public List<String> classes() {
            return classes;
        }

        @NotNull
        public float[] normalize(@NotNull float[] rawObs) {
            if (rawObs == null || rawObs.length != inputColumns.size()) {
                throw new IllegalArgumentException("Expected " + inputColumns.size()
                        + " raw observations, got " + (rawObs == null ? "null" : rawObs.length));
            }
            float[] out = new float[rawObs.length];
            for (int i = 0; i < rawObs.length; i++) {
                double v = rawObs[i];
                if (!Double.isFinite(v)) {
                    v = 0.0;
                }
                double m = Double.isFinite(mean[i]) ? mean[i] : 0.0;
                double s = (Double.isFinite(std[i]) && Math.abs(std[i]) > 1e-12) ? std[i] : 1e-6;
                double n = (v - m) / s;
                out[i] = Double.isFinite(n) ? (float) n : 0f;
            }
            return out;
        }

        private static JsonObject requireObject(JsonObject parent, String field) {
            JsonElement el = parent.get(field);
            if (el == null || !el.isJsonObject()) {
                throw new IllegalArgumentException("missing object field '" + field + "'");
            }
            return el.getAsJsonObject();
        }

        private static String requireString(JsonObject parent, String field) {
            JsonElement el = parent.get(field);
            if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("missing string field '" + field + "'");
            }
            return el.getAsString();
        }

        private static float[] readFloats(JsonObject parent, String field, int expected) {
            JsonElement el = parent.get(field);
            if (el == null || !el.isJsonArray()) {
                throw new IllegalArgumentException("missing array 'scaler." + field + "'");
            }
            if (el.getAsJsonArray().size() != expected) {
                throw new IllegalArgumentException("scaler." + field + " must contain "
                        + expected + " numbers, found " + el.getAsJsonArray().size());
            }
            float[] values = new float[expected];
            for (int i = 0; i < expected; i++) {
                values[i] = el.getAsJsonArray().get(i).getAsFloat();
            }
            return values;
        }
    }

    /** Loads the optional contextual-bandit bias file, if present. */
    public void loadBias(@Nullable Path biasPath) {
        bias.clear();
        if (biasPath == null || !Files.isRegularFile(biasPath)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(
                    Files.readString(biasPath, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonElement buckets = root.get("buckets");
            if (buckets == null || !buckets.isJsonObject()) {
                return;
            }
            for (Map.Entry<String, JsonElement> bucketEntry : buckets.getAsJsonObject().entrySet()) {
                if (!bucketEntry.getValue().isJsonObject()) {
                    continue;
                }
                Map<CombatSkillId, Float> values = new EnumMap<>(CombatSkillId.class);
                for (Map.Entry<String, JsonElement> skillEntry
                        : bucketEntry.getValue().getAsJsonObject().entrySet()) {
                    try {
                        CombatSkillId id = CombatSkillId.fromName(skillEntry.getKey());
                        float delta = skillEntry.getValue().getAsFloat();
                        if (Float.isFinite(delta)) {
                            values.put(id, delta);
                        }
                    } catch (RuntimeException ignored) {
                        // Ignore unknown skill names in hand-edited bias files.
                    }
                }
                bias.put(bucketEntry.getKey(), values);
            }
        } catch (Throwable t) {
            warn("Failed to read skill bias file " + biasPath + ": " + t.getMessage());
        }
    }

    public void loadBiasFromModelsDir() {
        if (modelsDir != null) {
            loadBias(modelsDir.resolve(kitId + "_skill_bias.json"));
        }
    }

    // ------------------------------------------------------------------
    // Inference / selection
    // ------------------------------------------------------------------

    public boolean isModelAvailable() {
        ensureLoaded();
        return modelAvailable;
    }

    private void ensureLoaded() {
        if (loadAttempted) {
            return;
        }
        loadAttempted = true;
        loadBiasFromModelsDir();
        if (modelsDir == null) {
            return;
        }
        Path onnx = modelsDir.resolve(modelKey + ".onnx");
        Path meta = modelsDir.resolve(modelKey + ".meta.json");
        if (!Files.isRegularFile(onnx) || !Files.isRegularFile(meta)) {
            return;
        }
        try {
            SkillModelMetadata parsed = SkillModelMetadata.parse(meta);
            OnnxInferenceEngine newEngine = new OnnxInferenceEngine();
            try {
                newEngine.load(modelKey, onnx, RecorderSchema.OBSERVATION_COUNT, parsed.outputDim());
            } catch (Throwable t) {
                try {
                    newEngine.close();
                } catch (Throwable ignored) {
                }
                throw t;
            }
            this.metadata = parsed;
            this.engine = newEngine;
            this.modelAvailable = true;
        } catch (Throwable t) {
            modelAvailable = false;
            warn("Skill selector model unavailable (" + onnx.getFileName() + "): " + t.getMessage());
        }
    }

    /** Selected skill with diagnostic probabilities and decision metadata. */
    public record Selection(@NotNull CombatSkillId skillId,
                            @NotNull float[] probabilities,
                            @NotNull boolean[] validMask,
                            float temperature,
                            @NotNull String source,
                            @NotNull String bucket) {
    }

    @NotNull
    public Selection select(@NotNull float[] rawObs, @NotNull boolean[] validMask,
                            @NotNull BotContext ctx) {
        ensureLoaded();
        // Re-read the tiny bias file periodically so online tuning applies live.
        if (ctx.tick() % 100 == 1) {
            loadBiasFromModelsDir();
        }
        boolean[] mask = validMask.clone();
        boolean any = false;
        for (boolean b : mask) {
            any |= b;
        }
        if (!any) {
            // Never leave the bot without an action: neutral melee is the
            // safe fallback even if its optional predicate was false.
            mask[CombatSkillId.MELEE_NEUTRAL.ordinal()] = true;
        }

        String bucket = SkillConditions.bucketFor(rawObs);
        float[] logits;
        String source;
        if (modelAvailable && metadata != null && engine != null) {
            try {
                float[] normalized = metadata.normalize(rawObs);
                float[] raw = engine.run(modelKey, normalized);
                if (raw == null || raw.length < metadata.outputDim()) {
                    throw new IOException("empty skill logits");
                }
                // Rule priorities always provide the structural prior so a
                // selector model cannot permanently drown out a sibling skill
                // (e.g. ELYTRA_MACE vs WIND_LAUNCH_SMASH). Model logits are
                // centered across their classes, then blended as a bounded
                // preference signal instead of replacing the rule scores.
                logits = ruleLogits();
                float rawMean = 0f;
                for (int i = 0; i < metadata.outputDim(); i++) {
                    rawMean += raw[i];
                }
                rawMean /= Math.max(1, metadata.outputDim());
                for (int i = 0; i < metadata.outputDim(); i++) {
                    String className = metadata.classes().get(i);
                    int targetIndex = CombatSkillId.fromName(className).ordinal();
                    float bonus = MODEL_BLEND * (raw[i] - rawMean);
                    bonus = Math.max(-MODEL_BONUS_CAP, Math.min(MODEL_BONUS_CAP, bonus));
                    logits[targetIndex] += bonus;
                }
                source = "onnx";
            } catch (Throwable t) {
                modelAvailable = false;
                warn("Skill selector inference failed, using rules: " + t.getMessage());
                logits = ruleLogits();
                source = "rule";
            }
        } else {
            logits = ruleLogits();
            source = "rule";
        }

        // Online contextual-bandit bonus.
        Map<CombatSkillId, Float> bucketBias = bias.get(bucket);
        if (bucketBias != null) {
            for (Map.Entry<CombatSkillId, Float> e : bucketBias.entrySet()) {
                logits[e.getKey().ordinal()] += e.getValue();
            }
        }
        float[] masked = applyMask(logits, mask);
        float temperature = Math.max(0.5f, tier.actionTemperature());
        float[] probs = softmax(masked, temperature);
        int chosenIndex = (temperature > 1.001f)
                ? sample(probs) : argmax(probs);
        CombatSkillId chosen = CombatSkillId.ORDERED[chosenIndex];
        return new Selection(chosen, probs, mask, temperature, source, bucket);
    }

    private static float[] ruleLogits() {
        List<CombatSkillId> ordered = new ArrayList<>(Arrays.asList(CombatSkillId.ORDERED));
        ordered.sort((a, b) -> Float.compare(
                RULE_PRIORITY.getOrDefault(b, 0f), RULE_PRIORITY.getOrDefault(a, 0f)));
        float[] logits = new float[CombatSkillId.ORDERED.length];
        for (int rank = 0; rank < ordered.size(); rank++) {
            // Close rule scores so low-tier temperature can still occasionally
            // pick a suboptimal-but-valid skill.
            logits[ordered.get(rank).ordinal()] = (ordered.size() - 1 - rank) * 0.12f;
        }
        return logits;
    }

    /** Sets invalid-action logits to -inf before softmax. */
    @NotNull
    public static float[] applyMask(@NotNull float[] logits, @NotNull boolean[] validMask) {
        float[] out = logits.clone();
        for (int i = 0; i < out.length; i++) {
            boolean valid = i < validMask.length && validMask[i];
            if (!valid) {
                out[i] = Float.NEGATIVE_INFINITY;
            }
        }
        boolean anyFinite = false;
        for (float v : out) {
            if (Float.isFinite(v)) {
                anyFinite = true;
                break;
            }
        }
        if (!anyFinite) {
            out[CombatSkillId.MELEE_NEUTRAL.ordinal()] = 0f;
        }
        return out;
    }

    @NotNull
    public static float[] softmax(@NotNull float[] logits, float temperature) {
        float t = Math.max(0.05f, temperature);
        float[] out = new float[logits.length];
        double max = Double.NEGATIVE_INFINITY;
        for (float logit : logits) {
            double scaled = logit / (double) t;
            if (Double.isFinite(scaled) && scaled > max) {
                max = scaled;
            }
        }
        double sum = 0.0;
        for (int i = 0; i < logits.length; i++) {
            double scaled = logits[i] / (double) t;
            double value = Double.isFinite(scaled) ? Math.exp(scaled - max) : 0.0;
            out[i] = (float) value;
            sum += value;
        }
        if (sum <= 0.0 || !Double.isFinite(sum)) {
            Arrays.fill(out, 1f / out.length);
            return out;
        }
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) (out[i] / sum);
        }
        return out;
    }

    private int sample(float[] probs) {
        float roll = random.nextFloat();
        float acc = 0f;
        for (int i = 0; i < probs.length; i++) {
            acc += probs[i];
            if (roll <= acc) {
                return i;
            }
        }
        return argmax(probs);
    }

    private static int argmax(float[] values) {
        int best = 0;
        for (int i = 1; i < values.length; i++) {
            if (values[i] > values[best]) {
                best = i;
            }
        }
        return best;
    }

    private void warn(String message) {
        if (warnings != null) {
            warnings.accept(message);
        }
    }

    /** Closes the dedicated ONNX session, if one was loaded. */
    public synchronized void close() {
        modelAvailable = false;
        if (engine != null) {
            try {
                engine.close();
            } catch (Throwable ignored) {
            }
            engine = null;
        }
    }
}
