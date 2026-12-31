package com.axolotlpvp.training.bot;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registry and inference entry point for the Behavior Cloning ONNX models.
 *
 * <p>On enable it scans {@code plugins/AxolotlPvP/models/} for
 * {@code <kit>_<tier>.onnx} + matching {@code <kit>_<tier>.meta.json} pairs.
 * A missing requested tier (including the synthetic {@code LT5..HT1} skill
 * tiers) transparently falls back to {@code <kit>_base}. If no model exists
 * for a kit at all, callers keep using {@code BotAIController}.</p>
 */
public final class OnnxBotModelManager {

    /** Fully-qualified class used to probe whether Paper loaded the runtime. */
    private static final String ONNX_RUNTIME_PROBE = "ai.onnxruntime.OrtEnvironment";

    private final Plugin plugin;
    private final File modelsDir;
    private final Map<String, LoadedModel> models = new ConcurrentHashMap<>();
    private final AtomicInteger inferenceErrors = new AtomicInteger();

    private OnnxInferenceEngine engine;
    private volatile boolean closed = true;

    public OnnxBotModelManager(@NotNull Plugin plugin) {
        this.plugin = plugin;
        this.modelsDir = new File(plugin.getDataFolder(), "models");
    }

    /** Scans the models directory and loads every valid ONNX/meta pair. */
    public synchronized void initialize() {
        closed = false;
        models.clear();
        if (engine != null) {
            engine.unloadAll();
        }
        if (!isRuntimeClassPresent()) {
            plugin.getLogger().warning("ONNX Runtime library is not available on the plugin classpath; "
                    + "Behavior Cloning bots are disabled and practice bots fall back to BotAIController.");
            return;
        }
        try {
            if (engine == null) {
                engine = new OnnxInferenceEngine();
            }
        } catch (Throwable t) {
            engine = null;
            plugin.getLogger().warning("Failed to initialize ONNX Runtime: " + t.getMessage());
            return;
        }
        scanModels();
    }

    /** Closes all sessions and re-scans the models directory without restarting. */
    public synchronized void reload() {
        if (closed) {
            initialize();
            return;
        }
        models.clear();
        if (engine == null) {
            initialize();
            return;
        }
        engine.unloadAll();
        scanModels();
    }

    private void scanModels() {
        if (!modelsDir.isDirectory()) {
            plugin.getLogger().info("ONNX bot model directory not found: " + modelsDir.getAbsolutePath()
                    + " (copy <kit>_<tier>.onnx + .meta.json here to enable ML bots).");
            return;
        }
        File[] files = modelsDir.listFiles((dir, name) -> name.endsWith(".onnx"));
        if (files == null || files.length == 0) {
            plugin.getLogger().info("No .onnx bot models found in " + modelsDir.getAbsolutePath());
            return;
        }
        Arrays.sort(files, Comparator.comparing(File::getName));

        for (File onnxFile : files) {
            String fileName = onnxFile.getName();
            // Macro-action skill selector artifacts have their own metadata
            // contract and are loaded by SkillSelector, not the BC policy manager.
            if (fileName.endsWith("_skill_selector.onnx")) {
                continue;
            }
            String baseName = fileName.substring(0, fileName.length() - ".onnx".length());
            File metaFile = new File(modelsDir, baseName + ".meta.json");
            if (!metaFile.isFile()) {
                plugin.getLogger().warning("Skipping " + fileName + ": missing " + metaFile.getName());
                continue;
            }
            try {
                BotModelMetadata metadata = BotModelMetadata.parse(metaFile.toPath());
                if (!metadata.matchesRecorderSchema()) {
                    plugin.getLogger().warning("Skipping " + fileName + ": meta input_columns do not match "
                            + "RecorderSchema.OBSERVATION_COLUMNS (58 columns in exact order).");
                    continue;
                }
                String metaKey = (metadata.kit() + "_" + metadata.tier()).toLowerCase(Locale.ROOT);
                String key = baseName.toLowerCase(Locale.ROOT);
                if (!metaKey.equals(key)) {
                    plugin.getLogger().warning("Model " + fileName + " declares kit/tier '" + metaKey
                            + "' in metadata; registering it under filename key '" + key + "'.");
                }
                Path onnxPath = onnxFile.toPath();
                engine.load(key, onnxPath, metadata.inputDim(), metadata.outputLayout().totalDim());
                models.put(key, new LoadedModel(key, metadata, onnxPath));
                plugin.getLogger().info("Loaded ONNX bot model '" + key + "' ("
                        + metadata.inputDim() + " -> " + metadata.outputLayout().totalDim()
                        + ", " + metadata.kit() + "/" + metadata.tier() + ")");
            } catch (Throwable t) {
                plugin.getLogger().warning("Failed to load ONNX bot model " + fileName + ": " + t);
            }
        }
        if (models.isEmpty()) {
            plugin.getLogger().warning("No valid ONNX bot models loaded from " + modelsDir.getAbsolutePath());
        } else {
            plugin.getLogger().info("ONNX bot models ready (" + models.size() + "): " + getLoadedModels());
        }
    }

