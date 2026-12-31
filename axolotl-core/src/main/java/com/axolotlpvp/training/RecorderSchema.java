package com.axolotlpvp.training;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Fixed CSV schema shared by every recorded kit.
 *
 * <p>The column order is part of the dataset contract. Do not reorder columns;
 * add new ones at the end and bump {@link #SCHEMA_VERSION}.</p>
 */
public final class RecorderSchema {

    public static final int SCHEMA_VERSION = 1;

    /** One CSV row per player per recorded tick. */
    public static final String[] COLUMNS = {
            // Identity / dataset metadata
            "match_id", "tick", "kit_id", "rank", "elo", "player_role", "opponent_role",

            // Player kinematics and aim
            "dx", "dy", "dz",
            "dvx", "dvy", "dvz",
            "targetYawDelta", "targetPitchDelta",
            "selfFallDist", "enemyFallDist",
            "selfVx", "selfVy", "selfVz",
            "selfYaw", "selfPitch",

            // Vitals, cooldowns, and movement flags
            "selfHp", "enemyHp",
            "selfGround", "enemyGround",
            "selfRiptiding", "enemyRiptiding",
            "selfGliding", "enemyGliding",
            "attackCooldown",
            "selfUsingItem", "enemyUsingItem",
            "selfNoDamageTicks", "enemyNoDamageTicks",
            "selfFood", "selfSaturation",
            "selfArmorPoints", "selfToughness",
            "selfBlocking", "enemyBlocking",
            "selfActiveItemUsedTime", "selfActiveItemRemainingTime",
            "selfPearlCooldown", "selfGappleCooldown", "selfMainItemCooldown",
            "selfEffectMask", "enemyEffectMask",
            "selfSprinting", "enemySprinting",
            "selfOnFire", "enemyOnFire",

            // Equipment categories
            "selfMainItem", "enemyMainItem",
            "selfOffhandItem", "enemyOffhandItem",

            // Nearest hazard / entity radar
            "nearHazardType", "nearHazardDx", "nearHazardDy", "nearHazardDz",
            "lookingAtAnchorOrObsidian", "selfInCobwebOrLiquid",
            "enemyVisible", "selfFeetBlock", "enemyFeetBlock",

            // Actions / labels
            "outDeltaYaw", "outDeltaPitch",
            "forward", "strafe",
            "jump", "sprint", "sneak",
            "attack", "useItemOrPlace", "hotbarSlot",
            "hit", "crit", "damageDealt", "damageTaken",
            "useTargetDx", "useTargetDy", "useTargetDz",
            "useTargetFace", "useTargetBlockType", "useActionType",
            "segment"
    };

    public static final String HEADER = String.join(",", COLUMNS);

    /** First index of the 58 model observation columns inside {@link #COLUMNS}. */
    public static final int OBSERVATION_START = 7;
    /** Number of observation columns fed to the behavior-cloning model. */
    public static final int OBSERVATION_COUNT = 58;
    /**
     * Ordered model observation columns (58). This slice of {@link #COLUMNS}
     * is the single source of truth shared by the recorder, ONNX metadata
     * validation and the live bot observation extractor.
     */
    public static final String[] OBSERVATION_COLUMNS = Arrays.copyOfRange(
            COLUMNS, OBSERVATION_START, OBSERVATION_START + OBSERVATION_COUNT);

    /** Sidecar index written once per match. */
    public static final String META_HEADER = String.join(",",
            "schema_version", "match_id", "start_time", "end_time", "duration_seconds",
            "kit_id", "arena_id", "arena_instance", "mode",
            "player1_uuid", "player1_name", "player1_rank", "player1_elo",
            "player2_uuid", "player2_name", "player2_rank", "player2_elo",
            "winner_role", "ticks_recorded", "dropped_ticks", "aborted"
    );

    // Hazard types (nearHazardType)
    public static final int HAZARD_NONE = 0;
    public static final int HAZARD_END_CRYSTAL = 1;
    public static final int HAZARD_TNT_MINECART = 2;
    public static final int HAZARD_PROJECTILE = 3;
    public static final int HAZARD_BLOCK = 4;

    // Main-hand categories
    public static final int ITEM_OTHER = 0;
    public static final int ITEM_SWORD = 1;
    public static final int ITEM_AXE = 2;
    public static final int ITEM_MACE = 3;
    public static final int ITEM_SPEAR = 4;
    public static final int ITEM_TRIDENT = 5;
    public static final int ITEM_END_CRYSTAL = 6;
    public static final int ITEM_OBSIDIAN_OR_ANCHOR = 7;
    public static final int ITEM_MINECART_OR_RAIL = 8;
    public static final int ITEM_WIND_CHARGE = 9;
    public static final int ITEM_PEARL = 10;
    public static final int ITEM_GAPPLE = 11;
    public static final int ITEM_POTION = 12;
    public static final int ITEM_BOW_CROSSBOW = 13;
    public static final int ITEM_UTILITY_BUCKET_WEB = 14;

    // Offhand categories
    public static final int OFFHAND_OTHER = 0;
    public static final int OFFHAND_SHIELD = 1;
    public static final int OFFHAND_TOTEM = 2;
    public static final int OFFHAND_GAPPLE = 3;
    public static final int OFFHAND_CRYSTAL_OR_ANCHOR = 4;

    // Block categories
    public static final int BLOCK_AIR = 0;
    public static final int BLOCK_SOLID = 1;
    public static final int BLOCK_OBSIDIAN = 2;
    public static final int BLOCK_RESPAWN_ANCHOR = 3;
    public static final int BLOCK_RAIL = 4;
    public static final int BLOCK_COBWEB = 5;
    public static final int BLOCK_LAVA = 6;
    public static final int BLOCK_WATER = 7;

    // useActionType
    public static final int USE_NONE = 0;
    public static final int USE_BLOCK_PLACE = 1;
    public static final int USE_ITEM = 2;
    public static final int USE_PROJECTILE = 3;
    public static final int USE_CONSUME = 4;
    public static final int USE_ENTITY = 5;

    private RecorderSchema() {
    }

    public static int mainItemId(@NotNull Material type) {
        if (type.isAir()) {
            return ITEM_OTHER;
        }
        String name = type.name();
        if (name.endsWith("_SWORD")) {
            return ITEM_SWORD;
        }
        if (name.endsWith("_AXE")) {
            return ITEM_AXE;
        }
        if (type == Material.MACE) {
            return ITEM_MACE;
        }
        if (name.endsWith("_SPEAR")) {
            return ITEM_SPEAR;
        }
        if (type == Material.TRIDENT) {
            return ITEM_TRIDENT;
        }
        if (type == Material.END_CRYSTAL) {
            return ITEM_END_CRYSTAL;
        }
        if (type == Material.OBSIDIAN || type == Material.CRYING_OBSIDIAN
                || type == Material.RESPAWN_ANCHOR) {
            return ITEM_OBSIDIAN_OR_ANCHOR;
        }
        if (type == Material.MINECART || type == Material.TNT_MINECART
                || type == Material.HOPPER_MINECART || type == Material.CHEST_MINECART
                || type == Material.FURNACE_MINECART
                || name.endsWith("_RAIL")) {
            return ITEM_MINECART_OR_RAIL;
        }
        if (type == Material.WIND_CHARGE) {
            return ITEM_WIND_CHARGE;
        }
        if (type == Material.ENDER_PEARL) {
            return ITEM_PEARL;
        }
        if (type == Material.GOLDEN_APPLE || type == Material.ENCHANTED_GOLDEN_APPLE) {
            return ITEM_GAPPLE;
        }
        if (type == Material.POTION || type == Material.SPLASH_POTION
                || type == Material.LINGERING_POTION) {
            return ITEM_POTION;
        }
        if (type == Material.BOW || type == Material.CROSSBOW) {
            return ITEM_BOW_CROSSBOW;
        }
        if (type == Material.WATER_BUCKET || type == Material.LAVA_BUCKET
                || type == Material.POWDER_SNOW_BUCKET || type == Material.COBWEB) {
            return ITEM_UTILITY_BUCKET_WEB;
        }
        return ITEM_OTHER;
    }

    public static int offhandItemId(@NotNull Material type) {
        if (type.isAir()) {
            return OFFHAND_OTHER;
        }
        if (type == Material.SHIELD) {
            return OFFHAND_SHIELD;
        }
        if (type == Material.TOTEM_OF_UNDYING) {
            return OFFHAND_TOTEM;
        }
        if (type == Material.GOLDEN_APPLE || type == Material.ENCHANTED_GOLDEN_APPLE) {
            return OFFHAND_GAPPLE;
        }
        if (type == Material.END_CRYSTAL || type == Material.RESPAWN_ANCHOR
                || type == Material.OBSIDIAN || type == Material.CRYING_OBSIDIAN) {
            return OFFHAND_CRYSTAL_OR_ANCHOR;
        }
        return OFFHAND_OTHER;
    }

    public static int blockId(@NotNull Material type) {
        if (type.isAir()) {
            return BLOCK_AIR;
        }
        if (type == Material.OBSIDIAN || type == Material.CRYING_OBSIDIAN) {
            return BLOCK_OBSIDIAN;
        }
        if (type == Material.RESPAWN_ANCHOR) {
            return BLOCK_RESPAWN_ANCHOR;
        }
        if (type.name().endsWith("_RAIL")) {
            return BLOCK_RAIL;
        }
        if (type == Material.COBWEB) {
            return BLOCK_COBWEB;
        }
        if (type == Material.LAVA) {
            return BLOCK_LAVA;
        }
        if (type == Material.WATER || type == Material.BUBBLE_COLUMN) {
            return BLOCK_WATER;
        }
        return BLOCK_SOLID;
    }

    public static int faceId(BlockFace face) {
        if (face == null) {
            return 0;
        }
        return switch (face) {
            case DOWN -> 1;
            case UP -> 2;
            case NORTH -> 3;
            case SOUTH -> 4;
            case WEST -> 5;
            case EAST -> 6;
            case SELF -> 7;
            default -> 8;
        };
    }

    public static int effectMask(@NotNull Player player) {
        int mask = 0;
        for (PotionEffect effect : player.getActivePotionEffects()) {
            PotionEffectType type = effect.getType();
            if (type == PotionEffectType.SPEED) {
                mask |= 1;
            } else if (type == PotionEffectType.SLOWNESS) {
                mask |= 1 << 1;
            } else if (type == PotionEffectType.STRENGTH) {
                mask |= 1 << 2;
            } else if (type == PotionEffectType.WEAKNESS) {
                mask |= 1 << 3;
            } else if (type == PotionEffectType.REGENERATION) {
                mask |= 1 << 4;
            } else if (type == PotionEffectType.POISON) {
                mask |= 1 << 5;
            } else if (type == PotionEffectType.FIRE_RESISTANCE) {
                mask |= 1 << 6;
            } else if (type == PotionEffectType.RESISTANCE) {
                mask |= 1 << 7;
            } else if (type == PotionEffectType.JUMP_BOOST) {
                mask |= 1 << 8;
            } else if (type == PotionEffectType.INVISIBILITY) {
                mask |= 1 << 9;
            }
        }
        return mask;
    }
}
