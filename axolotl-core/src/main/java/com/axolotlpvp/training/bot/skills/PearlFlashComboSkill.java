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
 * Pearl-flash combo: AIM_THROW_PEARL -> WAIT_LAND -> FLASH_HIT -> CHAIN_CRYSTAL
 * -> optional CHAIN_ANCHOR -> RESET.
 */
public final class PearlFlashComboSkill implements CombatSkill {

    private long startTick;
    private long throwTick = -1;
    private long phaseTick = -1;
    private int phase; // 0 throw, 1 wait, 2 flash hit, 3 crystal, 4 anchor, 5 done
    private boolean hit;
    @Nullable
    private Block support;
    @Nullable
    private EnderCrystal crystal;
    @Nullable
    private Block anchorBlock;
    @Nullable
    private Location anchorDevice;
    private boolean skipped;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.PEARL_FLASH_COMBO;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.hasPearl()) {
            return false;
        }
        if (!ctx.runtime().canThrowAggressivePearl()) {
            return false;
        }
        boolean crystalSetup = ctx.hasObsidianLike() && ctx.hasEndCrystal();
        boolean anchorSetup = ctx.hasRespawnAnchor() && ctx.hasGlowstone();
        if (!crystalSetup && !anchorSetup) {
            return false;
        }
        if (ctx.botHealth() < 12.0 && !ctx.runtime().hasOffhandTotem()) {
            return false;
        }
        double dist = ctx.dist();
        if (dist > 18.0) {
            return false;
        }
        if (dist >= 4.0) {
            return true;
        }
        // Inside 4 blocks only when retreating, behind cover or healing.
        return !ctx.hasLineOfSight() || ctx.runtime().isRetreatingOrHealing();
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        throwTick = -1;
        phaseTick = -1;
        phase = 0;
        hit = false;
        support = null;
        crystal = null;
        anchorBlock = null;
        anchorDevice = null;
        skipped = ctx.runtime().random().nextFloat() > ctx.tier().advancedSkillChance();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        int gap = runtime.tier().comboSwapGapTicks();
        if (skipped) {
            phase = 5;
            runtime.setModuleState("SKIP_LOW_TIER");
            return;
        }

        switch (phase) {
            case 0 -> {
                runtime.setModuleState("AIM_THROW_PEARL");
                SkillSupport.aimWithLead(runtime, target, SkillSupport.leadTicks(dist), 0.3);
                if (runtime.swapToMaterial(Material.ENDER_PEARL)) {
                    Location aim = target.getLocation().clone().add(0.0, 0.8, 0.0);
                    HybridCombatRuntime.PearlIntent intent =
                            ctx.hasObsidianLike() && ctx.hasEndCrystal()
                                    ? HybridCombatRuntime.PearlIntent.FLASH_CRYSTAL
                                    : HybridCombatRuntime.PearlIntent.FLASH_ANCHOR;
                    if (runtime.throwPearlAt(aim, intent)) {
                        throwTick = ctx.tick();
                        phase = 1;
                        phaseTick = ctx.tick();
                    }
                }
            }
            case 1 -> {
                runtime.setModuleState("WAIT_LAND");
                runtime.setMovementOverride(dist > 3.0 ? 1 : 0, 0, true, false, false);
                long elapsed = ctx.tick() - phaseTick;
                if ((elapsed >= 4 && dist <= 4.5) || elapsed > 32) {
                    phase = 2;
                    phaseTick = ctx.tick();
                }
            }
            case 2 -> {
                runtime.setModuleState("FLASH_HIT");
                SkillSupport.aimChest(runtime, target);
                if (ctx.hasSword()) {
                    runtime.swapToMaterial(type -> type.name().endsWith("_SWORD"));
                } else if (ctx.hasAxe()) {
                    runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
                }
                runtime.lockHotbar();
                runtime.setMovementOverride(dist > 1.2 ? 1 : 0, 0, true, false, false);
                if (dist <= 3.4) {
                    runtime.queueAttack();
                }
                if (runtime.wasAttackExecutedLastTick()) {
                    hit = true;
                }
                if (hit || ctx.tick() - phaseTick > 6) {
                    phase = 3;
                    phaseTick = ctx.tick();
                }
            }
            case 3 -> {
                runtime.setModuleState("CHAIN_CRYSTAL");
                if (!ctx.hasObsidianLike() || !ctx.hasEndCrystal()) {
                    phase = 4;
                    phaseTick = ctx.tick();
                    return;
                }
                if (support == null) {
                    support = SkillSupport.findPlacementBlock(runtime, bot, target);
                    if (support == null) {
                        phase = 4;
                        phaseTick = ctx.tick();
                        return;
                    }
                    Material obs = ctx.hasMaterial(Material.OBSIDIAN) ? Material.OBSIDIAN : Material.CRYING_OBSIDIAN;
                    if (!HybridCombatRuntime.isCrystalBase(support.getType())) {
                        if (!runtime.swapToMaterial(obs) || !runtime.placeBlockAt(support, obs)) {
                            if (ctx.tick() - phaseTick > gap + 8) {
                                phase = 4;
                                phaseTick = ctx.tick();
                            }
                            return;
                        }
                    }
                    phaseTick = ctx.tick();
                    return;
                }
                if (crystal == null) {
                    if (ctx.tick() - phaseTick < Math.max(1, gap / 2)) {
                        return;
                    }
                    if (runtime.swapToMaterial(Material.END_CRYSTAL)
                            && runtime.spawnCrystalOn(support)) {
                        runtime.consumeHeldOne();
                        crystal = SkillSupport.findCrystalNear(
                                support.getLocation().add(0.5, 1.0, 0.5));
                        phaseTick = ctx.tick();
                    } else if (ctx.tick() - phaseTick > gap + 8) {
                        phase = 4;
                        phaseTick = ctx.tick();
                    }
                    return;
                }
                Location device = support.getLocation().add(0.5, 1.0, 0.5);
                SkillSupport.backstep(runtime, bot, device);
                if (ctx.tick() - phaseTick >= gap) {
                    if (crystal.isValid() && SkillSupport.selfDamageNonLethal(
                            bot, bot.getLocation().distance(device))) {
                        runtime.detonateAt(device, crystal, 6.0f);
                        crystal = null;
                        phase = 4;
                        phaseTick = ctx.tick();
                    } else if (ctx.tick() - phaseTick > gap + 12) {
                        runtime.discard(crystal);
                        crystal = null;
                        phase = 4;
                        phaseTick = ctx.tick();
                    }
                }
            }
            case 4 -> {
                runtime.setModuleState("CHAIN_ANCHOR");
                boolean lowOrTotem = target.getHealth() <= 8.0 || dist <= 4.0;
                if (!ctx.hasRespawnAnchor() || !ctx.hasGlowstone()
                        || ctx.tick() - phaseTick > 4 * gap + 6 || !lowOrTotem) {
                    phase = 5;
                    return;
                }
                if (anchorBlock == null) {
                    anchorBlock = SkillSupport.findPlacementBlock(runtime, bot, target);
                    if (anchorBlock == null) {
                        phase = 5;
                        return;
                    }
                    if (runtime.swapToMaterial(Material.RESPAWN_ANCHOR)
                            && runtime.placeBlockAt(anchorBlock, Material.RESPAWN_ANCHOR)) {
                        phaseTick = ctx.tick();
                        return;
                    }
                    phase = 5;
                    return;
                }
                if (anchorDevice == null) {
                    if (ctx.tick() - phaseTick < gap) {
                        return;
                    }
                    if (runtime.swapToMaterial(Material.GLOWSTONE)
                            && runtime.chargeAnchor(anchorBlock)) {
                        anchorDevice = anchorBlock.getLocation().add(0.5, 0.5, 0.5);
                        phaseTick = ctx.tick();
                    } else if (ctx.tick() - phaseTick > gap + 8) {
                        phase = 5;
                    }
                    return;
                }
                SkillSupport.backstep(runtime, bot, anchorDevice);
                if (ctx.tick() - phaseTick >= gap + 2) {
                    if (SkillSupport.selfDamageNonLethal(bot, bot.getLocation().distance(anchorDevice))) {
                        runtime.detonateAt(anchorDevice, null, 5.0f);
                        anchorBlock = null;
                        anchorDevice = null;
                    }
                    phase = 5;
                }
            }
            default -> runtime.setModuleState("RESET");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return phase >= 5 || ctx.tick() - startTick > 150;
    }

    @Override
    public int priorityHint() {
        return 68;
    }
}
