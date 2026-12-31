package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import com.axolotlpvp.training.bot.modules.SpearTridentCombatModule;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Spear / Trident lunge: charge-release outside melee range and swap to a
 * Mace/Sword on the attack tick for momentum transfer inside range.
 */
public final class LungeSwapSkill implements CombatSkill {

    private final SpearTridentCombatModule delegate = new SpearTridentCombatModule();

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.LUNGE_SWAP;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        return ctx.spearOrTrident() != null && ctx.dist() <= 8.5;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Material spear = ctx.spearOrTrident();
        // Momentum transfer: after a spear/trident hit, swap to Mace/Sword.
        if (runtime.wasAttackExecutedLastTick() && spear != null && runtime.isHolding(spear)) {
            if (ctx.hasMace() && runtime.swapToMaterial(Material.MACE)) {
                runtime.lockHotbar();
                runtime.setModuleState("SWAP_MACE");
                return;
            }
            if (runtime.swapToMeleeWeapon()) {
                runtime.lockHotbar();
                runtime.setModuleState("SWAP_MELEE");
                return;
            }
        }
        if (ctx.dist() <= 3.2 && ctx.hasMace() && !runtime.isHolding(Material.MACE)) {
            // Inside melee range, execute the dash swing with the Mace.
            runtime.swapToMaterial(Material.MACE);
            runtime.lockHotbar();
            runtime.setMovementOverride(ctx.dist() > 1.8 ? 1 : 0, 0, true, false, false);
            runtime.setModuleState("DASH_SWAP");
            runtime.queueAttack();
            return;
        }
        delegate.tick(runtime);
        String state = runtime.getModuleState();
        runtime.setModuleState("LUNGE_" + state);
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return false;
    }

    @Override
    public int priorityHint() {
        return 45;
    }
}
