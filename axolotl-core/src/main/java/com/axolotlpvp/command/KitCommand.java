package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.ArmorTrimSelection;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitArmorTrims;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.ui.gui.KitGUI;
import com.axolotlpvp.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Command handling in-game kit selection GUI and administrative kit configuration.
 * /kits
 * /kit create <id> [displayName]
 * /kit delete <id>
 * /kit give <player> <id>
 * /kit list
 */
public class KitCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;
    private final KitGUI kitGUI;

    public KitCommand(@NotNull AxolotlPvPPlugin plugin, @NotNull KitGUI kitGUI) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.kitGUI = Objects.requireNonNull(kitGUI, "kitGUI cannot be null");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (!CommandPermissions.require(sender, "axolotlpvp.kit")) {
            return true;
        }

        if (label.equalsIgnoreCase("kiteditor")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(TextUtil.parse("<red>Only players can edit kit layouts."));
                return true;
            }
            if (args.length >= 1) {
                Kit kit = plugin.getKitManager().getKit(args[0]);
                if (kit != null) {
                    plugin.getKitEditorGUI().open(player, kit);
                    return true;
                } else {
                    TextUtil.sendPrefixed(player, "<red>Kit '" + args[0] + "' not found. Opening kit selection...");
                }
            }
            kitGUI.openLayoutEditor(player);
            return true;
        }

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(TextUtil.parse("<red>Console must use /kit list."));
                return true;
            }
            kitGUI.open(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "list" -> {
                sender.sendMessage(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray> <gradient:#00FFAA:#00AAFF><bold>AVAILABLE KITS</bold></gradient> <dark_gray>================="));
                for (Kit kit : plugin.getKitManager().getAllKits()) {
                    sender.sendMessage(TextUtil.parse(" <dark_gray>»</dark_gray> <yellow>" + kit.getId() + "</yellow>: "
                            + kit.getDisplayName() + " <dark_gray>(</dark_gray><gray>Icon: " + kit.getIcon().getType().name()
                            + ", Category: " + com.axolotlpvp.ui.gui.KitMenuLayout.categorize(kit).key()
                            + (kit.isEnabled() ? "" : ", DISABLED") + "</gray><dark_gray>)</dark_gray>"));
                }
                sender.sendMessage(TextUtil.parse("<dark_gray>=================================================="));
                return true;
            }
            case "editor", "edit" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can edit kit layouts."));
                    return true;
                }
                if (args.length < 2) {
                    kitGUI.open(player, true);
                    return true;
                }
                String id = args[1].toLowerCase();
                Kit kit = plugin.getKitManager().getKit(id);
                if (kit == null) {
                    TextUtil.sendPrefixed(player, "<red>Kit '" + id + "' not found.");
                    return true;
                }
                if (player.hasPermission("axolotlpvp.kit.admin")) {
                    plugin.getAdminKitEditorGUI().open(player, kit);
                } else {
                    plugin.getKitEditorGUI().open(player, kit);
                }
                return true;
            }
            case "get" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to inspect/get kits."));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can use /kit get."));
                    return true;
                }
                if (args.length < 2) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit get <kit>");
                    return true;
                }
                String id = args[1].toLowerCase();
                Kit kit = plugin.getKitManager().getKit(id);
                if (kit == null) {
                    TextUtil.sendPrefixed(player, "<red>Kit '" + id + "' not found.");
                    return true;
                }
                PlayerProfile profile = plugin.getProfileManager() != null
                        ? plugin.getProfileManager().getProfile(player.getUniqueId()) : null;
                kit.apply(player, null, KitArmorTrims.forProfile(profile, kit.getId()));
                TextUtil.sendPrefixed(player, "<green>Equipped kit <yellow>" + kit.getId() + "</yellow> into your inventory.");
                TextUtil.sendPrefixed(player, "<gray>Tip: Modify items in your inventory and run <yellow>/kit set " + kit.getId() + "</yellow> to update it!");
                return true;
            }
            case "set" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to modify kits."));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can set kits from inventory."));
                    return true;
                }
                if (args.length < 2) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit set <kit>");
                    return true;
                }
                String id = args[1].toLowerCase();
                boolean updated = plugin.getKitManager().updateKitFromPlayer(id, player);
                if (updated) {
                    TextUtil.sendPrefixed(player, "<green>Successfully overwritten kit <yellow>" + id + "</yellow> with your current inventory and armor (saved to kits.yml)!");
                } else {
                    TextUtil.sendPrefixed(player, "<red>Kit '" + id + "' does not exist. Use /kit create " + id + " to create a new kit first.");
                }
                return true;
            }
            case "seticon" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to modify kit icons."));
                    return true;
                }
                if (args.length < 2) {
                    TextUtil.sendPrefixed(sender, "<red>Usage: /kit seticon <kit> [material]");
                    return true;
                }
                String id = args[1].toLowerCase();
                Kit kit = plugin.getKitManager().getKit(id);
                if (kit == null) {
                    TextUtil.sendPrefixed(sender, "<red>Kit '" + id + "' not found.");
                    return true;
                }

                if (args.length >= 3) {
                    Material mat = Material.matchMaterial(args[2].toUpperCase());
                    if (mat == null) {
                        TextUtil.sendPrefixed(sender, "<red>Invalid material: " + args[2]);
                        return true;
                    }
                    plugin.getKitManager().setKitIcon(id, mat);
                    TextUtil.sendPrefixed(sender, "<green>Updated icon of kit <yellow>" + id + "</yellow> to <gold>" + mat.name() + "</gold> (saved to kits.yml)!");
                    return true;
                } else if (sender instanceof Player player) {
                    ItemStack hand = player.getInventory().getItemInMainHand();
                    if (hand.getType() != Material.AIR) {
                        plugin.getKitManager().setKitIcon(id, hand.clone());
                        TextUtil.sendPrefixed(player, "<green>Updated icon of kit <yellow>" + id + "</yellow> to held item <gold>" + hand.getType().name() + "</gold> (saved to kits.yml)!");
                    } else {
                        TextUtil.sendPrefixed(player, "<red>Please hold an item in your hand or specify a material: /kit seticon " + id + " <material>");
                    }
                    return true;
                } else {
                    TextUtil.sendPrefixed(sender, "<red>Console must specify a material name: /kit seticon " + id + " <material>");
                    return true;
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to reload kits."));
                    return true;
                }
                plugin.getKitManager().reload();
                TextUtil.sendPrefixed(sender, "<green>Reloaded <yellow>" + plugin.getKitManager().getAllKits().size()
                        + "</yellow> kits from kits.yml.");
                return true;
            }
            case "category", "setcategory" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to move kits between categories."));
                    return true;
                }
                if (args.length < 3) {
                    TextUtil.sendPrefixed(sender, "<red>Usage: /kit category <kit> <classic|smp|mace|crystal|other|auto>");
                    TextUtil.sendPrefixed(sender, "<gray>Accepted: <yellow>" + com.axolotlpvp.ui.gui.KitMenuLayout.categoryKeys() + "</yellow>");
                    return true;
                }
                String id = args[1].toLowerCase();
                Kit kit = plugin.getKitManager().getKit(id);
                if (kit == null) {
                    TextUtil.sendPrefixed(sender, "<red>Kit '" + id + "' not found.");
                    return true;
                }
                boolean ok = plugin.getKitManager().setKitCategory(id, args[2]);
                if (ok) {
                    TextUtil.sendPrefixed(sender, "<green>Moved kit <yellow>" + id + "</yellow> to category <gold>"
                            + com.axolotlpvp.ui.gui.KitMenuLayout.categorize(plugin.getKitManager().getKit(id)).displayName()
                            + "</gold> (saved to kits.yml).");
                } else {
                    TextUtil.sendPrefixed(sender, "<red>Unknown category '" + args[2] + "'. Accepted: <yellow>"
                            + com.axolotlpvp.ui.gui.KitMenuLayout.categoryKeys() + "</yellow>");
                }
                return true;
            }
            case "create" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to create kits."));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can create kits from inventory."));
                    return true;
                }
                if (args.length < 2) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit create <id> [displayName]");
                    return true;
                }
                String id = args[1].toLowerCase();
                String displayName = args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length))
                        : "<gradient:#FFAA00:#FF5555>" + id.substring(0, 1).toUpperCase() + id.substring(1) + "</gradient>";

                boolean success = plugin.getKitManager().createKitFromPlayer(id, displayName, player);
                if (success) {
                    TextUtil.sendPrefixed(player, "<green>Kit <yellow>" + id + "</yellow> created from your current inventory and saved to kits.yml!");
                }
                return true;
            }
            case "clone", "duplicate", "copy" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to clone kits."));
                    return true;
                }
                if (args.length < 3) {
                    TextUtil.sendPrefixed(sender, "<red>Usage: /kit clone <source> <newId> [displayName]");
                    return true;
                }
                String sourceId = args[1].toLowerCase();
                String newId = args[2].toLowerCase();
                Kit source = plugin.getKitManager().getKit(sourceId);
                if (source == null) {
                    TextUtil.sendPrefixed(sender, "<red>Source kit '" + sourceId + "' not found.");
                    return true;
                }
                if (plugin.getKitManager().getKit(newId) != null) {
                    TextUtil.sendPrefixed(sender, "<red>Kit '" + newId + "' already exists.");
                    return true;
                }
                String cloneName = args.length >= 4
                        ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                        : source.getDisplayName();
                boolean cloned = plugin.getKitManager().duplicateKit(sourceId, newId, cloneName);
                if (cloned) {
                    TextUtil.sendPrefixed(sender, "<green>Cloned kit <yellow>" + sourceId + "</yellow> to <gold>"
                            + newId + "</gold> (saved to kits.yml).</green>");
                } else {
                    TextUtil.sendPrefixed(sender, "<red>Failed to clone kit '" + sourceId + "'.");
                }
                return true;
            }
            case "delete" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to delete kits."));
                    return true;
                }
                if (args.length < 2) {
                    TextUtil.sendPrefixed(sender, "<red>Usage: /kit delete <id>");
                    return true;
                }
                String id = args[1].toLowerCase();
                boolean deleted = plugin.getKitManager().deleteKitFromConfig(id);
                if (deleted) {
                    TextUtil.sendPrefixed(sender, "<green>Kit <yellow>" + id + "</yellow> successfully deleted from memory and kits.yml.");
                } else {
                    TextUtil.sendPrefixed(sender, "<red>Kit '" + id + "' not found.");
                }
                return true;
            }
            case "custom", "customkit", "customkits" -> {
                handleCustomKit(sender, args);
                return true;
            }
            case "trim", "trims", "armortrim" -> {
                handleTrim(sender, args);
                return true;
            }
            case "give" -> {
                if (!sender.hasPermission("axolotlpvp.kit.admin")) {
                    sender.sendMessage(TextUtil.parse("<red>You do not have permission to give kits."));
                    return true;
                }
                if (args.length < 3) {
                    TextUtil.sendPrefixed(sender, "<red>Usage: /kit give <player> <kit>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    TextUtil.sendPrefixed(sender, "<red>Player '" + args[1] + "' is not online.");
                    return true;
                }
                Kit kit = plugin.getKitManager().getKit(args[2]);
                if (kit == null) {
                    TextUtil.sendPrefixed(sender, "<red>Kit '" + args[2] + "' not found.");
                    return true;
                }
                PlayerProfile targetProfile = plugin.getProfileManager() != null
                        ? plugin.getProfileManager().getProfile(target.getUniqueId()) : null;
                kit.apply(target, null, KitArmorTrims.forProfile(targetProfile, kit.getId()));
                TextUtil.sendPrefixed(sender, "<green>Equipped kit <yellow>" + kit.getId() + "</yellow> to " + target.getName() + ".");
                TextUtil.sendPrefixed(target, "<green>Equipped kit <yellow>" + kit.getId() + "</yellow>.");
                return true;
            }
            default -> {
                if (sender instanceof Player player) {
                    kitGUI.open(player);
                } else {
                    TextUtil.sendPrefixed(sender, "<red>Usage: /kit <list|editor|trim|custom|create|clone|set|seticon|category|delete|give|reload>");
                }
                return true;
            }
        }
    }

    private void handleTrim(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>Only in-game players can customize armor trims."));
            return;
        }
        if (args.length < 2) {
            sendTrimUsage(player);
            return;
        }
        String kitId = args[1].toLowerCase();
        Kit kit = plugin.getKitManager().getKit(kitId);
        if (kit == null) {
            TextUtil.sendPrefixed(player, "<red>Kit '" + kitId + "' not found.");
            return;
        }
        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(player, "<red>Profile data not loaded.");
            return;
        }
        if (!ArmorTrimSelection.canUseTrims(profile.getRank())) {
            TextUtil.sendPrefixed(player, "<red>Armor trims are only available to <gold>Iron</gold> rank and above.");
            return;
        }
        if (args.length == 2) {
            if (plugin.getArmorTrimGUI() != null) {
                plugin.getArmorTrimGUI().open(player, kit);
            } else {
                TextUtil.sendPrefixed(player, "<red>Trim picker is unavailable.");
            }
            return;
        }

        String third = args[2].toLowerCase();
        if (isClearWord(third)) {
            plugin.getProfileManager().resetArmorTrim(player.getUniqueId(), kit.getId());
            TextUtil.sendPrefixed(player, "<yellow>All armor trims removed for <gold>" + kit.getDisplayName() + "</gold>.");
            return;
        }

        KitArmorTrims current = KitArmorTrims.deserialize(profile.getArmorTrim(kit.getId()));
        com.axolotlpvp.kit.KitArmorTrims.ArmorPiece piece = com.axolotlpvp.kit.KitArmorTrims.ArmorPiece.parse(third);

        // /kit trim <kit> <piece> clear  -> remove only that piece
        if (piece != null && args.length == 4 && isClearWord(args[3].toLowerCase())) {
            KitArmorTrims updated = current.without(piece);
            persistKitTrims(player, profile, kit, updated);
            TextUtil.sendPrefixed(player, "<yellow>" + piece.getDisplayName() + " trim removed for <gold>"
                    + kit.getDisplayName() + "</gold>.");
            return;
        }

        ArmorTrimSelection selection;
        KitArmorTrims updated;
        String pieceLabel;
        if (piece != null) {
            // /kit trim <kit> <piece> <material> <pattern>
            if (args.length < 5) {
                TextUtil.sendPrefixed(player, "<red>Usage: /kit trim <kit> <piece> <material> <pattern>");
                TextUtil.sendPrefixed(player, "<gray>Pieces: <yellow>" + String.join(", ", pieceNames()) + "</yellow>");
                return;
            }
            selection = new ArmorTrimSelection(args[3], args[4]);
            if (!selection.isValid()) {
                sendTrimOptions(player);
                return;
            }
            updated = current.with(piece, selection);
            pieceLabel = piece.getDisplayName();
        } else if (args.length == 4) {
            // Legacy /kit trim <kit> <material> <pattern>: apply to every piece
            selection = new ArmorTrimSelection(args[2], args[3]);
            if (!selection.isValid()) {
                sendTrimOptions(player);
                return;
            }
            updated = KitArmorTrims.empty();
            for (com.axolotlpvp.kit.KitArmorTrims.ArmorPiece p : com.axolotlpvp.kit.KitArmorTrims.ArmorPiece.values()) {
                updated = updated.with(p, selection);
            }
            pieceLabel = "All armor";
        } else {
            sendTrimUsage(player);
            return;
        }

        persistKitTrims(player, profile, kit, updated);
        TextUtil.sendPrefixed(player, "<green>Armor trim set for <gold>" + kit.getDisplayName()
                + "</gold> (" + pieceLabel + "): <yellow>" + selection.material() + "</yellow> / <yellow>"
                + selection.pattern() + "</yellow>.");
    }

    private void persistKitTrims(@NotNull Player player, @NotNull PlayerProfile profile,
                                 @NotNull Kit kit, @NotNull KitArmorTrims trims) {
        if (trims.isEmpty()) {
            plugin.getProfileManager().resetArmorTrim(player.getUniqueId(), kit.getId());
        } else {
            profile.setArmorTrim(kit.getId(), trims.serialize());
            plugin.getProfileManager().saveProfile(profile);
        }
    }

    private static boolean isClearWord(@NotNull String value) {
        return value.equals("clear") || value.equals("remove") || value.equals("reset")
                || value.equals("off") || value.equals("none");
    }

    private static java.util.List<String> pieceNames() {
        java.util.List<String> names = new ArrayList<>();
        for (com.axolotlpvp.kit.KitArmorTrims.ArmorPiece p : com.axolotlpvp.kit.KitArmorTrims.ArmorPiece.values()) {
            names.add(p.getKey());
        }
        return names;
    }

    private static void sendTrimUsage(@NotNull Player player) {
        TextUtil.sendPrefixed(player, "<yellow>Usage: /kit trim <kit> [piece] [material pattern]");
        TextUtil.sendPrefixed(player, "<gray>Or run <yellow>/kit trim <kit></yellow> to open the armor trim picker GUI.");
    }

    private static void sendTrimOptions(@NotNull Player player) {
        TextUtil.sendPrefixed(player, "<red>Unknown trim material or pattern.");
        TextUtil.sendPrefixed(player, "<gray>Pieces: <yellow>" + String.join(", ", pieceNames()) + "</yellow>");
        TextUtil.sendPrefixed(player, "<gray>Materials: <yellow>"
                + String.join(", ", ArmorTrimSelection.availableMaterials()) + "</yellow>");
        TextUtil.sendPrefixed(player, "<gray>Patterns: <yellow>"
                + String.join(", ", ArmorTrimSelection.availablePatterns()) + "</yellow>");
    }

    private void handleCustomKit(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.parse("<red>Only in-game players can manage custom kits."));
            return;
        }
        if (plugin.getProfileManager() == null) {
            TextUtil.sendPrefixed(player, "<red>Profile manager is unavailable.");
            return;
        }
        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(player, "<red>Profile data not loaded.");
            return;
        }
        if (args.length < 2) {
            sendCustomKitUsage(player);
            return;
        }
        String action = args[1].toLowerCase();
        switch (action) {
            case "create" -> {
                if (args.length < 3) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit custom create <id> [displayName]");
                    return;
                }
                String id = args[2].toLowerCase();
                if (!com.axolotlpvp.kit.CustomKit.isValidId(id)) {
                    TextUtil.sendPrefixed(player, "<red>Custom kit ids must be 1-16 characters of <yellow>a-z, 0-9, _ or -</yellow>.");
                    return;
                }
                if (plugin.getKitManager().getKit(id) != null) {
                    TextUtil.sendPrefixed(player, "<red>'" + id + "' is an official kit id. Choose a different name.");
                    return;
                }
                if (profile.getCustomKit(id) != null) {
                    TextUtil.sendPrefixed(player, "<red>You already have a custom kit named <yellow>" + id
                            + "</yellow>. Use <yellow>/kit custom update " + id + "</yellow> to overwrite it.");
                    return;
                }
                if (profile.getAllCustomKits().size() >= com.axolotlpvp.kit.CustomKit.MAX_CUSTOM_KITS) {
                    TextUtil.sendPrefixed(player, "<red>You already have the maximum of <yellow>"
                            + com.axolotlpvp.kit.CustomKit.MAX_CUSTOM_KITS + "</yellow> custom kits. Delete one first.");
                    return;
                }
                String requestedName = args.length >= 4
                        ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                        : id;
                String displayName = com.axolotlpvp.kit.CustomKit.sanitizeDisplayName(requestedName, id);
                com.axolotlpvp.kit.CustomKit kit = com.axolotlpvp.kit.CustomKit.fromPlayer(id, displayName, player);
                if (kit.isEmpty()) {
                    TextUtil.sendPrefixed(player, "<red>Your inventory and armor are empty. Put items in your inventory to create a custom kit.");
                    return;
                }
                profile.putCustomKit(kit);
                plugin.getProfileManager().saveProfile(profile);
                TextUtil.sendPrefixed(player, "<green>Created custom kit <gold>" + kit.getDisplayName()
                        + "</gold> (<yellow>" + id + "</yellow>) from your inventory (<white>"
                        + profile.getAllCustomKits().size() + "/" + com.axolotlpvp.kit.CustomKit.MAX_CUSTOM_KITS
                        + "</white>).");
                TextUtil.sendPrefixed(player, "<gray>Equip it with <yellow>/kit custom give " + id
                        + "</yellow> or duel with <yellow>/duel <player> " + id + "</yellow>.");
            }
            case "update", "set", "save" -> {
                if (args.length < 3) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit custom update <id>");
                    return;
                }
                String id = args[2].toLowerCase();
                com.axolotlpvp.kit.CustomKit existing = profile.getCustomKit(id);
                if (existing == null) {
                    TextUtil.sendPrefixed(player, "<red>You do not have a custom kit named <yellow>" + id + "</yellow>.");
                    return;
                }
                com.axolotlpvp.kit.CustomKit kit = com.axolotlpvp.kit.CustomKit.fromPlayer(id, existing.getDisplayName(), player);
                if (kit.isEmpty()) {
                    TextUtil.sendPrefixed(player, "<red>Your inventory and armor are empty. Put items in your inventory to update a custom kit.");
                    return;
                }
                profile.putCustomKit(kit);
                plugin.getProfileManager().saveProfile(profile);
                TextUtil.sendPrefixed(player, "<green>Updated custom kit <gold>" + kit.getDisplayName()
                        + "</gold> (<yellow>" + id + "</yellow>) from your current inventory.");
            }
            case "delete", "remove" -> {
                if (args.length < 3) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit custom delete <id>");
                    return;
                }
                String id = args[2].toLowerCase();
                if (profile.getCustomKit(id) == null) {
                    TextUtil.sendPrefixed(player, "<red>You do not have a custom kit named <yellow>" + id + "</yellow>.");
                    return;
                }
                plugin.getProfileManager().deleteCustomKit(player.getUniqueId(), id);
                TextUtil.sendPrefixed(player, "<green>Deleted custom kit <yellow>" + id + "</yellow>.");
            }
            case "give", "equip" -> {
                if (args.length < 3) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /kit custom give <id>");
                    return;
                }
                String id = args[2].toLowerCase();
                com.axolotlpvp.kit.CustomKit custom = profile.getCustomKit(id);
                if (custom == null) {
                    TextUtil.sendPrefixed(player, "<red>You do not have a custom kit named <yellow>" + id + "</yellow>.");
                    return;
                }
                custom.toKit().apply(player, null);
                TextUtil.sendPrefixed(player, "<green>Equipped custom kit <gold>" + custom.getDisplayName()
                        + "</gold> (<yellow>" + id + "</yellow>) into your inventory.");
            }
            case "list" -> {
                java.util.Map<String, com.axolotlpvp.kit.CustomKit> kits = profile.getAllCustomKits();
                sender.sendMessage(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray> <gradient:#00FFAA:#00AAFF><bold>YOUR CUSTOM KITS</bold></gradient> <dark_gray>================="));
                if (kits.isEmpty()) {
                    sender.sendMessage(TextUtil.parse(" <gray>You have no custom kits yet. Create one with <yellow>/kit custom create <id> [name]</yellow>."));
                } else {
                    for (com.axolotlpvp.kit.CustomKit custom : kits.values()) {
                        sender.sendMessage(TextUtil.parse(" <dark_gray>»</dark_gray> <yellow>" + custom.getId() + "</yellow>: <white>"
                                + custom.getDisplayName() + "</white> <dark_gray>(</dark_gray><gray>/kit custom give "
                                + custom.getId() + "</gray><dark_gray>)</dark_gray>"));
                    }
                    sender.sendMessage(TextUtil.parse(" <gray>Used <yellow>" + kits.size() + "/"
                            + com.axolotlpvp.kit.CustomKit.MAX_CUSTOM_KITS + "</yellow> custom kit slots."));
                }
                sender.sendMessage(TextUtil.parse("<dark_gray>=================================================="));
            }
            default -> sendCustomKitUsage(player);
        }
    }

    private static void sendCustomKitUsage(@NotNull Player player) {
        TextUtil.sendPrefixed(player, "<yellow>Custom kits: <gold>/kit custom create <id> [name]</gold> <gray>|</gray> "
                + "<gold>/kit custom update <id></gold> <gray>|</gray> <gold>/kit custom delete <id></gold> <gray>|</gray> "
                + "<gold>/kit custom give <id></gold> <gray>|</gray> <gold>/kit custom list</gold>");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (label.equalsIgnoreCase("kiteditor")) {
            if (args.length == 1) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getAllKits()) kits.add(k.getId());
                return kits;
            }
            return Collections.emptyList();
        }

        if (args.length == 1) {
            List<String> list = new ArrayList<>();
            list.add("list");
            list.add("editor");
            list.add("trim");
            list.add("custom");
            if (sender.hasPermission("axolotlpvp.kit.admin")) {
                list.add("create");
                list.add("clone");
                list.add("delete");
                list.add("give");
                list.add("set");
                list.add("seticon");
                list.add("category");
                list.add("get");
                list.add("reload");
            }
            return list;
        }

        String sub = args[0].toLowerCase();
        if (sub.equals("clone") || sub.equals("duplicate") || sub.equals("copy")) {
            if (args.length == 2) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getAllKits()) kits.add(k.getId());
                return kits;
            }
            return Collections.emptyList();
        }
        if (sub.equals("category") || sub.equals("setcategory")) {
            if (args.length == 2) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getAllKits()) kits.add(k.getId());
                return kits;
            } else if (args.length == 3) {
                List<String> cats = new ArrayList<>();
                for (com.axolotlpvp.ui.gui.KitMenuLayout.Category c : com.axolotlpvp.ui.gui.KitMenuLayout.Category.values()) {
                    cats.add(c.key());
                }
                cats.add("auto");
                return cats;
            }
            return Collections.emptyList();
        }
        if (sub.equals("trim") || sub.equals("trims") || sub.equals("armortrim")) {
            if (args.length == 2) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getEnabledKits()) kits.add(k.getId());
                return kits;
            } else if (args.length == 3) {
                List<String> opts = new ArrayList<>(pieceNames());
                opts.addAll(ArmorTrimSelection.availableMaterials());
                opts.add("clear");
                return opts;
            } else if (args.length == 4) {
                if (com.axolotlpvp.kit.KitArmorTrims.ArmorPiece.parse(args[2]) != null) {
                    List<String> opts = new ArrayList<>(ArmorTrimSelection.availableMaterials());
                    opts.add("clear");
                    return opts;
                }
                return ArmorTrimSelection.availablePatterns();
            } else if (args.length == 5) {
                if (com.axolotlpvp.kit.KitArmorTrims.ArmorPiece.parse(args[2]) != null) {
                    return ArmorTrimSelection.availablePatterns();
                }
            }
            return Collections.emptyList();
        }
        if (sub.equals("custom") || sub.equals("customkit") || sub.equals("customkits")) {
            if (args.length == 2) {
                return Arrays.asList("create", "update", "delete", "give", "list");
            }
            if (args.length == 3 && (args[1].equalsIgnoreCase("delete") || args[1].equalsIgnoreCase("update")
                    || args[1].equalsIgnoreCase("set") || args[1].equalsIgnoreCase("save")
                    || args[1].equalsIgnoreCase("give") || args[1].equalsIgnoreCase("equip")
                    || args[1].equalsIgnoreCase("remove"))) {
                if (sender instanceof Player p && plugin.getProfileManager() != null) {
                    PlayerProfile profile = plugin.getProfileManager().getProfile(p.getUniqueId());
                    if (profile != null) return new ArrayList<>(profile.getAllCustomKits().keySet());
                }
            }
            return Collections.emptyList();
        }
        if (sub.equals("delete") || sub.equals("get") || sub.equals("set") || sub.equals("seticon") || sub.equals("editor") || sub.equals("edit")) {
            if (args.length == 2) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getAllKits()) kits.add(k.getId());
                return kits;
            } else if (args.length == 3 && sub.equals("seticon")) {
                List<String> mats = new ArrayList<>();
                for (Material m : Material.values()) {
                    if (m.isItem() && !m.isAir()) mats.add(m.name().toLowerCase());
                }
                return mats;
            }
        } else if (sub.equals("give")) {
            if (args.length == 2) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) players.add(p.getName());
                return players;
            } else if (args.length == 3) {
                List<String> kits = new ArrayList<>();
                for (Kit k : plugin.getKitManager().getAllKits()) kits.add(k.getId());
                return kits;
            }
        }

        return Collections.emptyList();
    }
}
