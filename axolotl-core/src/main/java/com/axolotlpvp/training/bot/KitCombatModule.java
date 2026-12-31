package com.axolotlpvp.training.bot;

import com.axolotlpvp.kit.KitCapabilities;
import org.jetbrains.annotations.NotNull;

/**
 * Lightweight kit-aware combat behavior executed inside the shared
 * {@link HybridCombatRuntime}. Modules only plan/queue actions through the
 * runtime so movement, hotbar safety, tier scaling and attack guards stay in
 * one place.
 */
public interface KitCombatModule {

    /** Stable identifier used in diagnostics (e.g. {@code MACE}). */
    @NotNull
    String id();

    /** True when this module should drive bots carrying the supplied kit. */
    boolean canHandle(@NotNull KitCapabilities capabilities);

    /**
     * Advances the module by one tick using the supplied runtime.
     *
     * @return true when the module needs exclusive control this tick (used by
     *         the survival overlay to interrupt healing/hazard handling)
     */
    boolean tick(@NotNull HybridCombatRuntime runtime);
}
