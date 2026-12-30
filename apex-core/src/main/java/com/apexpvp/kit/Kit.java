package com.apexpvp.kit;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Combat Kit holding armor, hotbar/inventory items, potion effects, and ruleset flags.
 */
public class Kit {

    private final String id;
    private final String displayName;
    private final ItemStack icon;
    private final ItemStack[] mainContents;
    private final ItemStack[] armorContents;
    private final ItemStack offHand;
    private final List<PotionEffect> potionEffects;
    private final KitRules rules;
    private final boolean enabled;
    private final String category;
    private final KitCapabilities capabilities;

    public Kit(@NotNull String id,
               @NotNull String displayName,
               @NotNull ItemStack icon,
               @NotNull ItemStack[] mainContents,
               @NotNull ItemStack[] armorContents,
               @Nullable ItemStack offHand,
               @NotNull List<PotionEffect> potionEffects,
               @NotNull KitRules rules) {
        this(id, displayName, icon, mainContents, armorContents, offHand, potionEffects, rules, true, null);
    }

    public Kit(@NotNull String id,
               @NotNull String displayName,
               @NotNull ItemStack icon,
               @NotNull ItemStack[] mainContents,
               @NotNull ItemStack[] armorContents,
               @Nullable ItemStack offHand,
               @NotNull List<PotionEffect> potionEffects,
               @NotNull KitRules rules,
               boolean enabled) {
        this(id, displayName, icon, mainContents, armorContents, offHand, potionEffects, rules, enabled, null);
    }

    public Kit(@NotNull String id,
               @NotNull String displayName,
               @NotNull ItemStack icon,
               @NotNull ItemStack[] mainContents,
               @NotNull ItemStack[] armorContents,
               @Nullable ItemStack offHand,
               @NotNull List<PotionEffect> potionEffects,
               @NotNull KitRules rules,
               boolean enabled,
               @Nullable String category) {
        this.id = Objects.requireNonNull(id, "id cannot be null").toLowerCase();
        this.displayName = Objects.requireNonNull(displayName, "displayName cannot be null");
        this.icon = Objects.requireNonNull(icon, "icon cannot be null").clone();
        this.mainContents = cloneItemArray(mainContents, 36);
        this.armorContents = cloneItemArray(armorContents, 4);
        this.offHand = offHand != null ? offHand.clone() : null;
        this.potionEffects = Collections.unmodifiableList(new ArrayList<>(potionEffects));
        this.rules = Objects.requireNonNull(rules, "rules cannot be null");
        this.enabled = enabled;
        this.category = normalizeCategory(category);
        this.capabilities = KitCapabilities.infer(this.mainContents, this.offHand);
    }

    @Nullable
    private static String normalizeCategory(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(java.util.Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Applies this kit to a player, respecting any custom hotbar layout saved in their profile.
     */
    public void apply(@NotNull Player player, @Nullable String customHotbarLayout) {
        apply(player, customHotbarLayout, null);
    }

    /**
     * Applies this kit to a player with an optional per-player cosmetic armor trim.
     * Callers are responsible for checking the Iron+ rank requirement before passing a trim.
     */
    public void apply(@NotNull Player player,
                      @Nullable String customHotbarLayout,
                      @Nullable ArmorTrimSelection trim) {
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);

        // Clear active potion effects
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }

        // Prepare main inventory
        ItemStack[] finalContents = cloneItemArray(mainContents, 36);

        // Apply custom hotbar permutation if valid
        if (customHotbarLayout != null && !customHotbarLayout.isBlank()) {
            Map<Integer, Integer> mapping = HotbarSerializer.deserialize(customHotbarLayout);
            if (HotbarLayoutValidator.isValid(mapping)) {
                ItemStack[] reordered = cloneItemArray(finalContents, 36);
                java.util.Set<Integer> assignedTargets = mapping.keySet();
                java.util.Set<Integer> usedSources = new java.util.HashSet<>(mapping.values());

                // Clear all source slots being moved to prevent cloning items
                for (int sourceSlot : mapping.values()) {
                    if (sourceSlot < reordered.length) {
                        reordered[sourceSlot] = null;
                    }
                }
                // Clear target hotbar slots before placing relocated items
                for (int targetHotbar : mapping.keySet()) {
                    if (targetHotbar < 9) {
                        reordered[targetHotbar] = null;
                    }
                }
                for (Map.Entry<Integer, Integer> entry : mapping.entrySet()) {
                    int targetHotbar = entry.getKey();
                    int sourceSlot = entry.getValue();
                    if (sourceSlot < mainContents.length && mainContents[sourceSlot] != null) {
                        reordered[targetHotbar] = mainContents[sourceSlot].clone();
                    }
                    // Preserve displaced item: if the target slot originally had an item and
                    // was not reassigned to another target slot, place it in the vacated source slot
                    if (targetHotbar != sourceSlot && !usedSources.contains(targetHotbar) && !assignedTargets.contains(sourceSlot)) {
                        if (targetHotbar < mainContents.length && mainContents[targetHotbar] != null && sourceSlot < reordered.length && reordered[sourceSlot] == null) {
                            reordered[sourceSlot] = mainContents[targetHotbar].clone();
                        }
                    }
                }
                finalContents = reordered;
            }
        }

        // Set storage contents (slots 0..35) without wiping armor/offhand
        player.getInventory().setStorageContents(finalContents);

        // Set armor contents (slots 36..39), applying the player's chosen trim when present
        ItemStack[] finalArmor = cloneItemArray(armorContents, 4);
        if (trim != null) {
            org.bukkit.inventory.meta.trim.TrimMaterial material = trim.resolveMaterial();
            org.bukkit.inventory.meta.trim.TrimPattern pattern = trim.resolvePattern();
            if (material != null && pattern != null) {
                finalArmor = ArmorTrimSelection.applyToArmor(finalArmor, material, pattern);
            }
        }
        player.getInventory().setArmorContents(finalArmor);

        // Set offhand (slot 40)
        if (offHand != null) {
            player.getInventory().setItemInOffHand(offHand.clone());
        } else {
            player.getInventory().setItemInOffHand(null);
        }

        // Apply potion effects
        for (PotionEffect effect : potionEffects) {
            player.addPotionEffect(effect);
        }

        // Apply attack cooldown rule for Combo Mode (1.8 no-delay combat emulation)
        AttributeInstance attackSpeed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attackSpeed != null) {
            if (rules.comboMode()) {
                attackSpeed.setBaseValue(1024.0); // Eliminates 1.9+ weapon cooldown
            } else {
                attackSpeed.setBaseValue(4.0); // Modern default
            }
        }