    private static boolean isRuntimeClassPresent() {
        try {
            Class.forName(ONNX_RUNTIME_PROBE, false, OnnxBotModelManager.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Runs inference with deterministic decoding (temperature 1.0).
     *
     * @return decoded action, or {@code null} when no model exists for the kit
     *         (caller should use the legacy bot) or inference failed.
     */
    @Nullable
    public BotAction predict(@NotNull String kitId, @Nullable String tier, @NotNull float[] rawObs) {
        return predict(kitId, tier, rawObs, null, null);
    }

    /**
     * Runs inference and decodes with the supplied skill tier (temperature and
     * optional stochastic sampling). Falls back to {@code <kit>_base} when the
     * requested tier artifact is absent.
     */
    @Nullable
    public BotAction predict(@NotNull String kitId,
                             @Nullable String tier,
                             @NotNull float[] rawObs,
                             @Nullable BotTierProfile profile,
                             @Nullable Random random) {
        BotPrediction prediction = predictDetailed(kitId, tier, rawObs, profile, random);
        return prediction != null ? prediction.action() : null;
    }

    /**
     * Same as {@link #predict} but also returns raw head probabilities for
     * diagnostics. Callers that do not need probabilities should use
     * {@link #predict}.
     */
    @Nullable
    public BotPrediction predictDetailed(@NotNull String kitId,
                                         @Nullable String tier,
                                         @NotNull float[] rawObs,
                                         @Nullable BotTierProfile profile,
                                         @Nullable Random random) {
        if (rawObs == null) {
            return null;
        }
        LoadedModel model = lookup(kitId, tier);
        OnnxInferenceEngine currentEngine = engine;
        if (model == null || currentEngine == null || closed) {
            return null;
        }
        try {
            float[] normalized = model.metadata().normalize(rawObs);
            float[] raw = currentEngine.run(model.key(), normalized);
            if (raw == null) {
                return null;
            }
            BotOutputLayout layout = model.metadata().outputLayout();
            float temperature = profile != null ? profile.actionTemperature() : 1.0f;
            Random rng = (random != null && temperature > 1.0001f) ? random : null;
            BotAction action = BotAction.decode(raw, layout, temperature, rng);
            float[] forwardProb = BotAction.softmax(raw, layout.forward());
            float[] strafeProb = BotAction.softmax(raw, layout.strafe());
            float[] hotbarProb = BotAction.softmax(raw, layout.hotbarSlot());
            float attackProb = BotAction.sigmoid(raw[layout.binaryStart() + 3]);
            inferenceErrors.set(0);
            return new BotPrediction(action, forwardProb, strafeProb, hotbarProb,
                    attackProb, temperature);
        } catch (Throwable t) {
            int count = inferenceErrors.incrementAndGet();
            if (count == 1 || count % 100 == 0) {
                plugin.getLogger().warning("ONNX bot inference failed for " + model.key()
                        + " (failure #" + count + "): " + t);
            }
            return null;
        }
    }

    /** True when any model (or its {@code _base} fallback) is loaded for the kit. */
    public boolean hasModel(@Nullable String kitId) {
        if (kitId == null || kitId.isBlank()) {
            return false;
        }
        String prefix = kitId.toLowerCase(Locale.ROOT) + "_";
        for (String key : models.keySet()) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasModel(@Nullable String kitId, @Nullable String tier) {
        return lookup(kitId, tier) != null;
    }

    @Nullable
    public BotModelMetadata getMetadata(@Nullable String kitId, @Nullable String tier) {
        LoadedModel model = lookup(kitId, tier);
        return model != null ? model.metadata() : null;
    }

    /** Key that will actually be used for a lookup (including base fallback), or null. */
    @Nullable
    public String resolveModelKey(@Nullable String kitId, @Nullable String tier) {
        LoadedModel model = lookup(kitId, tier);
        return model != null ? model.key() : null;
    }

    @NotNull
    public List<String> getLoadedModels() {
        List<String> keys = new ArrayList<>(models.keySet());
        Collections.sort(keys);
        return keys;
    }

    public boolean isRuntimeAvailable() {
        return !closed && engine != null;
    }

    public boolean isClosed() {
        return closed;
    }

    private LoadedModel lookup(@Nullable String kitId, @Nullable String tier) {
        if (kitId == null || kitId.isBlank()) {
            return null;
        }
        String kit = kitId.toLowerCase(Locale.ROOT);
        String requested = (tier == null || tier.isBlank()) ? "base" : tier.toLowerCase(Locale.ROOT);
        LoadedModel model = models.get(kit + "_" + requested);
        if (model == null) {
            model = models.get(kit + "_base");
        }
        return model;
    }

    /** Closes all OrtSession instances and the shared OrtEnvironment. */
    public synchronized void shutdown() {
        closed = true;
        models.clear();
        if (engine != null) {
            try {
                engine.close();
            } catch (Throwable t) {
                plugin.getLogger().warning("Error while closing ONNX Runtime: " + t.getMessage());
            } finally {
                engine = null;
            }
        }
    }

    private record LoadedModel(String key, BotModelMetadata metadata, Path onnxPath) {
    }
}
