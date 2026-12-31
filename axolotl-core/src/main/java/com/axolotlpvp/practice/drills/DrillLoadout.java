package com.axolotlpvp.practice.drills;

import com.axolotlpvp.kit.Kit;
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
 * MCPvP/PvPClubs/Hoplite kit: only the weapons, utility and armor needed for
 * the scenario, taken from the same official kit that ranked, duels and bot
 * fights use.
 *
 * <p>Between reps the inventory is reconciled slot-by-slot instead of being
 * wiped and rewritten. Keeping the main-hand stack untouched preserves the
 * vanilla attack-charge ticker, so a click made right after a new rep starts
 * is never silently dropped by the server.</p>
 */
public final class DrillLoadout {

    private static final int MAIN_SIZE = 36;

    private DrillLoadout() {
    }

    /**
     * Applies (or refreshes) the drill loadout on the player.
     *
     * @param firstApply true on the first rep/session load, false on later reps
     *                   when only missing/consumed items need restoring
     */
    public static void applyPlayer(@NotNull Player player, @NotNull DrillDefinition definition, @NotNull Kit kit) {
        applyPlayer(player, definition, kit, false);
    }

    public static void applyPlayer(@NotNull Player player, @NotNull DrillDefinition definition,
                                   @NotNull Kit kit, boolean firstApply) {
        PlayerInventory inv = player.getInventory();
        clearVitals(player);

        ItemStack[] desiredMain = mainFor(definition, kit);
        ItemStack[] desiredArmor = armorFor(definition, kit);
        ItemStack desiredOffhand = offHandFor(definition, kit);

        for (int slot = 0; slot < MAIN_SIZE; slot++) {
            reconcile(inv, slot, desiredMain[slot]);
        }
        // Armor slots in PlayerInventory are indexed 36..39 (boots..helmet order).
        ItemStack[] currentArmor = inv.getArmorContents();
        for (int i = 0; i < 4; i++) {
            ItemStack want = i < desiredArmor.length ? desiredArmor[i] : null;
            ItemStack have = i < currentArmor.length ? currentArmor[i] : null;
            if (!sameStack(have, want)) {
                inv.setItem(36 + i, want == null ? null : want.clone());
            }
        }
        ItemStack currentOffhand = inv.getItemInOffHand();
        if (!sameStack(currentOffhand, desiredOffhand)) {
            inv.setItemInOffHand(desiredOffhand == null ? null : desiredOffhand.clone());
        }
        if (inv.getHeldItemSlot() != 0) {
            inv.setHeldItemSlot(0);
        }
        // Refresh the client view without rebuilding matching stacks.
        player.updateInventory();
    }

    private static void reconcile(PlayerInventory inv, int slot, @Nullable ItemStack desired) {
        ItemStack existing = inv.getItem(slot);
        if (sameStack(existing, desired)) {
            return;
        }
        inv.setItem(slot, desired == null ? null : desired.clone());
    }

    private static boolean sameStack(@Nullable ItemStack existing, @Nullable ItemStack desired) {
        boolean existingEmpty = isEmpty(existing);
        boolean desiredEmpty = isEmpty(desired);
        if (existingEmpty || desiredEmpty) {
            return existingEmpty && desiredEmpty;
        }
        return existing.getType() == desired.getType()
                && existing.getAmount() == desired.getAmount()
                && existing.isSimilar(desired);
    }

    private static boolean isEmpty(@Nullable ItemStack stack) {
        return stack == null || stack.getType().isAir();
    }

    private static ItemStack[] mainFor(DrillDefinition definition, Kit kit) {
        ItemStack[] main = new ItemStack[MAIN_SIZE];
        String id = definition.id();
        switch (id) {
            case "STUN_SLAM" -> {
                main[0] = take(kit, Material.NETHERITE_AXE, 1, Material.DIAMOND_AXE);
                main[1] = take(kit, Material.MACE, 1);
            }
            case "WIND_LAUNCH_SMASH" -> {
                main[0] = take(kit, Material.MACE, 1);
                main[1] = take(kit, Material.WIND_CHARGE, 4);
            }
            case "WIND_BURST_CHAIN" -> {
                main[0] = take(kit, Material.MACE, 1);
                main[1] = take(kit, Material.WIND_CHARGE, 8);
            }
            case "ELYTRA_MACE" -> {
                main[0] = take(kit, Material.MACE, 1);
                main[1] = take(kit, Material.FIREWORK_ROCKET, 8);
                main[2] = take(kit, Material.WIND_CHARGE, 4);
            }
            case "PEARL_MACE" -> {
                main[0] = take(kit, Material.MACE, 1);
                main[1] = take(kit, Material.ENDER_PEARL, 4);
            }
            case "HIT_CRYSTAL" -> {
                main[0] = take(kit, Material.OBSIDIAN, 8);
                main[1] = take(kit, Material.END_CRYSTAL, 4);
                main[2] = take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD);
            }
            case "DTAP_CRYSTAL" -> {
                main[0] = take(kit, Material.OBSIDIAN, 8);
                main[1] = take(kit, Material.END_CRYSTAL, 8);
            }
            case "ANCHOR_COMBO" -> {
                main[0] = take(kit, Material.RESPAWN_ANCHOR, 4);
                main[1] = take(kit, Material.GLOWSTONE, 8);
                main[2] = take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD);
            }
            case "PEARL_FLASH_COMBO" -> {
                main[0] = take(kit, Material.ENDER_PEARL, 4);
                main[1] = take(kit, Material.OBSIDIAN, 8);
                main[2] = take(kit, Material.END_CRYSTAL, 4);
                main[3] = take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD);
            }
            case "LUNGE_SWAP" -> {
                main[0] = take(kit, Material.NETHERITE_SPEAR, 1);
                main[1] = take(kit, Material.MACE, 1);
            }
            case "INSTA_CART" -> {
                main[0] = take(kit, Material.RAIL, 8);
                main[1] = take(kit, Material.TNT_MINECART, 4);
                main[2] = take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD);
            }
            case "CROSSBOW_CART" -> {
                main[0] = take(kit, Material.CROSSBOW, 1);
                main[1] = take(kit, Material.ARROW, 16);
                main[2] = take(kit, Material.RAIL, 8);
                main[3] = take(kit, Material.TNT_MINECART, 4);
            }
            case "SHIELD_BREAKER" -> {
                main[0] = take(kit, Material.DIAMOND_AXE, 1, Material.NETHERITE_AXE);
                main[1] = take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD);
            }
            case "ANTI_STUN_DROP" -> main[0] = take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD);
            case "HIT_SELECT_SPACING" -> main[0] = take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD);
            case "PEARL_CATCH" -> {
                main[0] = take(kit, Material.ENDER_PEARL, 4);
                main[1] = take(kit, Material.WIND_CHARGE, 4);
                main[2] = take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD);
            }
            case "WEB_TRAP_LAVA" -> {
                main[0] = take(kit, Material.COBWEB, 8);
                main[1] = take(kit, Material.LAVA_BUCKET, 1);
                main[2] = take(kit, Material.DIAMOND_SWORD, 1, Material.NETHERITE_SWORD);
            }
            case "SAFE_PEARL_ESCAPE" -> {
                main[0] = take(kit, Material.ENDER_PEARL, 4);
                main[1] = take(kit, Material.NETHERITE_SWORD, 1, Material.DIAMOND_SWORD);
            }
            default -> {
                // Unknown/new drill: degrade to the kit's first hotbar slot only.
                ItemStack[] contents = kit.getMainContents();
                if (contents.length > 0 && contents[0] != null) {
                    main[0] = contents[0].clone();
                }
            }
        }
        return main;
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
