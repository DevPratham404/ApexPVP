package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Insta-cart: PLACE_RAIL -> PLACE_CART -> IGNITE_OR_HIT -> SAFE_BACKSTEP
 * (shield fallback if no room) -> RESET.
 */
public final class InstaCartSkill implements CombatSkill {

    private long startTick;
    private long phaseTick = -1;
    private int phase; // 0 rail, 1 cart, 2 ignite, 3 backstep/detonate, 4 done
    @Nullable
    private Block railBlock;
    @Nullable
    private ExplosiveMinecart cart;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.INSTA_CART;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.runtime().capabilities().carts()) {
            return false;
        }
        double dist = ctx.dist();
        return ctx.hasRail() && ctx.hasTntMinecart()
                && (ctx.hasFlintAndSteel() || ctx.hasFireCharge()
                || (ctx.hasBow() && ctx.hasArrow()) || (ctx.hasCrossbow() && ctx.hasArrow()))
                && ctx.targetGrounded()
                && dist >= 3.0 && dist <= 6.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        phaseTick = -1;
        phase = 0;
        railBlock = null;
        cart = null;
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
            runtime.setModuleState("PLACE_RAIL");
            railBlock = railBlock != null && railBlock.getType() == Material.RAIL
                    ? railBlock : SkillSupport.findPlacementBlock(runtime, bot, target);
            if (railBlock == null) {
                if (ctx.tick() - startTick > 6) phase = 4;
                return;
            }
            if (runtime.swapToMaterial(Material.RAIL)
                    && runtime.placeBlockAt(railBlock, Material.RAIL)) {
                phase = 1;
                phaseTick = ctx.tick();
            } else if (ctx.tick() - startTick > 8) {
                phase = 4;
            }
            return;
        }
        if (phase == 1) {
            runtime.setModuleState("PLACE_CART");
            if (ctx.tick() - phaseTick < Math.max(1, gap - 1)) {
                return;
            }
            if (railBlock != null && runtime.swapToMaterial(Material.TNT_MINECART)) {
                cart = runtime.spawnMinecartOn(railBlock);
                if (cart != null) {
                    runtime.consumeHeldOne();
                    phase = 2;
                    phaseTick = ctx.tick();
                    return;
                }
            }
            if (ctx.tick() - phaseTick > gap + 8) {
                phase = 4;
            }
            return;
        }
        if (phase == 2) {
            runtime.setModuleState("IGNITE_OR_HIT");
            Location cartLoc = cart != null && cart.isValid()
                    ? cart.getLocation()
                    : (railBlock != null ? railBlock.getLocation().add(0.5, 0.3, 0.5) : null);
            if (cartLoc == null) {
                phase = 4;
                return;
            }
            if (ctx.tick() - phaseTick < Math.max(1, gap / 2)) {
                return;
            }
            if (ctx.hasFlintAndSteel()) {
                if (runtime.swapToMaterial(Material.FLINT_AND_STEEL)) {
                    runtime.lockHotbar();
                    bot.swingMainHand();
                }
            } else if (ctx.hasFireCharge()) {
                if (runtime.swapToMaterial(Material.FIRE_CHARGE)) {
                    runtime.consumeHeldOne();
                    runtime.lockHotbar();
                }
            } else if (ctx.hasBow() && ctx.hasArrow()) {
                if (runtime.swapToMaterial(Material.BOW)) {
                    runtime.shootArrowAt(cartLoc, false);
                }
            } else if (ctx.hasCrossbow() && ctx.hasArrow()) {
                if (runtime.swapToMaterial(Material.CROSSBOW)) {
                    runtime.shootArrowAt(cartLoc, true);
                }
            }
            phase = 3;
            phaseTick = ctx.tick();
            return;
        }
        if (phase == 3) {
            runtime.setModuleState("SAFE_BACKSTEP");
            Location cartLoc = cart != null && cart.isValid()
                    ? cart.getLocation()
                    : (railBlock != null ? railBlock.getLocation().add(0.5, 0.3, 0.5) : null);
            if (cartLoc == null) {
                phase = 4;
                return;
            }
            SkillSupport.backstep(runtime, bot, cartLoc);
            if (dist < 2.8) {
                // No retreat room: raise the offhand shield while backing away.
                SkillSupport.raiseShield(runtime, ctx);
                runtime.setModuleState("BACKSTEP_SHIELD");
            }
            if (ctx.tick() - phaseTick >= gap + 1) {
                if (cart != null && cart.isValid()
                        && SkillSupport.selfDamageNonLethal(bot, bot.getLocation().distance(cartLoc))) {
                    runtime.detonateAt(cartLoc, cart, 4.0f);
                    cart = null;
                } else if (cart != null && ctx.tick() - phaseTick > gap + 12) {
                    runtime.discard(cart);
                    cart = null;
                }
                phase = 4;
            }
            return;
        }
        runtime.setModuleState("RESET");
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return phase >= 4 || ctx.tick() - startTick > 45 || ctx.dist() > 8.0;
    }

    @Override
    public int priorityHint() {
        return 51;
    }
}
