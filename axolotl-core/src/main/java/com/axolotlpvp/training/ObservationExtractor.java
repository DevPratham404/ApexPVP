package com.axolotlpvp.training;

import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.HazardIndex;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitCapabilities;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.entity.WindCharge;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.RayTraceResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Single source of truth for the 58 behavior-cloning observation values.
 *
 * <p>The training recorder ({@link MatchRecordingSession}) and the live ONNX
 * bot ({@code com.axolotlpvp.training.bot.OnnxBotController}) both call this
 * class, so the model can never drift from the data it was trained on. The
 * field order written by {@link #toRaw(PlayerTickState, float[])} must match
 * {@link RecorderSchema#OBSERVATION_COLUMNS} exactly.</p>
 */
public final class ObservationExtractor {

    public static final int OBSERVATION_COUNT = RecorderSchema.OBSERVATION_COUNT;
    private static final double ENTITY_RADAR_RADIUS = 8.0;
    private static final double BLOCK_RADAR_RADIUS = 8.0;

    private final PlayerTickState state = new PlayerTickState();
    private final HazardIndex.Nearest nearest = new HazardIndex.Nearest();
    private final float[] raw = new float[OBSERVATION_COUNT];

    /**
     * Captures the current tick for {@code self} against {@code enemy}.
     *
     * <p>The returned array is reused by this extractor instance; callers must
     * copy it if they need to retain the values across ticks.</p>
     */
    @NotNull
    public float[] extract(@NotNull Player self,
                           @Nullable Player enemy,
                           @NotNull Kit kit,
                           @NotNull ArenaInstance arena) {
        captureState(state, self, enemy, kit, arena, nearest);
        return toRaw(state, raw);
    }

    /**
     * Shared extraction used by both the recorder and the live bot. Keeps the
     * exact semantics of the original {@code MatchRecordingSession#capture}.
     */
    static void captureState(@NotNull PlayerTickState state,
                             @NotNull Player player,
                             @Nullable Player enemy,
                             @NotNull Kit kit,
                             @NotNull ArenaInstance arena,
                             @NotNull HazardIndex.Nearest nearest) {
        state.reset();

        Location loc = player.getLocation();
        state.selfX = loc.getX();
        state.selfY = loc.getY();
        state.selfZ = loc.getZ();
        state.selfYaw = loc.getYaw();
        state.selfPitch = loc.getPitch();

        double vx = player.getVelocity().getX();
        double vy = player.getVelocity().getY();
        double vz = player.getVelocity().getZ();
        state.selfVx = vx;
        state.selfVy = vy;
        state.selfVz = vz;
        state.selfFallDist = player.getFallDistance();
        state.selfHp = player.getHealth();
        state.selfGround = player.isOnGround();
        state.selfRiptiding = player.isRiptiding();
        state.selfGliding = player.isGliding();
        state.attackCooldown = player.getAttackCooldown();
        state.selfUsingItem = player.hasActiveItem();
        state.selfNoDamageTicks = player.getNoDamageTicks();
        state.selfFood = player.getFoodLevel();
        state.selfSaturation = player.getSaturation();
        state.selfArmorPoints = armorValue(player);
        state.selfToughness = toughnessValue(player);
        state.selfBlocking = player.isBlocking();
        state.selfActiveItemUsedTime = player.hasActiveItem() ? player.getActiveItemUsedTime() : 0;
        state.selfActiveItemRemainingTime = player.hasActiveItem()
                ? player.getActiveItemRemainingTime() : 0;
        state.selfEffectMask = RecorderSchema.effectMask(player);
        state.selfSprinting = player.isSprinting();
        state.selfOnFire = player.getFireTicks() > 0;
        state.selfSneaking = player.isSneaking();

        PlayerInventory inv = player.getInventory();
        ItemStack main = inv.getItemInMainHand();
        ItemStack off = inv.getItemInOffHand();
        state.selfMainItem = RecorderSchema.mainItemId(main.getType());
        state.selfOffhandItem = RecorderSchema.offhandItemId(off.getType());
        state.selfPearlCooldown = player.getCooldown(Material.ENDER_PEARL);
        state.selfGappleCooldown = Math.max(
                player.getCooldown(Material.GOLDEN_APPLE),
                player.getCooldown(Material.ENCHANTED_GOLDEN_APPLE));
        state.selfMainItemCooldown = main.getType().isAir() ? 0 : player.getCooldown(main.getType());

        Input input = player.getCurrentInput();
        if (input != null) {
            state.inputForward = (input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0);
            state.inputStrafe = (input.isLeft() ? 1 : 0) - (input.isRight() ? 1 : 0);
        }

        World world = loc.getWorld();
        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        Material feet = world != null ? world.getBlockAt(bx, by, bz).getType() : Material.AIR;
        Material body = world != null ? world.getBlockAt(bx, by + 1, bz).getType() : Material.AIR;
        state.selfFeetBlock = RecorderSchema.blockId(feet);
        state.selfInCobwebOrLiquid = feet == Material.COBWEB
                || feet == Material.LAVA || feet == Material.WATER
                || body == Material.COBWEB || body == Material.LAVA
                || body == Material.WATER;

        if (enemy != null && enemy.isValid()) {
            Location enemyLoc = enemy.getLocation();
            state.dx = enemyLoc.getX() - loc.getX();
            state.dy = enemyLoc.getY() - loc.getY();
            state.dz = enemyLoc.getZ() - loc.getZ();
            state.dvx = enemy.getVelocity().getX() - vx;
            state.dvy = enemy.getVelocity().getY() - vy;
            state.dvz = enemy.getVelocity().getZ() - vz;
            state.targetYawDelta = wrapDegrees(enemyLoc.getYaw() - loc.getYaw());
            state.targetPitchDelta = enemyLoc.getPitch() - loc.getPitch();
            state.enemyFallDist = enemy.getFallDistance();
            state.enemyHp = enemy.getHealth();
            state.enemyGround = enemy.isOnGround();
            state.enemyRiptiding = enemy.isRiptiding();
            state.enemyGliding = enemy.isGliding();
            state.enemyUsingItem = enemy.hasActiveItem();
            state.enemyNoDamageTicks = enemy.getNoDamageTicks();
            state.enemyBlocking = enemy.isBlocking();
            state.enemyEffectMask = RecorderSchema.effectMask(enemy);
            state.enemySprinting = enemy.isSprinting();
            state.enemyOnFire = enemy.getFireTicks() > 0;
            state.enemyMainItem = RecorderSchema.mainItemId(
                    enemy.getInventory().getItemInMainHand().getType());
            state.enemyOffhandItem = RecorderSchema.offhandItemId(
                    enemy.getInventory().getItemInOffHand().getType());
            state.enemyVisible = player.hasLineOfSight(enemy);
            Material enemyFeet = enemyLoc.getWorld() != null
                    ? enemyLoc.getWorld().getBlockAt(
                    enemyLoc.getBlockX(), enemyLoc.getBlockY(), enemyLoc.getBlockZ()).getType()
                    : Material.AIR;
            state.enemyFeetBlock = RecorderSchema.blockId(enemyFeet);
        }

        KitCapabilities caps = kit.getCapabilities();
        if (caps.entityRadar()) {
            scanEntities(player, state);
        }
        if (caps.blockRadar()) {
            scanBlocks(player, state, arena, nearest);
        }
        if (caps.crystals()) {
            state.lookingAtAnchorOrObsidian = isLookingAtAnchorOrObsidian(player);
        }
    }

    /**
     * Flattens the snapshot to the exact 58-column order of
     * {@link RecorderSchema#OBSERVATION_COLUMNS}.
     */
    static float[] toRaw(@NotNull PlayerTickState s, @NotNull float[] out) {
        int i = 0;
        out[i++] = (float) s.dx;
        out[i++] = (float) s.dy;
        out[i++] = (float) s.dz;
        out[i++] = (float) s.dvx;
        out[i++] = (float) s.dvy;
        out[i++] = (float) s.dvz;
        out[i++] = (float) s.targetYawDelta;
        out[i++] = (float) s.targetPitchDelta;
        out[i++] = (float) s.selfFallDist;
        out[i++] = (float) s.enemyFallDist;
        out[i++] = (float) s.selfVx;
        out[i++] = (float) s.selfVy;
        out[i++] = (float) s.selfVz;
        out[i++] = (float) s.selfYaw;
        out[i++] = (float) s.selfPitch;
        out[i++] = (float) s.selfHp;
        out[i++] = (float) s.enemyHp;
        out[i++] = s.selfGround ? 1f : 0f;
        out[i++] = s.enemyGround ? 1f : 0f;
        out[i++] = s.selfRiptiding ? 1f : 0f;
        out[i++] = s.enemyRiptiding ? 1f : 0f;
        out[i++] = s.selfGliding ? 1f : 0f;
        out[i++] = s.enemyGliding ? 1f : 0f;
        out[i++] = (float) s.attackCooldown;
        out[i++] = s.selfUsingItem ? 1f : 0f;
        out[i++] = s.enemyUsingItem ? 1f : 0f;
        out[i++] = s.selfNoDamageTicks;
        out[i++] = s.enemyNoDamageTicks;
        out[i++] = s.selfFood;
        out[i++] = (float) s.selfSaturation;
        out[i++] = (float) s.selfArmorPoints;
        out[i++] = (float) s.selfToughness;
        out[i++] = s.selfBlocking ? 1f : 0f;
        out[i++] = s.enemyBlocking ? 1f : 0f;
        out[i++] = s.selfActiveItemUsedTime;
        out[i++] = s.selfActiveItemRemainingTime;
        out[i++] = s.selfPearlCooldown;
        out[i++] = s.selfGappleCooldown;
        out[i++] = s.selfMainItemCooldown;
        out[i++] = s.selfEffectMask;
        out[i++] = s.enemyEffectMask;
        out[i++] = s.selfSprinting ? 1f : 0f;
        out[i++] = s.enemySprinting ? 1f : 0f;
        out[i++] = s.selfOnFire ? 1f : 0f;
        out[i++] = s.enemyOnFire ? 1f : 0f;
        out[i++] = s.selfMainItem;
        out[i++] = s.enemyMainItem;
        out[i++] = s.selfOffhandItem;
        out[i++] = s.enemyOffhandItem;
        out[i++] = s.nearHazardType;
        out[i++] = (float) s.nearHazardDx;
        out[i++] = (float) s.nearHazardDy;
        out[i++] = (float) s.nearHazardDz;
        out[i++] = s.lookingAtAnchorOrObsidian ? 1f : 0f;
        out[i++] = s.selfInCobwebOrLiquid ? 1f : 0f;
        out[i++] = s.enemyVisible ? 1f : 0f;
        out[i++] = s.selfFeetBlock;
        out[i++] = s.enemyFeetBlock;
        if (i != OBSERVATION_COUNT) {
            throw new IllegalStateException("Observation column mismatch: wrote " + i);
        }
        return out;
    }

    private static void scanEntities(@NotNull Player player, @NotNull PlayerTickState state) {
        Location origin = player.getLocation();
        Entity best = null;
        int bestKind = RecorderSchema.HAZARD_NONE;
        double bestDistance = ENTITY_RADAR_RADIUS * ENTITY_RADAR_RADIUS;

        for (Entity entity : player.getNearbyEntities(
                ENTITY_RADAR_RADIUS, ENTITY_RADAR_RADIUS, ENTITY_RADAR_RADIUS)) {
            int kind = hazardKind(entity);
            if (kind == RecorderSchema.HAZARD_NONE) {
                continue;
            }
            Location loc = entity.getLocation();
            double dx = loc.getX() - origin.getX();
            double dy = loc.getY() - origin.getY();
            double dz = loc.getZ() - origin.getZ();
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entity;
                bestKind = kind;
            }
        }

        if (best != null) {
            Location loc = best.getLocation();
            state.nearHazardType = bestKind;
            state.nearHazardDx = loc.getX() - origin.getX();
            state.nearHazardDy = loc.getY() - origin.getY();
            state.nearHazardDz = loc.getZ() - origin.getZ();
        }
    }

    private static void scanBlocks(@NotNull Player player,
                                   @NotNull PlayerTickState state,
                                   @NotNull ArenaInstance arena,
                                   @NotNull HazardIndex.Nearest nearest) {
        if (state.nearHazardType != RecorderSchema.HAZARD_NONE) {
            return;
        }
        arena.getHazardIndex().findNearest(player.getLocation(), BLOCK_RADAR_RADIUS, nearest);
        if (nearest.found) {
            state.nearHazardType = RecorderSchema.HAZARD_BLOCK;
            state.nearHazardDx = nearest.x - player.getLocation().getX();
            state.nearHazardDy = nearest.y - player.getLocation().getY();
            state.nearHazardDz = nearest.z - player.getLocation().getZ();
        }
    }

    private static int hazardKind(@NotNull Entity entity) {
        if (entity instanceof EnderCrystal) {
            return RecorderSchema.HAZARD_END_CRYSTAL;
        }
        if (entity instanceof ExplosiveMinecart) {
            return RecorderSchema.HAZARD_TNT_MINECART;
        }
        if (entity instanceof AbstractArrow || entity instanceof Trident
                || entity instanceof WindCharge) {
            return RecorderSchema.HAZARD_PROJECTILE;
        }
        if (entity instanceof Projectile) {
            return RecorderSchema.HAZARD_PROJECTILE;
        }
        return RecorderSchema.HAZARD_NONE;
    }

    private static boolean isLookingAtAnchorOrObsidian(@NotNull Player player) {
        Location eye = player.getEyeLocation();
        World world = eye.getWorld();
        if (world == null) {
            return false;
        }
        RayTraceResult result = world.rayTraceBlocks(eye, eye.getDirection(), 4.5);
        if (result == null || result.getHitBlock() == null) {
            return false;
        }
        Material type = result.getHitBlock().getType();
        return type == Material.OBSIDIAN || type == Material.CRYING_OBSIDIAN
                || type == Material.RESPAWN_ANCHOR;
    }

    static double wrapDegrees(double angle) {
        double wrapped = angle % 360.0;
        if (wrapped >= 180.0) {
            wrapped -= 360.0;
        }
        if (wrapped < -180.0) {
            wrapped += 360.0;
        }
        return wrapped;
    }

    private static double armorValue(@NotNull Player player) {
        AttributeInstance instance = player.getAttribute(Attribute.ARMOR);
        return instance != null ? instance.getValue() : 0.0;
    }

    private static double toughnessValue(@NotNull Player player) {
        AttributeInstance instance = player.getAttribute(Attribute.ARMOR_TOUGHNESS);
        return instance != null ? instance.getValue() : 0.0;
    }
}
