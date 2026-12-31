package com.axolotlpvp.training.bot;

import org.jetbrains.annotations.NotNull;

/**
 * Exact layout of the 52-float ONNX output vector, parsed from
 * {@code <kit>_<tier>.meta.json}. Offsets are never hardcoded in the
 * decoder, so a retrained model with reordered heads stays compatible.
 */
public record BotOutputLayout(
        int totalDim,
        int continuousStart,
        int continuousEnd,
        int binaryStart,
        int binaryEnd,
        @NotNull DiscreteHead forward,
        @NotNull DiscreteHead strafe,
        @NotNull DiscreteHead hotbarSlot,
        @NotNull DiscreteHead useTargetFace,
        @NotNull DiscreteHead useTargetBlockType,
        @NotNull DiscreteHead useActionType
) {

    public BotOutputLayout {
        if (totalDim <= 0) {
            throw new IllegalArgumentException("output total_dim must be positive");
        }
        validateRange("continuous", continuousStart, continuousEnd, totalDim);
        validateRange("binary", binaryStart, binaryEnd, totalDim);
        validateHead(forward, totalDim);
        validateHead(strafe, totalDim);
        validateHead(hotbarSlot, totalDim);
        validateHead(useTargetFace, totalDim);
        validateHead(useTargetBlockType, totalDim);
        validateHead(useActionType, totalDim);
    }

    /** One discrete softmax head: [start, start + count) mapped to schema values. */
    public record DiscreteHead(@NotNull String name, int start, int count, @NotNull int[] values) {
        public DiscreteHead {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("discrete head name is required");
            }
            if (start < 0 || count <= 0) {
                throw new IllegalArgumentException("invalid range for discrete head " + name);
            }
            if (values == null || values.length != count) {
                throw new IllegalArgumentException(
                        "discrete head " + name + " has " + (values == null ? 0 : values.length)
                                + " values for " + count + " classes");
            }
            values = values.clone();
        }

        public int end() {
            return start + count;
        }

        @Override
        public int[] values() {
            return values.clone();
        }

        int[] rawValues() {
            return values;
        }

        public int valueAt(int classIndex) {
            return values[classIndex];
        }
    }

    private static void validateRange(String name, int start, int end, int totalDim) {
        if (start < 0 || end <= start || end > totalDim) {
            throw new IllegalArgumentException(
                    "invalid " + name + " output range [" + start + "," + end + ") for total_dim " + totalDim);
        }
    }

    private static void validateHead(DiscreteHead head, int totalDim) {
        if (head.start() < 0 || head.end() > totalDim) {
            throw new IllegalArgumentException(
                    "discrete head " + head.name() + " range [" + head.start() + "," + head.end()
                            + ") exceeds total_dim " + totalDim);
        }
    }
}
