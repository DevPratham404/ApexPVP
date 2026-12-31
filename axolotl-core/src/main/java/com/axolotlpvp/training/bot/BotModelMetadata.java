package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.RecorderSchema;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parsed {@code <kit>_<tier>.meta.json} contract emitted by
 * {@code ml/train_bot.py}.
 *
 * <p>Holds the ordered 58 input columns, per-column scaler mean/std, and the
 * exact output offsets/class values. Normalization is always
 * {@code (x - mean) / std} in {@code input_columns} order; non-continuous
 * columns carry the identity scaler (mean 0, std 1) in the metadata.</p>
 */
public final class BotModelMetadata {

    private final int schemaVersion;
    private final String kit;
    private final String tier;
    private final List<String> inputColumns;
    private final float[] mean;
    private final float[] std;
    private final BotOutputLayout outputLayout;

    private BotModelMetadata(int schemaVersion,
                             @NotNull String kit,
                             @NotNull String tier,
                             @NotNull List<String> inputColumns,
                             @NotNull float[] mean,
                             @NotNull float[] std,
                             @NotNull BotOutputLayout outputLayout) {
        this.schemaVersion = schemaVersion;
        this.kit = kit;
        this.tier = tier;
        this.inputColumns = Collections.unmodifiableList(new ArrayList<>(inputColumns));
        this.mean = mean.clone();
        this.std = std.clone();
        this.outputLayout = outputLayout;
    }

    @NotNull
    public static BotModelMetadata parse(@NotNull Path metaPath) throws IOException {
        String json = Files.readString(metaPath, StandardCharsets.UTF_8);
        try {
            return parseJson(json);
        } catch (RuntimeException e) {
            throw new IOException("Invalid ONNX bot metadata " + metaPath + ": " + e.getMessage(), e);
        }
    }

    @NotNull
    public static BotModelMetadata parseJson(@NotNull String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (root == null) {
            throw new IllegalArgumentException("metadata root must be a JSON object");
        }

        int schemaVersion = root.has("schema_version") ? requireInt(root, "schema_version") : 1;
        String kit = requireString(root, "kit");
        String tier = requireString(root, "tier");

        List<String> inputColumns = readStringList(requireArray(root, "input_columns"), "input_columns");
        if (inputColumns.size() != RecorderSchema.OBSERVATION_COUNT) {
            throw new IllegalArgumentException("input_columns must contain exactly "
                    + RecorderSchema.OBSERVATION_COUNT + " columns, found " + inputColumns.size());
        }

        JsonObject scaler = requireObject(root, "scaler");
        float[] mean = readFloatArray(scaler, "mean", inputColumns.size());
        float[] std = readFloatArray(scaler, "std", inputColumns.size());

        JsonObject output = requireObject(root, "output");
        int totalDim = requireInt(output, "total_dim");
        JsonObject continuous = requireObject(output, "continuous");
        int contStart = requireInt(continuous, "start");
        int contEnd = requireInt(continuous, "end");
        JsonObject binary = requireObject(output, "binary");
        int binStart = requireInt(binary, "start");
        int binEnd = requireInt(binary, "end");

        JsonArray discreteArray = requireArray(output, "discrete");
        Map<String, BotOutputLayout.DiscreteHead> heads = new LinkedHashMap<>();
        for (JsonElement element : discreteArray) {
            if (!element.isJsonObject()) {
                throw new IllegalArgumentException("output.discrete entries must be objects");
            }
            JsonObject headObj = element.getAsJsonObject();
            String name = requireString(headObj, "name");
            int start = requireInt(headObj, "start");
            int classes = requireInt(headObj, "classes");
            JsonArray valuesArray = requireArray(headObj, "values");
            int[] values = new int[valuesArray.size()];
            for (int i = 0; i < values.length; i++) {
                values[i] = asInt(valuesArray.get(i), "output.discrete." + name + ".values[" + i + "]");
            }
            if (values.length != classes) {
                throw new IllegalArgumentException("output.discrete." + name + " declares "
                        + classes + " classes but lists " + values.length + " values");
            }
            heads.put(name, new BotOutputLayout.DiscreteHead(name, start, classes, values));
        }

        BotOutputLayout layout = new BotOutputLayout(
                totalDim, contStart, contEnd, binStart, binEnd,
                requireHead(heads, "forward"),
                requireHead(heads, "strafe"),
                requireHead(heads, "hotbarSlot"),
                requireHead(heads, "useTargetFace"),
                requireHead(heads, "useTargetBlockType"),
                requireHead(heads, "useActionType"));

        if (contEnd - contStart < 7) {
            throw new IllegalArgumentException("continuous output head must contain at least 7 values");
        }
        if (binEnd - binStart < 7) {
            throw new IllegalArgumentException("binary output head must contain at least 7 values");
        }

        return new BotModelMetadata(schemaVersion, kit, tier, inputColumns, mean, std, layout);
    }

