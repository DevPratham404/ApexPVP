package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Anti-stun shield drop: when the bot is blocking and the opponent swaps to
 * an Axe inside 3.8 blocks, drop the shield for a tier-scaled 4-8 ticks and
 * counter-strafe / counter-hit.
 */
public final class AntiStunDropSkill implements CombatSkill {

    private long startTick;
    private long dropStartTick = -1;
    private int dropDuration;
    private boolean rolled;
    private boolean counterHit;
    private boolean activeThreat;
    private long threatTick;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.ANTI_STUN_DROP;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        return ctx.botBlocking() && ctx.targetHoldingAxe()
                && ctx.dist() <= 3.8
                && (ctx.hasAxe() || ctx.hasSword() || ctx.hasMace());
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        dropStartTick = -1;
        rolled = false;
        counterHit = false;
        activeThreat = false;
        threatTick = ctx.tick();
        dropDuration = ctx.tier().antiStunDropTicks();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        double dist = ctx.dist();
        SkillSupport.aimChest(runtime, ctx.target());
        int strafe = (int) (((ctx.tick() / 4) % 2 == 0) ? 1 : -1);

        if (!rolled) {
            rolled = true;
            if (!ctx.targetHoldingAxe() || ctx.dist() > 3.8) {
                activeThreat = false;
                return;
            }
            float chance = runtime.tier().antiStunDropChance();
            if (runtime.random().nextFloat() > chance) {
                // Lower tiers sometimes react too slowly and get stunned.
                dropStartTick = ctx.tick();
                dropDuration = 0;
                runtime.clearActiveItem();
                runtime.suppressShieldRaise(true);
                runtime.setModuleState("DROP_FAILED");
                return;
            }
            runtime.clearActiveItem();
            dropStartTick = ctx.tick();
            activeThreat = true;
        }

        if (ctx.targetHoldingAxe() && dist <= 3.8) {
            threatTick = ctx.tick();
        }

        long elapsed = ctx.tick() - dropStartTick;
        if (elapsed <= dropDuration) {
            // Dropped shield window: no shield block, counter-strafe.
            if (bot.hasActiveItem() && bot.getActiveItemHand()
                    == org.bukkit.inventory.EquipmentSlot.OFF_HAND) {
                runtime.clearActiveItem();
            }
            runtime.suppressShieldRaise(true);
            runtime.setMovementOverride(0, strafe, false, false, false);
            runtime.setModuleState(dropDuration <= 0 ? "DROP_FAILED" : "DROP_SHIELD");
            return;
        }

        // Counter-strafe / counter-hit with Axe (or best melee weapon).
        Material weapon = null;
        if (ctx.hasAxe()) {
            weapon = Material.NETHERITE_AXE;
            if (!runtime.isHolding(type -> type.name().endsWith("_AXE"))) {
                runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
            }
        } else {
            runtime.swapToMeleeWeapon();
        }
        runtime.lockHotbar();
        runtime.setMovementOverride(dist > 1.2 ? 1 : 0, strafe, true, false, false);
        runtime.setModuleState("COUNTER_STRAFE");
        if (dist <= 3.4) {
            runtime.queueAttack();
            if (runtime.wasAttackExecutedLastTick()) {
                counterHit = true;
                runtime.setModuleState("COUNTER_HIT");
            }
        }
        // Keep the helper variable semantically meaningful without warnings.
        if (weapon == null) {
            runtime.setModuleState("COUNTER_STRAFE");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (dropStartTick < 0) {
            return ctx.tick() - startTick > 3;
        }
        if (counterHit) {
            return true;
        }
        if (dropDuration <= 0) {
            return ctx.tick() - dropStartTick >= 1;
        }
        long elapsed = ctx.tick() - dropStartTick;
        if (elapsed > dropDuration + 4 && ctx.tick() - threatTick > 5) {
            return true;
        }
        return ctx.tick() - startTick > 26 || ctx.dist() > 5.0;
    }

    @Override
    public int priorityHint() {
        return 84;
    }
}
