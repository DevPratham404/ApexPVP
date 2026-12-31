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
 * Melee knockback into an instant crystal:
 * MELEE_HIT -> PLACE_OBSIDIAN -> PLACE_CRYSTAL -> BACKSTEP_DETONATE -> RESET.
 */
public final class HitCrystalSkill implements CombatSkill {

    private long startTick;
    private int phase; // 0 hit, 1 obsidian, 2 crystal, 3 detonate, 4 done
    private long phaseTick = -1;
    @Nullable
    private Block support;
    @Nullable
    private EnderCrystal crystal;
    private boolean hit;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.HIT_CRYSTAL;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        double dist = ctx.dist();
        return ctx.runtime().capabilities().crystals()
                && (ctx.hasSword() || ctx.hasAxe())
                && ctx.hasObsidianLike() && ctx.hasEndCrystal()
                && dist >= 2.0 && dist <= 4.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        phase = 0;
        phaseTick = -1;
        support = null;
        crystal = null;
        hit = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        SkillSupport.aimChest(runtime, target);

        switch (phase) {
            case 0 -> {
                runtime.setModuleState("MELEE_HIT");
                if (ctx.hasSword()) {
                    runtime.swapToMaterial(type -> type.name().endsWith("_SWORD"));
                } else {
                    runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
                }
                runtime.lockHotbar();
                runtime.setMovementOverride(dist > 1.8 ? 1 : 0, 0, true, false, false);
                if (dist <= 3.2) {
                    runtime.queueAttack();
                }
                if (runtime.wasAttackExecutedLastTick()) {
                    hit = true;
                    phase = 1;
                    phaseTick = ctx.tick();
                } else if (ctx.tick() - startTick > 8) {
                    phase = 1;
                    phaseTick = ctx.tick();
                }
            }
            case 1 -> {
                runtime.setModuleState("PLACE_OBSIDIAN");
                if (support == null) {
                    support = SkillSupport.findPlacementBlock(runtime, bot, target);
                }
                if (support == null) {
                    phase = 4;
                    return;
                }
                Material obs = ctx.hasMaterial(Material.OBSIDIAN) ? Material.OBSIDIAN : Material.CRYING_OBSIDIAN;
                if (runtime.swapToMaterial(obs) && runtime.placeBlockAt(support, obs)) {
                    phase = 2;
                    phaseTick = ctx.tick();
                } else if (ctx.tick() - phaseTick > 6) {
                    phase = 4;
                }
            }
            case 2 -> {
                runtime.setModuleState("PLACE_CRYSTAL");
                if (support == null || ctx.tick() - phaseTick < 1) {
                    return;
                }
                if (runtime.swapToMaterial(Material.END_CRYSTAL)
                        && runtime.spawnCrystalOn(support)) {
                    runtime.consumeHeldOne();
                    Location device = support.getLocation().add(0.5, 1.0, 0.5);
                    crystal = SkillSupport.findCrystalNear(device);
                    if (crystal == null) {
                        crystal = SkillSupport.findCrystalNear(device);
                    }
                    phase = 3;
                    phaseTick = ctx.tick();
                } else if (ctx.tick() - phaseTick > 8) {
                    phase = 4;
                }
            }
            case 3 -> {
                runtime.setModuleState("BACKSTEP_DETONATE");
                Location device = support.getLocation().add(0.5, 1.0, 0.5);
                SkillSupport.backstep(runtime, bot, device);
                if (crystal == null || !crystal.isValid()) {
                    crystal = SkillSupport.findCrystalNear(device);
                }
                int gap = runtime.tier().comboSwapGapTicks();
                if (ctx.tick() - phaseTick >= gap) {
                    if (crystal != null && crystal.isValid()
                            && SkillSupport.selfDamageNonLethal(bot, bot.getLocation().distance(device))) {
                        runtime.detonateAt(device, crystal, 6.0f);
                        phase = 4;
                    } else if (ctx.tick() - phaseTick > gap + 12) {
                        if (crystal != null) {
                            runtime.discard(crystal);
                        }
                        phase = 4;
                    }
                }
            }
            default -> runtime.setModuleState("RESET");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return phase >= 4 || ctx.tick() - startTick > 50 || ctx.dist() > 5.5;
    }

    @Override
    public int priorityHint() {
        return 62;
    }
}
