package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Respawn Anchor cycle with safe-cover and double-anchor upgrades:
 * PLACE_ANCHOR -> CHARGE -> SAFE_BACKSTEP/BLOCK_SWITCH -> DETONATE, then a
 * second anchor if the target pops a totem / stays close while the bot is safe.
 */
public final class AnchorComboSkill implements CombatSkill {

    /** Ticks ANCHOR_COMBO stays masked after a no-detonation/placement failure. */
    public static final int FAILURE_COOLDOWN_TICKS = 30;
    private static final double MAX_PLACEMENT_DIST = 4.5;

    private long startTick;
    private long phaseTick = -1;
    private int phase; // 0 place, 1 charge, 2 cover/backstep, 3 detonate, 4 second anchor, 5 done
    private int anchorCount;
    private boolean coverPlaced;
    private boolean detonated;
    private double targetHpBefore;
    @Nullable
    private Block anchorBlock;
    @Nullable
    private Location device;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.ANCHOR_COMBO;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (ctx.runtime().isSkillOnCooldown(id())) {
            return false;
        }
        return ctx.hasRespawnAnchor() && ctx.hasGlowstone()
                && ctx.dist() <= MAX_PLACEMENT_DIST && ctx.dist() >= 1.5;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        phaseTick = -1;
        phase = 0;
        anchorCount = 0;
        coverPlaced = false;
        detonated = false;
        anchorBlock = null;
        device = null;
        targetHpBefore = ctx.target().getHealth();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        int gap = runtime.tier().comboSwapGapTicks();
        SkillSupport.aimChest(runtime, target);

        if (phase == 0) {
            runtime.setModuleState("PLACE_ANCHOR");
            if (anchorBlock == null) {
                anchorBlock = SkillSupport.findPlacementBlock(runtime, bot, target);
                if (anchorBlock == null) {
                    phase = 5;
                    return;
                }
                if (runtime.swapToMaterial(Material.RESPAWN_ANCHOR)
                        && runtime.placeBlockAt(anchorBlock, Material.RESPAWN_ANCHOR)) {
                    device = anchorBlock.getLocation().add(0.5, 0.5, 0.5);
                    phase = 1;
                    phaseTick = ctx.tick();
                    anchorCount = 1;
                } else if (ctx.tick() - startTick > 8) {
                    phase = 5;
                }
            }
            return;
        }

        if (anchorBlock == null || anchorBlock.getType() != Material.RESPAWN_ANCHOR) {
            phase = anchorCount >= 1 ? 5 : 0;
            anchorBlock = null;
            device = null;
            phaseTick = ctx.tick();
            return;
        }
        Location anchorDev = anchorBlock.getLocation().add(0.5, 0.5, 0.5);
        device = anchorDev;

        if (phase == 1) {
            runtime.setModuleState("CHARGE");
            if (ctx.tick() - phaseTick < Math.max(1, gap / 2)) {
                return;
            }
            if (runtime.swapToMaterial(Material.GLOWSTONE)
                    && runtime.chargeAnchor(anchorBlock)) {
                phase = 2;
                phaseTick = ctx.tick();
            } else if (ctx.tick() - phaseTick > gap + 8) {
                phase = 5;
            }
            return;
        }

        if (phase == 2) {
            // Safe-Anchor cover if HP is low/medium and filler exists.
            double hp = bot.getHealth();
            double max = ctx.botMaxHealth();
            if (!coverPlaced && hp <= max * 0.65 && ctx.hasFillerBlock()) {
                Material filler = SkillSupport.fillerBlock(ctx);
                Block cover = filler != null ? SkillSupport.findCoverBlock(bot, anchorDev) : null;
                if (cover != null && runtime.swapToMaterial(filler)
                        && runtime.placeBlockAt(cover, filler)) {
                    coverPlaced = true;
                    runtime.setModuleState("SAFE_ANCHOR_COVER");
                    return;
                }
            }
            runtime.setModuleState("SAFE_BACKSTEP");
            SkillSupport.backstep(runtime, bot, anchorDev);
            if (ctx.tick() - phaseTick >= gap) {
                phase = 3;
            }
            return;
        }

        if (phase == 3) {
            runtime.setModuleState("DETONATE");
            double botDist = bot.getLocation().distance(anchorDev);
            double targetDist = target.getLocation().distance(anchorDev);
            boolean targetCloser = targetDist < botDist;
            boolean safe = SkillSupport.selfDamageNonLethal(bot, botDist);
            if ((targetCloser || ctx.tick() - phaseTick > gap + 6) && safe) {
                double hpBeforeBlast = target.getHealth();
                runtime.detonateAt(anchorDev, null, 5.0f);
                detonated = true;
                // Double-anchor if totem popped (health jumped back near max) or target stayed close.
                boolean totemPopped = hpBeforeBlast <= 0.5 && target.getHealth() > 0.5
                        && target.getHealth() >= Math.max(hpBeforeBlast, 1.0);
                boolean stayedClose = target.getLocation().distance(anchorDev) <= 4.2;
                if (anchorCount < 2 && (totemPopped || stayedClose)
                        && ctx.hasRespawnAnchor() && ctx.hasGlowstone()
                        && SkillSupport.selfDamageNonLethal(bot, bot.getLocation().distance(anchorDev))) {
                    anchorBlock = null;
                    device = null;
                    phase = 0;
                    phaseTick = ctx.tick();
                } else {
                    phase = 5;
                }
            } else if (ctx.tick() - phaseTick > gap + 18) {
                phase = 5;
            }
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        boolean done = phase >= 5 || ctx.tick() - startTick > 110 || ctx.dist() > 8.0;
        if (done && !detonated) {
            ctx.runtime().markSkillCooldown(id(), FAILURE_COOLDOWN_TICKS);
        }
        return done;
    }

    @Override
    public int priorityHint() {
        return 64;
    }
}
