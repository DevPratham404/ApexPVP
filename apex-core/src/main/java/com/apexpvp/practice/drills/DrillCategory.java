package com.apexpvp.practice.drills;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

/**
 * Top-level grouping used by the drill browser tabs.
 */
public enum DrillCategory {
    MACE("Mace", Material.MACE, "<gradient:#FFDA55:#FFAA00>Mace</gradient>"),
    CRYSTAL_ANCHOR("Crystal &amp; Anchor", Material.END_CRYSTAL, "<gradient:#FF00AA:#AA00FF>Crystal &amp; Anchor</gradient>"),
    CART_SPEAR("Cart &amp; Spear", Material.TNT_MINECART, "<gradient:#AAAAAA:#FFAA00>Cart &amp; Spear</gradient>"),
    SWORD_SHIELD("Sword &amp; Shield", Material.SHIELD, "<gradient:#55FF55:#00AA00>Sword &amp; Shield</gradient>"),
    MOVEMENT_UTILITY("Movement &amp; Utility", Material.ENDER_PEARL, "<gradient:#00FFAA:#00AAFF>Movement &amp; Utility</gradient>");

    private final String displayName;
    private final Material icon;
    private final String coloredName;

    DrillCategory(@NotNull String displayName, @NotNull Material icon, @NotNull String coloredName) {
        this.displayName = displayName;
        this.icon = icon;
        this.coloredName = coloredName;
    }

    @NotNull
    public String displayName() {
        return displayName;
    }

    @NotNull
    public Material icon() {
        return icon;
    }

    @NotNull
    public String coloredName() {
        return coloredName;
    }

    @NotNull
    public static DrillCategory fromName(@NotNull String raw) {
        String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT).replace(' ', '_').replace('-', '_');
        return valueOf(normalized);
    }
}
