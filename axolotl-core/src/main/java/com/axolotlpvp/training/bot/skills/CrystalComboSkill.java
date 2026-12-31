package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.modules.CrystalCombatModule;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

/**
 * Crystal combo macro action. Delegates the existing tier-scaled
 * {@code WAIT_GROUND -> PLACE_OBSIDIAN -> PLACE_CRYSTAL -> DETONATE} state
 * machine (plus Respawn Anchor / Rail + TNT Minecart support) so none of the
 * self-damage backstep or support-selection logic is duplicated.
 */
public final class CrystalComboSkill implements CombatSkill {

    private final CrystalCombatModule delegate = new CrystalCombatModule();

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.CRYSTAL_COMBO;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.runtime().capabilities().crystals() && !ctx.runtime().capabilities().carts()) {
            return false;
        }
        boolean crystal = ctx.hasMaterial(Material.OBSIDIAN) && ctx.hasMaterial(Material.END_CRYSTAL);
        boolean anchor = ctx.hasMaterial(Material.RESPAWN_ANCHOR) && ctx.hasMaterial(Material.GLOWSTONE);
        boolean cart = ctx.hasMaterial(Material.RAIL) && ctx.hasMaterial(Material.TNT_MINECART);
        return crystal || anchor || cart;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        delegate.tick(ctx.runtime());
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return false;
    }

    @Override
    public int priorityHint() {
        return 60;
    }
}
