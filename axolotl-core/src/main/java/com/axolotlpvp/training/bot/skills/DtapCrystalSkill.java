package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Double-tap crystal: DETONATE_FIRST -> REPLACE_CRYSTAL -> DETONATE_SECOND
 * on an existing Obsidian base, with tier-scaled tick gaps.
 */
public final class DtapCrystalSkill implements CombatSkill {

    private long startTick;
    private int step; // 0 first spawn, 1 first detonate, 2 second spawn, 3 second detonate, 4 done
    private long actionTick = -1;
    @Nullable
    private Block base;
    @Nullable
    private EnderCrystal crystal;
    private boolean skipped;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.DTAP_CRYSTAL;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.runtime().capabilities().crystals()) {
            return false;
        }
        if (ctx.runtime().countMaterial(Material.END_CRYSTAL) < 2) {
            return false;
        }
        boolean safe = ctx.hasTotem() || ctx.botHealth() >= Math.min(10.0, ctx.botMaxHealth() * 0.55);
        if (!safe) {
            return false;
        }
        if (ctx.dist() > 6.0) {
            return false;
        }
        return SkillSupport.findExistingCrystalBase(ctx.bot(), ctx.target()) != null;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        step = 0;
        actionTick = -1;
        base = null;
        crystal = null;
        skipped = ctx.runtime().random().nextFloat() > ctx.tier().advancedSkillChance();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        SkillSupport.aimChest(runtime, target);
        int gap = runtime.tier().comboSwapGapTicks();
        if (skipped) {
            step = 4;
            runtime.setModuleState("SKIP_LOW_TIER");
            return;
        }

        if (base == null || !HybridCombatRuntime.isCrystalBase(base.getType())) {
            base = SkillSupport.findExistingCrystalBase(bot, target);
            if (base == null) {
                step = 4;
                return;
            }
        }
        Location device = base.getLocation().add(0.5, 1.0, 0.5);

        switch (step) {
            case 0 -> {
                runtime.setModuleState("DETONATE_FIRST");
                SkillSupport.backstep(runtime, bot, device);
                if (actionTick < 0) {
                    if (runtime.swapToMaterial(Material.END_CRYSTAL)
                            && runtime.spawnCrystalOn(base)) {
                        runtime.consumeHeldOne();
                        crystal = SkillSupport.findCrystalNear(device);
                        actionTick = ctx.tick();
                    }
                } else if (ctx.tick() - actionTick >= gap) {
                    if (crystal != null && crystal.isValid()) {
                        detonate(runtime, bot, device, crystal);
                        step = 1;
                        actionTick = ctx.tick();
                    } else {
                        step = 4;
                    }
                }
            }
            case 1 -> {
                runtime.setModuleState("REPLACE_CRYSTAL");
                runtime.lockHotbar();
                if (ctx.tick() - actionTick >= 1) {
                    if (runtime.swapToMaterial(Material.END_CRYSTAL)
                            && runtime.spawnCrystalOn(base)) {
                        runtime.consumeHeldOne();
                        crystal = SkillSupport.findCrystalNear(device);
                        // Next tick begins the second detonation wait.
                        step = 2;
                        actionTick = ctx.tick();
                    } else if (ctx.tick() - actionTick > gap + 6) {
                        step = 4;
                    }
                }
            }
            case 2 -> {
                runtime.setModuleState("DETONATE_SECOND");
                SkillSupport.backstep(runtime, bot, device);
                if (ctx.tick() - actionTick >= gap) {
                    if (crystal != null && crystal.isValid()) {
                        detonate(runtime, bot, device, crystal);
                        step = 3;
                        actionTick = ctx.tick();
                    } else {
                        step = 4;
                    }
                }
            }
            default -> {
                runtime.setModuleState("RESET");
            }
        }
        if (dist < 2.4) {
            SkillSupport.backstep(runtime, bot, device);
        }
        if (step < 4 && (crystal != null && !crystal.isValid()) && step == 2) {
            crystal = SkillSupport.findCrystalNear(device);
        }
    }

    private static void detonate(@NotNull HybridCombatRuntime runtime,
                                 @NotNull Player bot,
                                 @NotNull Location device,
                                 @NotNull EnderCrystal crystal) {
        double botDist = bot.getLocation().distance(device);
        if (!SkillSupport.selfDamageNonLethal(bot, botDist) && botDist < 5.0) {
            // Keep stepping away until the blast is non-lethal.
            SkillSupport.backstep(runtime, bot, device);
            return;
        }
        runtime.detonateAt(device, crystal, 6.0f);
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return step >= 3 || ctx.tick() - startTick > 55 || ctx.dist() > 7.0;
    }

    @Override
    public int priorityHint() {
        return 67;
    }
}
