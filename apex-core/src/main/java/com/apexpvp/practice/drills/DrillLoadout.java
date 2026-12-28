package com.apexpvp.practice.drills;

import com.apexpvp.kit.Kit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the limited, drill-specific loadouts. Drills never hand out the full
 * MCPvP/PvPHQ kit: only the weapons, utility and armor needed for the scenario,
 * taken from the same official kit that ranked, duels and bot fights use.
 */
public final class DrillLoadout {

    private DrillLoadout() {
    }

    public static void applyPlayer(@NotNull Player player, @NotNull DrillDefinition definition, @NotNull Kit kit) {
        PlayerInventory inv = player.getInventory();
        clearVitals(player);

        inv.clear();
        inv.setArmorContents(armorFor(definition, kit));
        inv.setItemInOffHand(offHandFor(definition, kit));
        inv.setHeldItemSlot(0);

        String id = definition.id();
        switch (id) {
            case "STUN_SLAM" -> {
                give(inv, 0, take(kit, Material.NETHERITE_AXE, 1, Material.DIAMOND_AXE));
                give(inv, 1, take(kit, Material.MACE, 1));
            }
            case "WIND_LAUNCH_SMASH" -> {
                give(inv, 0, take(kit, Material.MACE, 1));
                give(inv, 1, take(kit, Material.WIND_CHARGE, 4));
            }
            case "WIND_BURST_CHAIN" -> {
                give(inv, 0, take(kit, Material.MACE, 1));
                give(inv, 1, take(kit, Material.WIND_CHARGE, 8));
            }
            case "ELYTRA_MACE" -> {
                give(inv, 0, take(kit, Material.MACE, 1));
                give(inv, 1, take(kit, Material.FIREWORK_ROCKET, 8));
                give(inv, 2, take(kit, Material.WIND_CHARGE, 4));
            }
            case "PEARL_MACE" -> {
                give(inv, 0, take(kit, Material.MACE, 1));
                give(inv, 1, take(kit, Material.ENDER_PEARL, 4));
            }
            case "HIT_CRYSTAL" -> {
                give(inv, 0, take(kit, Material.OBSIDIAN, 8));
                give(inv, 1, take(kit, Material.END_CRYSTAL, 4));
                give(inv, 2, take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD));
            }
            case "DTAP_CRYSTAL" -> {
                give(inv, 0, take(kit, Material.OBSIDIAN, 8));
                give(inv, 1, take(kit, Material.END_CRYSTAL, 8));
            }
            case "ANCHOR_COMBO" -> {
                give(inv, 0, take(kit, Material.RESPAWN_ANCHOR, 4));
                give(inv, 1, take(kit, Material.GLOWSTONE, 8));
                give(inv, 2, take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD));
            }
            case "PEARL_FLASH_COMBO" -> {
                give(inv, 0, take(kit, Material.ENDER_PEARL, 4));
                give(inv, 1, take(kit, Material.OBSIDIAN, 8));
                give(inv, 2, take(kit, Material.END_CRYSTAL, 4));
                give(inv, 3, take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD));
            }
            case "LUNGE_SWAP" -> {
                give(inv, 0, take(kit, Material.NETHERITE_SPEAR, 1));
                give(inv, 1, take(kit, Material.MACE, 1));
            }
            case "INSTA_CART" -> {
                give(inv, 0, take(kit, Material.RAIL, 8));
                give(inv, 1, take(kit, Material.TNT_MINECART, 4));
                give(inv, 2, take(kit, Material.FLINT_AND_STEEL, 1));
            }
            case "CROSSBOW_CART" -> {
                give(inv, 0, take(kit, Material.CROSSBOW, 1));
                give(inv, 1, take(kit, Material.ARROW, 16));
                give(inv, 2, take(kit, Material.RAIL, 8));
                give(inv, 3, take(kit, Material.TNT_MINECART, 4));
            }
            case "SHIELD_BREAKER" -> {
                give(inv, 0, take(kit, Material.DIAMOND_AXE, 1, Material.NETHERITE_AXE));
                give(inv, 1, take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD));
            }
            case "ANTI_STUN_DROP" -> give(inv, 0, take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD));
            case "HIT_SELECT_SPACING" -> give(inv, 0, take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD));
            case "PEARL_CATCH" -> {
                give(inv, 0, take(kit, Material.ENDER_PEARL, 4));
                give(inv, 1, take(kit, Material.WIND_CHARGE, 4));
                give(inv, 2, take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD));
            }
            case "WEB_TRAP_LAVA" -> {
                give(inv, 0, take(kit, Material.COBWEB, 8));
                give(inv, 1, take(kit, Material.LAVA_BUCKET, 1));
                give(inv, 2, take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD));
            }
            case "SAFE_PEARL_ESCAPE" -> {
                give(inv, 0, take(kit, Material.ENDER_PEARL, 4));
                give(inv, 1, take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD));
            }
            default -> {
                // Unknown/new drill: degrade to the kit's first hotbar slot only.
                ItemStack[] contents = kit.getMainContents();
                if (contents.length > 0 && contents[0] != null) {
                    inv.setItem(0, contents[0].clone());
                }
            }
        }
        player.updateInventory();
    }

    public static void applyBot(@NotNull Player bot, @NotNull DrillDefinition definition, @NotNull Kit kit) {
        PlayerInventory inv = bot.getInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);
        inv.setItemInOffHand(null);
        inv.setHeldItemSlot(0);

        switch (definition.behavior()) {
            case HOLD_SHIELD_STRAFE -> {
                ItemStack shield = take(kit, Material.SHIELD, 1);
                inv.setItemInOffHand(shield);
            }
            case AXE_PRESSURE -> give(inv, 0, take(kit, Material.NETHERITE_AXE, 1, Material.DIAMOND_AXE));
            case ESCAPE_PEARL_THROWER -> give(inv, 0, take(kit, Material.ENDER_PEARL, 16));
            default -> {
                // Stationary/retreating targets only need their behavior, not a full kit.
            }
        }
        bot.updateInventory();
    }

    private static ItemStack @NotNull [] armorFor(DrillDefinition definition, Kit kit) {
        ItemStack[] armor = kit.getArmorContents();
        ItemStack[] result = new ItemStack[4];
        for (int i = 0; i < 4 && i < armor.length; i++) {
            result[i] = armor[i] == null ? null : armor[i].clone();
        }
        if (definition.id().equals("ELYTRA_MACE")) {
            // Chest slot index 2 in Bukkit armor arrays.
            result[2] = take(kit, Material.ELYTRA, 1);
        }
        return result;
    }

    @Nullable
    private static ItemStack offHandFor(DrillDefinition definition, Kit kit) {
        return switch (definition.id()) {
            case "ANTI_STUN_DROP" -> take(kit, Material.SHIELD, 1);
            case "HIT_CRYSTAL", "DTAP_CRYSTAL", "ANCHOR_COMBO", "PEARL_FLASH_COMBO" ->
                    takeNullable(kit, Material.TOTEM_OF_UNDYING, 1);
            default -> null;
        };
    }

    public static void clearVitals(@NotNull Player player) {
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            player.setHealth(maxHealth.getValue());
        }
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        player.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
    }

    private static void give(@NotNull PlayerInventory inv, int slot, @Nullable ItemStack stack) {
        if (stack != null) {
            inv.setItem(slot, stack);
        }
    }

    /**
     * Copies an item from the official kit, falling back to the same material
     * if this particular kit variant does not carry the item.
     */
    public static ItemStack take(@NotNull Kit kit, @NotNull Material material, int amount, Material... fallbacks) {
        ItemStack found = takeNullable(kit, material, amount);
        if (found != null) {
            return found;
        }
        for (Material fallback : fallbacks) {
            found = takeNullable(kit, fallback, amount);
            if (found != null) {
                return found;
            }
        }
        return new ItemStack(material, Math.max(1, amount));
    }

    @Nullable
    public static ItemStack takeNullable(@NotNull Kit kit, @NotNull Material material, int amount) {
        ItemStack source = find(kit, material);
        if (source == null) {
            return null;
        }
        ItemStack copy = source.clone();
        copy.setAmount(Math.max(1, Math.min(amount, copy.getMaxStackSize())));
        return copy;
    }

    @Nullable
    private static ItemStack find(@NotNull Kit kit, @NotNull Material material) {
        for (ItemStack stack : kit.getMainContents()) {
            if (stack != null && stack.getType() == material) {
                return stack;
            }
        }
        ItemStack offhand = kit.getOffHand();
        if (offhand != null && offhand.getType() == material) {
            return offhand;
        }
        for (ItemStack stack : kit.getArmorContents()) {
            if (stack != null && stack.getType() == material) {
                return stack;
            }
        }
        return null;
    }
}
