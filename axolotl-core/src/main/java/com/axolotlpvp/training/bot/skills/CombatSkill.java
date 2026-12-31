package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.jetbrains.annotations.NotNull;

/**
 * Atomic macro-action skill (roughly 5-60 ticks) built on the shared
 * {@link HybridCombatRuntime} planning API.
 */
public interface CombatSkill {

    @NotNull
    CombatSkillId id();

    /** Item/cooldown/HP/target/capability gate checked before selection. */
    boolean canExecute(@NotNull BotContext ctx);

    /** Resets per-episode state. Called once when the skill is selected. */
    void start(@NotNull BotContext ctx);

    /** Plans one tick through the runtime; never bypasses shared guards. */
    void tick(@NotNull BotContext ctx);

    /** True when the macro action naturally completed (selector may re-plan). */
    boolean isFinished(@NotNull BotContext ctx);

    /** Higher values win safety overrides (healing/void recovery). */
    int priorityHint();
}