        // Reset vitals
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            player.setHealth(maxHealth.getValue());
        }
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
        player.updateInventory();
    }

    private static ItemStack[] cloneItemArray(ItemStack[] source, int expectedSize) {
        ItemStack[] result = new ItemStack[expectedSize];
        if (source != null) {
            for (int i = 0; i < Math.min(source.length, expectedSize); i++) {
                if (source[i] != null) {
                    result[i] = source[i].clone();
                }
            }
        }
        return result;
    }

    @NotNull
    public String getId() {
        return id;
    }

    @NotNull
    public String getDisplayName() {
        return displayName;
    }

    @NotNull
    public ItemStack getIcon() {
        return icon.clone();
    }

    public boolean isEnabled() {
        return enabled;
    }

    @NotNull
    public Kit withEnabled(boolean newEnabled) {
        return new Kit(id, displayName, icon, mainContents, armorContents, offHand, potionEffects, rules, newEnabled, category);
    }

    @NotNull
    public Kit withIcon(@NotNull ItemStack newIcon) {
        return new Kit(id, displayName, newIcon, mainContents, armorContents, offHand, potionEffects, rules, enabled, category);
    }

    @NotNull
    public Kit withRules(@NotNull KitRules newRules) {
        return new Kit(id, displayName, icon, mainContents, armorContents, offHand, potionEffects, newRules, enabled, category);
    }

    @NotNull
    public Kit withDisplayName(@NotNull String newDisplayName) {
        return new Kit(id, newDisplayName, icon, mainContents, armorContents, offHand, potionEffects, rules, enabled, category);
    }

    @NotNull
    public Kit withCategory(@Nullable String newCategory) {
        return new Kit(id, displayName, icon, mainContents, armorContents, offHand, potionEffects, rules, enabled, newCategory);
    }

    /**
     * Optional explicit menu category (for example {@code "classic"},
     * {@code "smp"}, {@code "mace"}, {@code "crystal"}). {@code null} means the
     * category is inferred from the kit id / built-in rules.
     */
    @Nullable
    public String getCategory() {
        return category;
    }

    @NotNull
    public ItemStack[] getMainContents() {
        return cloneItemArray(mainContents, 36);
    }

    @NotNull
    public ItemStack[] getArmorContents() {
        return cloneItemArray(armorContents, 4);
    }

    @Nullable
    public ItemStack getOffHand() {
        return offHand != null ? offHand.clone() : null;
    }

    @NotNull
    public List<PotionEffect> getPotionEffects() {
        return potionEffects;
    }

    @NotNull
    public KitRules getRules() {
        return rules;
    }

    @NotNull
    public KitCapabilities getCapabilities() {
        return capabilities;
    }
}
