package com.axolotlpvp.training.bot;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Isolates all {@code ai.onnxruntime} imports from the plugin.
 *
 * <p>If Paper failed to load the runtime library, this class is never
 * successfully linked and {@link OnnxBotModelManager} catches the linkage
 * error so the rest of AxolotlPvP still boots and falls back to the legacy bot.</p>
 */
final class OnnxInferenceEngine implements AutoCloseable {

    private final OrtEnvironment environment;
    private final Map<String, LoadedSession> sessions = new LinkedHashMap<>();

    OnnxInferenceEngine() throws OrtException {
        this.environment = OrtEnvironment.getEnvironment();
    }

    synchronized void load(@NotNull String key,
                           @NotNull Path onnxPath,
                           int expectedInputDim,
                           int expectedOutputDim) throws OrtException {
        closeSession(key);

        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        OrtSession session = null;
        try {
            options.setIntraOpNumThreads(1);
            options.setInterOpNumThreads(1);
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            session = environment.createSession(onnxPath.toString(), options);

            if (session.getNumInputs() != 1 || session.getNumOutputs() != 1) {
                throw new OrtException("ONNX model must have exactly 1 input and 1 output, found "
                        + session.getNumInputs() + " / " + session.getNumOutputs());
            }
            String inputName = session.getInputNames().iterator().next();
            String outputName = session.getOutputNames().iterator().next();
            sessions.put(key, new LoadedSession(session, inputName, outputName,
                    expectedInputDim, expectedOutputDim));
            session = null; // ownership transferred
        } finally {
            if (session != null) {
                try {
                    session.close();
                } catch (OrtException ignored) {
                }
            }
            options.close();
        }
    }

    @Nullable
    synchronized float[] run(@NotNull String key, @NotNull float[] normalizedInput) throws OrtException {
        LoadedSession loaded = sessions.get(key);
        if (loaded == null) {
            return null;
        }
        int inputDim = normalizedInput.length;
        if (inputDim != loaded.inputDim()) {
            throw new OrtException("Input dimension mismatch for " + key + ": expected "
                    + loaded.inputDim() + ", got " + inputDim);
        }

        long[] shape = {1L, inputDim};
        try (OnnxTensor tensor = OnnxTensor.createTensor(
                environment, FloatBuffer.wrap(normalizedInput), shape);
             OrtSession.Result result = loaded.session().run(
                     Collections.singletonMap(loaded.inputName(), tensor))) {
            OnnxValue value = result.get(0);
            if (!(value instanceof OnnxTensor outputTensor)) {
                throw new OrtException("ONNX output for " + key + " is not a float tensor");
            }
            FloatBuffer buffer = outputTensor.getFloatBuffer();
            float[] output = new float[buffer.remaining()];
            buffer.get(output);
            if (output.length < loaded.outputDim()) {
                throw new OrtException("Output dimension mismatch for " + key + ": expected "
                        + loaded.outputDim() + ", got " + output.length);
            }
            return output;
        }
    }

    synchronized void unloadAll() {
        for (String key : sessions.keySet().toArray(new String[0])) {
            closeSession(key);
        }
    }

    private void closeSession(@NotNull String key) {
        LoadedSession loaded = sessions.remove(key);
        if (loaded != null) {
            try {
                loaded.session().close();
            } catch (OrtException ignored) {
            }
        }
    }

    @Override
    public synchronized void close() {
        unloadAll();
        try {
            environment.close();
        } catch (Throwable ignored) {
        }
    }

    private record LoadedSession(
            @NotNull OrtSession session,
            @NotNull String inputName,
            @NotNull String outputName,
            int inputDim,
            int outputDim
    ) {
    }
}
