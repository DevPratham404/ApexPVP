package com.axolotlpvp.kit;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Content-derived capability flags for a kit.
 *
 * <p>These flags let the training recorder decide which expensive per-tick scans
 * (entity radar, block hazard index, ray tracing) are actually relevant. They are
 * inferred from the kit's items rather than its id, so newly created axe, cart,
 * trident, or crystal kits work automatically.</p>
 */
public record KitCapabilities(
        boolean crystals,
        boolean carts,
        boolean projectiles,
        boolean blockHazards,
        boolean mace,
        boolean spear,
        boolean trident,
        boolean survival
) {

    /** Backwards-compatible constructor for callers that predate the survival flag. */
    public KitCapabilities(boolean crystals,
                           boolean carts,
                           boolean projectiles,
                           boolean blockHazards,
                           boolean mace,
                           boolean spear,
                           boolean trident) {
        this(crystals, carts, projectiles, blockHazards, mace, spear, trident, false);
    }

    /**
     * True when the per-tick 8-block entity radar is useful for this kit.
     * Pure sword/axe/sum o/boxing kits skip it entirely.
     */
    public boolean entityRadar() {
        return crystals || carts || trident || blockHazards;
    }

    /**
     * True when the block hazard index (cobwebs/lava) should be queried.
     */
    public boolean blockRadar() {
        return blockHazards || crystals || carts;
    }

    /**
     * Infers capabilities by scanning the kit's main inventory and offhand.
     */
    @NotNull
    public static KitCapabilities infer(@NotNull ItemStack[] mainContents, @Nullable ItemStack offHand) {
        boolean crystals = false;
        boolean carts = false;
        boolean projectiles = false;
        boolean blockHazards = false;
        boolean mace = false;
        boolean spear = false;
        boolean trident = false;
        boolean survival = false;

        for (ItemStack item : mainContents) {
            if (item == null) {
                continue;
            }
            Material type = item.getType();
            if (type.isAir()) {
                continue;
            }
            String name = type.name();

            if (type == Material.END_CRYSTAL
                    || type == Material.RESPAWN_ANCHOR
                    || type == Material.OBSIDIAN
                    || type == Material.CRYING_OBSIDIAN
                    || type == Material.GLOWSTONE) {
                crystals = true;
            }
            if (type == Material.TNT_MINECART
                    || type == Material.MINECART
                    || type == Material.RAIL
                    || type == Material.ACTIVATOR_RAIL
                    || type == Material.DETECTOR_RAIL
                    || type == Material.POWERED_RAIL) {
                carts = true;
            }
            if (type == Material.TRIDENT
                    || type == Material.BOW
                    || type == Material.CROSSBOW
                    || type == Material.ENDER_PEARL
                    || type == Material.WIND_CHARGE) {
                projectiles = true;
            }
            if (type == Material.COBWEB
                    || type == Material.LAVA_BUCKET
                    || type == Material.WATER_BUCKET
                    || type == Material.POWDER_SNOW_BUCKET) {
                blockHazards = true;
            }
            if (type == Material.MACE) {
                mace = true;
            }
            if (name.endsWith("_SPEAR")) {
                spear = true;
            }
            if (type == Material.TRIDENT) {
                trident = true;
            }
            if (isSurvivalItem(type, name)) {
                survival = true;
            }
        }

        if (offHand != null && !offHand.getType().isAir()) {
            Material type = offHand.getType();
            String name = type.name();
            if (type == Material.END_CRYSTAL || type == Material.RESPAWN_ANCHOR
                    || type == Material.OBSIDIAN || type == Material.CRYING_OBSIDIAN) {
                crystals = true;
            }
            if (type == Material.TRIDENT) {
                projectiles = true;
                trident = true;
            }
            if (type == Material.ENDER_PEARL || type == Material.WIND_CHARGE) {
                projectiles = true;
            }
            if (name.endsWith("_SPEAR")) {
                spear = true;
            }
            if (isSurvivalItem(type, name)) {
                survival = true;
            }
        }

        return new KitCapabilities(crystals, carts, projectiles, blockHazards, mace, spear, trident, survival);
    }

    private static boolean isSurvivalItem(@NotNull Material type, @NotNull String name) {
        return type == Material.GOLDEN_APPLE
                || type == Material.ENCHANTED_GOLDEN_APPLE
                || type == Material.SPLASH_POTION
                || type == Material.POTION
                || type == Material.MUSHROOM_STEW
                || type == Material.RABBIT_STEW
                || type == Material.BEETROOT_SOUP
                || type == Material.WATER_BUCKET
                || type == Material.SHIELD
                || type == Material.ENDER_PEARL
                || name.endsWith("_SWORD")
                || name.endsWith("_AXE");
    }
}
