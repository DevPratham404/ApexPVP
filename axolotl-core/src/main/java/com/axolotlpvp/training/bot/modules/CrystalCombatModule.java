package com.axolotlpvp.training.bot.modules;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.HybridCombatRuntime;
import com.axolotlpvp.training.bot.KitCombatModule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Crystal / Respawn Anchor / TNT Minecart combo module.
 *
 * <p>State machine: choose an adjacent support block near the opponent, place
 * obsidian (or anchor/rail), wait a tier-scaled swap gap, place the crystal
 * (or charge anchor / spawn cart), backstep to a non-lethal distance and only
 * detonate when the opponent is closer to the device than the bot.</p>
 */
public final class CrystalCombatModule implements KitCombatModule {

    private static final int MODE_CRYSTAL = 1;
    private static final int MODE_ANCHOR = 2;
    private static final int MODE_CART = 3;

    private static final double[][] SUPPORT_OFFSETS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };

    private int phase;
    private int mode;
    @Nullable
    private Block supportBlock;
    @Nullable
    private Location deviceLocation;
    @Nullable
    private EnderCrystal crystalEntity;
    @Nullable
    private ExplosiveMinecart cartEntity;
    private long actionReadyTick;
    private long phaseDeadlineTick;
    private long nextOpportunityTick;
    private String lastState = "IDLE";

    @Override
    @NotNull
    public String id() {
        return "CRYSTAL";
    }

    @Override
    public boolean canHandle(@NotNull KitCapabilities capabilities) {
        return capabilities.crystals() || capabilities.carts();
    }

    @Override
    public boolean tick(@NotNull HybridCombatRuntime runtime) {
        Player bot = runtime.bot();
        Player target = runtime.target();
        long tick = runtime.tick();
        double dist = runtime.distanceToTarget();

        if (phase == 0) {
            applyBandMovement(runtime, dist);
            if (tick < nextOpportunityTick) {
                runtime.setModuleState(lastState);
                return false;
            }
            if (dist < 3.0) {
                runtime.setModuleState("RETREAT");
                return false;
            }
            if (dist > 5.5) {
                runtime.setModuleState("APPROACH");
                return false;
            }
            if (!runtime.isTargetGrounded()) {
                runtime.setModuleState("WAIT_GROUND");
                return false;
            }
            if (!runtime.hasLineOfSightToTarget()) {
                runtime.setModuleState("NO_LOS");
                return false;
            }
            startAttempt(runtime, bot, target, tick);
            return false;
        }

        if (phase == 1) {
            runtime.lockHotbar();
            applyBandMovement(runtime, dist);
            if (tick < actionReadyTick) {
                runtime.setModuleState(mode == MODE_CRYSTAL ? "PLACE_CRYSTAL" : "PLACE_OBSIDIAN");
                return false;
            }
            Block support = supportBlock;
            if (support == null) {
                resetPhase(tick + 8);
                runtime.setModuleState(lastState);
                return false;
            }
            if (mode == MODE_CRYSTAL) {
                if (!runtime.swapToMaterial(Material.END_CRYSTAL)
                        || !runtime.spawnCrystalOn(support)) {
                    resetPhase(tick + 8);
                    runtime.setModuleState(lastState);
                    return false;
                }
                runtime.consumeHeldOne();
                Location spawn = support.getLocation().add(0.5, 1.0, 0.5);
                deviceLocation = spawn;
                crystalEntity = findCrystal(spawn);
                phase = 2;
                actionReadyTick = tick + runtime.tier().comboSwapGapTicks();
                phaseDeadlineTick = tick + 60;
                lastState = "PLACE_CRYSTAL";
                runtime.setModuleState(lastState);
                return false;
            }
            if (mode == MODE_ANCHOR) {
                if (!runtime.swapToMaterial(Material.GLOWSTONE)
                        || !runtime.chargeAnchor(support)) {
                    resetPhase(tick + 8);
                    runtime.setModuleState(lastState);
                    return false;
                }
                deviceLocation = support.getLocation().add(0.5, 0.5, 0.5);
                phase = 2;
                actionReadyTick = tick + runtime.tier().comboSwapGapTicks();
                phaseDeadlineTick = tick + 60;
                lastState = "CHARGE_ANCHOR";
                runtime.setModuleState(lastState);
                return false;
            }
            resetPhase(tick + 8);
            return false;
        }

        if (phase == 2) {
            Location device = deviceLocation;
            if (device == null) {
                resetPhase(tick + 8);
                runtime.setModuleState(lastState);
                return false;
            }
            if (mode == MODE_CRYSTAL && (crystalEntity == null || !crystalEntity.isValid())) {
                resetPhase(tick + 8);
                runtime.setModuleState(lastState);
                return false;
            }
            runtime.lockHotbar();
            backstep(runtime, bot, device);

            if (tick < actionReadyTick) {
                runtime.setModuleState(mode == MODE_CRYSTAL ? "PLACE_CRYSTAL"
                        : (mode == MODE_ANCHOR ? "CHARGE_ANCHOR" : "PLACE_CART"));
                return false;
            }
            if (tick > phaseDeadlineTick) {
                runtime.discard(crystalEntity);
                resetPhase(tick + 10);
                runtime.setModuleState(lastState);
                return false;
            }
            double targetToDevice = target.getLocation().distance(device);
            double botToDevice = bot.getLocation().distance(device);
            boolean targetCloser = targetToDevice < botToDevice;
            if (targetCloser && selfDamageNonLethal(bot, botToDevice)) {
                float power = mode == MODE_ANCHOR ? 5.0f : 6.0f;
                runtime.detonateAt(device, crystalEntity, power);
                crystalEntity = null;
                resetPhase(tick + 10 + runtime.random().nextInt(8));
                lastState = "DETONATE";
                runtime.setModuleState(lastState);
                return false;
            }
            runtime.setModuleState(mode == MODE_CRYSTAL ? "PLACE_CRYSTAL"
                    : (mode == MODE_ANCHOR ? "CHARGE_ANCHOR" : "PLACE_CART"));
            return false;
        }

        if (phase == 3) {
            // Rail placed, waiting to spawn and ignite the TNT minecart.
            runtime.lockHotbar();
            if (tick < actionReadyTick) {
                runtime.setModuleState("PLACE_CART");
                return false;
            }
            Block support = supportBlock;
            if (support == null) {
                resetPhase(tick + 8);
                return false;
            }
            if (!runtime.swapToMaterial(Material.TNT_MINECART)) {
                resetPhase(tick + 8);
                return false;
            }
            cartEntity = runtime.spawnMinecartOn(support);
            if (cartEntity == null) {
                resetPhase(tick + 8);
                return false;
            }
            runtime.consumeHeldOne();
            deviceLocation = cartEntity.getLocation().clone();
            phase = 4;
            actionReadyTick = tick + 12;
            phaseDeadlineTick = tick + 50;
            lastState = "PLACE_CART";
            runtime.setModuleState(lastState);
            return false;
        }

        if (phase == 4) {
            Location device = deviceLocation;
            if (device == null) {
                resetPhase(tick + 8);
                return false;
            }
            backstep(runtime, bot, device);
            if (tick < actionReadyTick) {
                runtime.setModuleState("PLACE_CART");
                return false;
            }
            if (tick > phaseDeadlineTick || cartEntity == null || !cartEntity.isValid()) {
                runtime.discard(cartEntity);
                resetPhase(tick + 10);
                runtime.setModuleState(lastState);
                return false;
            }
            runtime.detonateAt(device, cartEntity, 4.0f);
            cartEntity = null;
            resetPhase(tick + 10 + runtime.random().nextInt(8));
            lastState = "DETONATE";
            runtime.setModuleState(lastState);
            return false;
        }

        resetPhase(tick + 8);
        runtime.setModuleState(lastState);
        return false;
    }

    private void startAttempt(@NotNull HybridCombatRuntime runtime,
                              @NotNull Player bot,
                              @NotNull Player target,
                              long tick) {
        boolean canCrystal = runtime.capabilities().crystals()
                && runtime.hasMaterial(Material.OBSIDIAN)
                && runtime.hasMaterial(Material.END_CRYSTAL);
        boolean canAnchor = runtime.capabilities().crystals()
                && runtime.hasMaterial(Material.RESPAWN_ANCHOR)
                && runtime.hasMaterial(Material.GLOWSTONE);
        boolean canCart = runtime.capabilities().carts()
                && runtime.hasMaterial(Material.RAIL)
                && runtime.hasMaterial(Material.TNT_MINECART);
        if (!canCrystal && !canAnchor && !canCart) {
            nextOpportunityTick = tick + 20;
            runtime.setModuleState(lastState);
            return;
        }

        float accuracy = runtime.tier().crystalAccuracy();
        if (runtime.random().nextFloat() > accuracy) {
            // Tier-scaled missed placement/angle: wait and try again later.
            nextOpportunityTick = tick + Math.max(8, runtime.tier().comboSwapGapTicks() * 2);
            lastState = "MISS";
            runtime.setModuleState(lastState);
            return;
        }

        Block support = findSupportBlock(runtime, bot, target, canCrystal);
        if (support == null) {
            nextOpportunityTick = tick + 6;
            lastState = "NO_SUPPORT";
            runtime.setModuleState(lastState);
            return;
        }

        int gap = runtime.tier().comboSwapGapTicks();
        if (canCrystal) {
            if (!HybridCombatRuntime.isCrystalBase(support.getType())) {
                if (!runtime.swapToMaterial(Material.OBSIDIAN)
                        || !runtime.placeBlockAt(support, Material.OBSIDIAN)) {
                    nextOpportunityTick = tick + 8;
                    lastState = "PLACE_FAILED";
                    runtime.setModuleState(lastState);
                    return;
                }
                supportBlock = support;
                mode = MODE_CRYSTAL;
                phase = 1;
                actionReadyTick = tick + gap;
                phaseDeadlineTick = tick + 80;
                lastState = "PLACE_OBSIDIAN";
                runtime.setModuleState(lastState);
                return;
            }
            if (!runtime.swapToMaterial(Material.END_CRYSTAL)
                    || !runtime.spawnCrystalOn(support)) {
                nextOpportunityTick = tick + 8;
                lastState = "PLACE_FAILED";
                runtime.setModuleState(lastState);
                return;
            }
            runtime.consumeHeldOne();
            Location spawn = support.getLocation().add(0.5, 1.0, 0.5);
            deviceLocation = spawn;
            crystalEntity = findCrystal(spawn);
            supportBlock = support;
            mode = MODE_CRYSTAL;
            phase = 2;
            actionReadyTick = tick + gap;
            phaseDeadlineTick = tick + 70;
            lastState = "PLACE_CRYSTAL";
            runtime.setModuleState(lastState);
            return;
        }
        if (canAnchor) {
            if (!runtime.swapToMaterial(Material.RESPAWN_ANCHOR)
                    || !runtime.placeBlockAt(support, Material.RESPAWN_ANCHOR)) {
                nextOpportunityTick = tick + 8;
                lastState = "PLACE_FAILED";
                runtime.setModuleState(lastState);
                return;
            }
            supportBlock = support;
            mode = MODE_ANCHOR;
            phase = 1;
            actionReadyTick = tick + gap;
            phaseDeadlineTick = tick + 80;
            lastState = "PLACE_ANCHOR";
            runtime.setModuleState(lastState);
            return;
        }
        // Rail + TNT minecart.
        if (!runtime.swapToMaterial(Material.RAIL)
                || !runtime.placeBlockAt(support, Material.RAIL)) {
            nextOpportunityTick = tick + 8;
            lastState = "PLACE_FAILED";
            runtime.setModuleState(lastState);
            return;
        }
        supportBlock = support;
        mode = MODE_CART;
        phase = 3;
        actionReadyTick = tick + gap;
        phaseDeadlineTick = tick + 80;
        lastState = "PLACE_RAIL";
        runtime.setModuleState(lastState);
    }

    @Nullable
    private Block findSupportBlock(@NotNull HybridCombatRuntime runtime,
                                   @NotNull Player bot,
                                   @NotNull Player target,
                                   boolean crystalMode) {
        Location targetLoc = target.getLocation();
        World world = targetLoc.getWorld();
        if (world == null) {
            return null;
        }
        int tx = targetLoc.getBlockX();
        int ty = targetLoc.getBlockY();
        int tz = targetLoc.getBlockZ();
        Block best = null;
        double bestDistance = Double.MAX_VALUE;
        for (double[] offset : SUPPORT_OFFSETS) {
            int bx = tx + (int) offset[0];
            int bz = tz + (int) offset[1];
            Block candidate = world.getBlockAt(bx, ty, bz);
            boolean alreadyBase = HybridCombatRuntime.isCrystalBase(candidate.getType());
            boolean replaceable = candidate.isEmpty() || candidate.isLiquid() || candidate.isReplaceable();
            if (!(replaceable || (crystalMode && alreadyBase))) {
                continue;
            }
            if (candidate.getRelative(0, -1, 0).getType().isSolid() == false) {
                continue;
            }
            Location center = candidate.getLocation().add(0.5, 0.5, 0.5);
            if (bot.getEyeLocation().distanceSquared(center) > 4.75 * 4.75) {
                continue;
            }
            if (candidate.getX() == bot.getLocation().getBlockX()
                    && candidate.getZ() == bot.getLocation().getBlockZ()
                    && (candidate.getY() == bot.getLocation().getBlockY()
                    || candidate.getY() == bot.getLocation().getBlockY() + 1)) {
                continue;
            }
            double distance = bot.getLocation().distanceSquared(center);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /** Holds the bot inside the 3.0-5.5 active crystal range while setting up. */
    private void applyBandMovement(@NotNull HybridCombatRuntime runtime, double dist) {
        int forward = dist < 3.15 ? -1 : (dist > 4.9 ? 1 : 0);
        runtime.setMovementOverride(forward, 0, forward != 0, false, false);
    }

    private void backstep(@NotNull HybridCombatRuntime runtime,
                          @NotNull Player bot,
                          @NotNull Location device) {
        double deviceDist = bot.getLocation().distance(device);
        int forward = deviceDist < safeDetonationDistance(bot.getHealth()) ? -1 : 0;
        runtime.setMovementOverride(forward, 0, true, false, false);
    }

    /**
     * Distance from the device at which the conservative self-damage estimate
     * leaves a safety margin above 1.5 health (so the blast cannot be lethal).
     */
    private static double safeDetonationDistance(double health) {
        return Math.max(3.2, 0.6 * (21.5 - health) + 0.9);
    }

    private boolean selfDamageNonLethal(@NotNull Player bot, double distanceToDevice) {
        // Conservative tier-independent estimate: full damage scales down with
        // distance over the 12-block explosion diameter.
        double estimated = Math.max(0.0, 1.0 - distanceToDevice / 12.0) * 20.0;
        return distanceToDevice >= 2.6 && bot.getHealth() - estimated > 1.5;
    }

    private void resetPhase(long nextOpportunityTick) {
        this.phase = 0;
        this.mode = 0;
        this.supportBlock = null;
        this.deviceLocation = null;
        this.crystalEntity = null;
        this.cartEntity = null;
        this.actionReadyTick = 0;
        this.phaseDeadlineTick = 0;
        this.nextOpportunityTick = nextOpportunityTick;
    }

    @Nullable
    private static EnderCrystal findCrystal(@NotNull Location location) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        for (Entity entity : world.getNearbyEntities(location, 1.0, 1.5, 1.0)) {
            if (entity instanceof EnderCrystal crystal) {
                return crystal;
            }
        }
        return null;
    }
}