    /**
     * True when the metadata's ordered input columns exactly match the 58
     * observation columns defined by {@link RecorderSchema}.
     */
    public boolean matchesRecorderSchema() {
        return inputColumns.size() == RecorderSchema.OBSERVATION_COUNT
                && Arrays.asList(RecorderSchema.OBSERVATION_COLUMNS).equals(inputColumns);
    }

    /**
     * Applies the exact metadata scaler: {@code out[i] = (raw[i] - mean[i]) / std[i]}.
     * Non-finite observations and a non-finite/zero std are safely guarded so
     * the model never receives NaN/Inf.
     */
    @NotNull
    public float[] normalize(@NotNull float[] rawObs) {
        return normalize(rawObs, new float[inputColumns.size()]);
    }

    @NotNull
    public float[] normalize(@NotNull float[] rawObs, @NotNull float[] out) {
        int n = inputColumns.size();
        if (rawObs == null || rawObs.length != n) {
            throw new IllegalArgumentException("Expected " + n + " raw observations, got "
                    + (rawObs == null ? "null" : rawObs.length));
        }
        if (out == null || out.length != n) {
            throw new IllegalArgumentException("Normalized output buffer must have length " + n);
        }
        for (int i = 0; i < n; i++) {
            double v = rawObs[i];
            if (!Double.isFinite(v)) {
                v = 0.0;
            }
            double m = mean[i];
            if (!Double.isFinite(m)) {
                m = 0.0;
            }
            double s = std[i];
            if (!Double.isFinite(s) || Math.abs(s) < 1e-12) {
                // Matches the Python scaler guard for zero-variance continuous columns.
                s = 1e-6;
            }
            double normalized = (v - m) / s;
            out[i] = Double.isFinite(normalized) ? (float) normalized : 0f;
        }
        return out;
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    @NotNull
    public String kit() {
        return kit;
    }

    @NotNull
    public String tier() {
        return tier;
    }

    @NotNull
    public List<String> inputColumns() {
        return inputColumns;
    }

    public int inputDim() {
        return inputColumns.size();
    }

    @NotNull
    public float[] mean() {
        return mean.clone();
    }

    @NotNull
    public float[] std() {
        return std.clone();
    }

    @NotNull
    public BotOutputLayout outputLayout() {
        return outputLayout;
    }

    private static BotOutputLayout.DiscreteHead requireHead(
            @NotNull Map<String, BotOutputLayout.DiscreteHead> heads, @NotNull String name) {
        BotOutputLayout.DiscreteHead head = heads.get(name);
        if (head == null) {
            throw new IllegalArgumentException("output.discrete is missing required head '" + name + "'");
        }
        return head;
    }

    private static JsonObject requireObject(JsonObject parent, String field) {
        JsonElement el = parent.get(field);
        if (el == null || !el.isJsonObject()) {
            throw new IllegalArgumentException("missing object field '" + field + "'");
        }
        return el.getAsJsonObject();
    }

    private static JsonArray requireArray(JsonObject parent, String field) {
        JsonElement el = parent.get(field);
        if (el == null || !el.isJsonArray()) {
            throw new IllegalArgumentException("missing array field '" + field + "'");
        }
        return el.getAsJsonArray();
    }

    private static String requireString(JsonObject parent, String field) {
        JsonElement el = parent.get(field);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("missing string field '" + field + "'");
        }
        String value = el.getAsString();
        if (value.isBlank()) {
            throw new IllegalArgumentException("field '" + field + "' must not be blank");
        }
        return value;
    }

    private static int requireInt(JsonObject parent, String field) {
        JsonElement el = parent.get(field);
        if (el == null) {
            throw new IllegalArgumentException("missing int field '" + field + "'");
        }
        return asInt(el, field);
    }

    private static int asInt(JsonElement el, String label) {
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("field '" + label + "' must be a number");
        }
        double value = el.getAsDouble();
        if (!Double.isFinite(value) || value != Math.rint(value)
                || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("field '" + label + "' must be an integer");
        }
        return (int) value;
    }

    private static List<String> readStringList(JsonArray array, String label) {
        List<String> values = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            JsonElement el = array.get(i);
            if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException(label + "[" + i + "] must be a string");
            }
            values.add(el.getAsString());
        }
        return values;
    }

    private static float[] readFloatArray(JsonObject parent, String field, int expectedLength) {
        JsonArray array = requireArray(parent, field);
        if (array.size() != expectedLength) {
            throw new IllegalArgumentException("scaler." + field + " must contain " + expectedLength
                    + " numbers, found " + array.size());
        }
        float[] values = new float[expectedLength];
        for (int i = 0; i < expectedLength; i++) {
            JsonElement el = array.get(i);
            if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("scaler." + field + "[" + i + "] must be a number");
            }
            double value = el.getAsDouble();
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("scaler." + field + "[" + i + "] must be finite");
            }
            values[i] = (float) value;
        }
        return values;
    }
}
