package com.axolotlpvp.ui.gui.admin;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitRules;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Main admin screen for a kit's global rules.
 *
 * <p>Every combat/world toggle lives here. Selecting "Edit Kit Globally" opens the
 * item-layout editor, so admins get a clear rules-first workflow without mixing
 * item transfers and rule buttons in one inventory.</p>
 */
public class AdminKitRulesGUI implements Listener {

    public static final class RulesHolder implements InventoryHolder {
        private final String kitId;
        private Inventory inventory;

        public RulesHolder(@NotNull String kitId) {
            this.kitId = kitId;
        }

        @NotNull
        public String getKitId() {
            return kitId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    public static final class DeleteConfirmHolder implements InventoryHolder {
        private final String kitId;
        private Inventory inventory;

        public DeleteConfirmHolder(@NotNull String kitId) {
            this.kitId = kitId;
        }

        @NotNull
        public String getKitId() {
            return kitId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private final AxolotlPvPPlugin plugin;

    public AdminKitRulesGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    public void open(@NotNull Player player, @NotNull Kit kit) {
        if (!player.hasPermission("axolotlpvp.kit.admin")) {
            TextUtil.sendPrefixed(player, "<red>You lack permission to edit global kit rules.");
            return;
        }

        RulesHolder holder = new RulesHolder(kit.getId());
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.parse("<dark_gray>Kit Settings » </dark_gray>" + kit.getDisplayName()));
        holder.setInventory(inv);
        fill(inv);

        KitRules rules = kit.getRules();

        // Header
        ItemStack header = new ItemStack(kit.getIcon().getType());
        ItemMeta hMeta = header.getItemMeta();
        if (hMeta != null) {
            hMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>" + kit.getDisplayName() + "</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Kit ID: <yellow>" + kit.getId() + "</yellow>"));
            lore.add(TextUtil.parse("<gray>Status: " + (kit.isEnabled()
                    ? "<green>ENABLED</green>" : "<red>DISABLED</red> <dark_gray>(hidden from players)</dark_gray>")));
            lore.add(TextUtil.parse("<gray>Global rules apply to every queue,</gray>"));
            lore.add(TextUtil.parse("<gray>duel, party match, and practice bot.</gray>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Click a toggle to switch it instantly.</gray>"));
            lore.add(TextUtil.parse("<green>Edit Kit Globally</green> <gray>changes items & layout.</gray>"));
            hMeta.lore(lore);
            header.setItemMeta(hMeta);
        }
        inv.setItem(4, header);

        inv.setItem(10, toggle(Material.BRICKS, "Allow Building",
                rules.allowBuild(), "Players may place blocks during the match."));
        inv.setItem(11, toggle(Material.IRON_PICKAXE, "Allow Block Breaking",
                rules.allowBlockBreak(), "Players may break blocks during the match."));
        inv.setItem(12, toggle(Material.BREAD, "Allow Hunger",
                rules.allowHunger(), "Food depletion is active."));
        inv.setItem(13, toggle(Material.ZOMBIE_SPAWN_EGG, "Allow Mob Spawning",
                rules.allowMobs(), "Natural mob spawning is allowed in the arena."));
        inv.setItem(14, toggle(Material.GOLDEN_APPLE, "Natural Regeneration",
                rules.naturalRegeneration(), "Vanilla health regeneration is active."));
        inv.setItem(15, toggle(Material.FEATHER, "Fall Damage",
                rules.fallDamage(), "Players take fall damage."));

        inv.setItem(19, toggle(Material.BLAZE_POWDER, "Combo Mode",
                rules.comboMode(), "1.8-style no attack cooldown."));
        inv.setItem(20, toggle(Material.SLIME_BLOCK, "Sumo Mode",
                rules.sumoMode(), "Ring-out rules; falling or water eliminates."));
        inv.setItem(21, toggle(Material.MUSHROOM_STEW, "Soup Mode",
                rules.soupMode(), "Stews heal and turn into bowls."));
        inv.setItem(22, toggle(Material.GLASS_BOTTLE, "Remove Empty Bottles",
                rules.removeEmptyBottles(), "Glass bottles disappear after drinking."));
        inv.setItem(23, toggle(Material.CRAFTING_TABLE, "Disable Crafting",
                rules.disableCrafting(), "Crafting is blocked during the match."));

        inv.setItem(24, cooldown(Material.ENDER_PEARL, "Ender Pearl Cooldown",
                rules.enderPearlCooldown(), "Seconds between pearl throws."));
        inv.setItem(25, cooldown(Material.ENCHANTED_GOLDEN_APPLE, "Golden Apple Cooldown",
                rules.goldenAppleCooldown(), "Seconds between gapple eats."));
        inv.setItem(16, toggle(kit.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE, "Kit Enabled",
                kit.isEnabled(), "Disabled kits are hidden from players and queues."));

        // Slot 40: edit the actual items/layout globally.
        ItemStack edit = new ItemStack(Material.DIAMOND_CHESTPLATE);
        ItemMeta eMeta = edit.getItemMeta();
        if (eMeta != null) {
            eMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Edit Kit Globally</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Opens the global item editor:</gray>"));
            lore.add(TextUtil.parse("<gray>armor, offhand, backpack, hotbar,</gray>"));
            lore.add(TextUtil.parse("<gray>icon, inventory snapshot, and save.</gray>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Edit items & layout</yellow>"));
            eMeta.lore(lore);
            edit.setItemMeta(eMeta);
        }
        inv.setItem(40, edit);

        // Slot 45: reset all rules to safe defaults.
        ItemStack reset = new ItemStack(Material.REDSTONE_BLOCK);
        ItemMeta rMeta = reset.getItemMeta();
        if (rMeta != null) {
            rMeta.displayName(TextUtil.parse("<red><bold>Reset Rules to Defaults</bold></red>"));
            rMeta.lore(List.of(
                    TextUtil.parse("<gray>Building/breaking/mobs off,</gray>"),
                    TextUtil.parse("<gray>hunger on, regen & fall damage on.</gray>"),
                    TextUtil.parse(""),
                    TextUtil.parse("<red><bold>CLICK</bold></red> <gray>» Reset this kit's rules</gray>")));
            reset.setItemMeta(rMeta);
        }
        inv.setItem(45, reset);

        // Slot 43: permanently delete this kit (with confirmation).
        ItemStack delete = new ItemStack(Material.LAVA_BUCKET);
        ItemMeta dMeta = delete.getItemMeta();
        if (dMeta != null) {
            dMeta.displayName(TextUtil.parse("<dark_red><bold>Delete Kit</bold></dark_red>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Permanently removes <yellow>" + kit.getId() + "</yellow>.</gray>"));
            lore.add(TextUtil.parse("<red>This cannot be undone.</red>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<red><bold>CLICK</bold></red> <gray>» Delete this kit</gray>"));
            dMeta.lore(lore);
            delete.setItemMeta(dMeta);
        }
        inv.setItem(43, delete);

        // Slot 49: back to kit selection.
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        if (bMeta != null) {
            bMeta.displayName(TextUtil.parse("<yellow>« Back to Kit Selection</yellow>"));
            back.setItemMeta(bMeta);
        }
        inv.setItem(49, back);

        player.openInventory(inv);
        playClick(player);
    }

    /** Confirmation screen shown before a kit is permanently deleted. */
    public void openDeleteConfirm(@NotNull Player player, @NotNull Kit kit) {
        DeleteConfirmHolder holder = new DeleteConfirmHolder(kit.getId());
        Inventory inv = Bukkit.createInventory(holder, 27,
                TextUtil.parse("<dark_red><bold>Delete Kit?</bold></dark_red>"));
        holder.setInventory(inv);
        fill(inv);

        ItemStack icon = kit.getIcon().clone();
        ItemMeta iMeta = icon.getItemMeta();
        if (iMeta != null) {
            iMeta.displayName(TextUtil.parse("<gradient:#FF5555:#AA0000><bold>" + kit.getDisplayName() + "</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Kit ID: <yellow>" + kit.getId() + "</yellow>"));
            lore.add(TextUtil.parse("<red>This will permanently remove the kit</red>"));
            lore.add(TextUtil.parse("<red>and its layout from kits.yml.</red>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            iMeta.lore(lore);
            icon.setItemMeta(iMeta);
        }
        inv.setItem(13, icon);

        ItemStack confirm = new ItemStack(Material.LIME_CONCRETE);
        ItemMeta cMeta = confirm.getItemMeta();
        if (cMeta != null) {
            cMeta.displayName(TextUtil.parse("<green><bold>Confirm Delete</bold></green>"));
            cMeta.lore(List.of(TextUtil.parse("<gray>Permanently delete <yellow>" + kit.getId() + "</yellow>.</gray>")));
            confirm.setItemMeta(cMeta);
        }
        inv.setItem(11, confirm);

        ItemStack cancel = new ItemStack(Material.RED_CONCRETE);
        ItemMeta xMeta = cancel.getItemMeta();
        if (xMeta != null) {
            xMeta.displayName(TextUtil.parse("<red><bold>Cancel</bold></red>"));
            xMeta.lore(List.of(TextUtil.parse("<gray>Keep this kit and go back.</gray>")));
            cancel.setItemMeta(xMeta);
        }
        inv.setItem(15, cancel);

        player.openInventory(inv);
        playClick(player);
    }

    private ItemStack toggle(@NotNull Material material, @NotNull String name, boolean enabled, @NotNull String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse((enabled ? "<green><bold>" : "<red><bold>") + name + "</bold>"
                    + (enabled ? "</green>" : "</red>")));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>" + description + "</gray>"));
            lore.add(TextUtil.parse("<gray>Current: " + status(enabled)));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<yellow>▶ Click to toggle</yellow>"));
            meta.lore(lore);
            if (enabled) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack cooldown(@NotNull Material material, @NotNull String name, int seconds, @NotNull String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>" + name + "</bold></gold>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>" + description + "</gray>"));
            lore.add(TextUtil.parse("<gray>Current: <yellow>" + (seconds <= 0 ? "Disabled" : seconds + "s") + "</yellow>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<yellow>▶ Click to cycle 0 → 5 → 10 → 15 → 30s</yellow>"));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String status(boolean enabled) {
        return enabled ? "<green>ENABLED</green>" : "<red>DISABLED</red>";
    }

    private void fill(@NotNull Inventory inv) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            filler.setItemMeta(meta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof DeleteConfirmHolder deleteHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;
            int slot = event.getRawSlot();
            if (slot == 11) {
                deleteKit(player, deleteHolder.getKitId());
            } else if (slot == 15) {
                Kit kit = plugin.getKitManager().getKit(deleteHolder.getKitId());
                player.closeInventory();
                if (kit != null) {
                    open(player, kit);
                } else {
                    plugin.getKitGUI().open(player, true);
                }
            }
            return;
        }

        if (!(event.getInventory().getHolder() instanceof RulesHolder holder)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        Kit kit = plugin.getKitManager().getKit(holder.getKitId());
        if (kit == null) {
            player.closeInventory();
            return;
        }

        int slot = event.getRawSlot();
        KitRules rules = kit.getRules();

        if (slot == 16) {
            boolean newState = !kit.isEnabled();
            Kit saved = kit.withEnabled(newState);
            plugin.getKitManager().registerKit(saved);
            plugin.getKitManager().saveKitToConfig(saved);
            TextUtil.sendPrefixed(player, newState
                    ? "<green>Enabled kit <gold>" + kit.getDisplayName() + "</gold>."
                    : "<red>Disabled kit <gold>" + kit.getDisplayName() + "</gold>. It is now hidden from players.");
            playClick(player);
            open(player, saved);
            return;
        }

        KitRules updated = switch (slot) {
            case 10 -> rules.withAllowBuild(!rules.allowBuild());
            case 11 -> rules.withAllowBlockBreak(!rules.allowBlockBreak());
            case 12 -> rules.withAllowHunger(!rules.allowHunger());
            case 13 -> rules.withAllowMobs(!rules.allowMobs());
            case 14 -> rules.withNaturalRegeneration(!rules.naturalRegeneration());
            case 15 -> rules.withFallDamage(!rules.fallDamage());
            case 19 -> rules.withComboMode(!rules.comboMode());
            case 20 -> rules.withSumoMode(!rules.sumoMode());
            case 21 -> rules.withSoupMode(!rules.soupMode());
            case 22 -> rules.withRemoveEmptyBottles(!rules.removeEmptyBottles());
            case 23 -> rules.withDisableCrafting(!rules.disableCrafting());
            case 24 -> rules.withEnderPearlCooldown(nextCooldown(rules.enderPearlCooldown()));
            case 25 -> rules.withGoldenAppleCooldown(nextCooldown(rules.goldenAppleCooldown()));
            default -> null;
        };

        if (updated != null) {
            Kit saved = kit.withRules(updated);
            plugin.getKitManager().registerKit(saved);
            plugin.getKitManager().saveKitToConfig(saved);
            TextUtil.sendPrefixed(player, "<green>Saved global rule for <gold>" + kit.getDisplayName() + "</gold>.");
            playClick(player);
            open(player, saved);
            return;
        }

        switch (slot) {
            case 40 -> {
                player.closeInventory();
                plugin.getAdminKitEditorGUI().open(player, kit);
            }
            case 45 -> {
                Kit reset = kit.withRules(KitRules.defaults());
                plugin.getKitManager().registerKit(reset);
                plugin.getKitManager().saveKitToConfig(reset);
                TextUtil.sendPrefixed(player, "<yellow>Reset all global rules for <gold>" + kit.getDisplayName() + "</gold>.");
                playClick(player);
                open(player, reset);
            }
            case 43 -> {
                player.closeInventory();
                openDeleteConfirm(player, kit);
            }
            case 49 -> {
                player.closeInventory();
                plugin.getKitGUI().open(player, true);
            }
            default -> { }
        }
    }

    private void deleteKit(@NotNull Player player, @NotNull String kitId) {
        Kit kit = plugin.getKitManager().getKit(kitId);
        player.closeInventory();
        if (kit == null) {
            plugin.getKitGUI().open(player, true);
            return;
        }
        if (plugin.getKitManager().getAllKits().size() <= 1) {
            TextUtil.sendPrefixed(player, "<red>You cannot delete the last remaining kit.");
            open(player, kit);
            return;
        }
        boolean deleted = plugin.getKitManager().deleteKitFromConfig(kit.getId());
        if (deleted) {
            TextUtil.sendPrefixed(player, "<red>Deleted kit <gold>" + kit.getId() + "</gold> from kits.yml.");
        } else {
            TextUtil.sendPrefixed(player, "<red>Failed to delete kit <gold>" + kit.getId() + "</gold>.");
        }
        plugin.getKitGUI().open(player, true);
    }

    private int nextCooldown(int current) {
        return switch (current) {
            case 0 -> 5;
            case 5 -> 10;
            case 10 -> 15;
            case 15 -> 30;
            default -> 0;
        };
    }

    private void playClick(@NotNull Player player) {
        try {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof RulesHolder
                || event.getInventory().getHolder() instanceof DeleteConfirmHolder) {
            event.setCancelled(true);
        }
    }
}
