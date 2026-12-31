package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaManager;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.util.TextUtil;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Administrative arena command for managing templates, viewing instances, teleporting,
 * setting spawn coordinates, and reloading configurations:
 * Usage: /arena list
 *        /arena tp <template>
 *        /arena setspawn <template> <a|b|spec>
 *        /arena reload
 */
public class ArenaCommand implements CommandExecutor, TabCompleter {

    private final AxolotlPvPPlugin plugin;

    public ArenaCommand(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender,
                             @NotNull Command command,
                             @NotNull String label,
                             @NotNull String[] args) {
        if (!sender.hasPermission("axolotlpvp.arena.admin")) {
            sender.sendMessage(TextUtil.parse("<red>You lack permission to execute arena administrative commands."));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>AxolotlPvP Arena Management</bold></gradient>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena list</yellow> <gray>- View all configured templates & instances</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena toggle <template></yellow> <gray>- Toggle arena enabled/maintenance mode</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena seticon <template> [material]</yellow> <gray>- Set unique map icon (uses held item if omitted)</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena create</yellow> <gray>- Start the guided in-game arena wizard</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena wizard</yellow> <gray>- Alias for the guided arena creation wizard</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena wand</yellow> <gray>- Get the arena selection wand (blaze rod)</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena import <file> <id> [displayName]</yellow> <gray>- Import schematic from schematics/ or maps/ folder</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena tp <template></yellow> <gray>- Teleport into arena platform</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena setspawn <template> <a|b|c|d|spec|ffa></yellow> <gray>- Update spawn point</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena reload</yellow> <gray>- Reload arenas.yml and regenerate platforms</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena rebuild <template|all></yellow> <gray>- Clear & re-paste arena cells (removes leftover bedrock)</gray>"));
            sender.sendMessage(TextUtil.parse("<yellow>/arena delete <template></yellow> <gray>- Permanently remove an arena</gray>"));
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "wizard", "guide" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can use the arena creation wizard."));
                    return true;
                }
                plugin.getArenaWizard().start(player);
                return true;
            }

            case "wand" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can receive the arena wand."));
                    return true;
                }
                if (!plugin.getArenaWizard().isActive(player)) {
                    plugin.getArenaWizard().start(player);
                }
                plugin.getArenaWizard().giveWand(player);
                TextUtil.sendPrefixed(player, "<green>Arena creation wand given! Left/right-click blocks to select corners, then type <yellow>confirm</yellow>.");
                return true;
            }

            case "import" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /arena import <schematicFile> <id> [displayName]"));
                    return true;
                }
                String fileName = args[1];
                String id = args[2].toLowerCase();
                String displayName = args.length >= 4 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : id;

                if (ArenaManager.isInternalTemplateId(id)) {
                    sender.sendMessage(TextUtil.parse("<red>That arena id is reserved for an internal arena."));
                    return true;
                }
                if (plugin.getArenaManager().getTemplate(id) != null) {
                    sender.sendMessage(TextUtil.parse("<red>An arena template with ID '<yellow>" + id + "</yellow>' already exists!"));
                    return true;
                }

                File schemFile = plugin.getArenaManager().getSchematicFile(fileName);
                if (schemFile == null) {
                    sender.sendMessage(TextUtil.parse("<red>Schematic file '<yellow>" + fileName +
                            "</yellow>' not found in <white>plugins/AxolotlPvP/schematics/</white> or <white>plugins/AxolotlPvP/maps/</white>!"));
                    List<String> available = plugin.getArenaManager().getAvailableSchematicFiles();
                    if (!available.isEmpty()) {
                        sender.sendMessage(TextUtil.parse("<gray>Available maps in folder: <gold>" + String.join(", ", available) + "</gold>"));
                    }
                    return true;
                }

                ArenaBounds bounds = com.axolotlpvp.integration.worldedit.WorldEditHook.getSchematicBounds(schemFile);
                if (bounds == null) {
                    bounds = new ArenaBounds(-35, 0, -35, 35, 40, 35);
                }

                int halfX = bounds.getMaxX() * 2 / 3;
                ArenaTemplate.SpawnPoint spawnA = new ArenaTemplate.SpawnPoint(-halfX, 1.0, 0.5, -90.0f, 0.0f);
                ArenaTemplate.SpawnPoint spawnB = new ArenaTemplate.SpawnPoint(halfX, 1.0, 0.5, 90.0f, 0.0f);
                ArenaTemplate.SpawnPoint spec = new ArenaTemplate.SpawnPoint(0.5, 15.0, 0.5, 0.0f, 45.0f);

                boolean created = plugin.getArenaManager().createTemplate(id, displayName, bounds, spawnA, spawnB, spec, fileName);
                if (created) {
                    sender.sendMessage(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>MAP IMPORTED!</bold></gradient> Imported <gold>" +
                            fileName + "</gold> as arena <gold>" + displayName + "</gold> (<yellow>" + id + "</yellow>)!\n" +
                            "<gray>Next step: Set your spawns with <yellow>/arena setspawn " + id + " <a|b|spec></yellow>."));
                    applyDefaultArenaIcon(sender, id);
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Failed to register imported arena template."));
                }
                return true;
            }

            case "create" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only players can create an arena."));
                    return true;
                }
                if (args.length < 2) {
                    plugin.getArenaWizard().start(player);
                    return true;
                }
                String id = args[1].toLowerCase();
                if (ArenaManager.isInternalTemplateId(id)) {
                    TextUtil.sendPrefixed(player, "<red>That arena id is reserved for an internal arena.");
                    return true;
                }
                if (plugin.getArenaManager().getTemplate(id) != null) {
                    TextUtil.sendPrefixed(player, "<red>An arena template with ID '<yellow>" + id + "</yellow>' already exists!");
                    return true;
                }

                String displayName = args.length >= 3 ? args[2] : id;
                ArenaBounds bounds = null;
                String schematicFileName = null;
                File copiedSchematic = null;

                // 1. Try to read active WorldEdit selection
                ArenaBounds weBounds = com.axolotlpvp.integration.worldedit.WorldEditHook.getPlayerSelectionBounds(player);
                if (weBounds != null) {
                    int width = weBounds.getMaxX() - weBounds.getMinX() + 1;
                    int depth = weBounds.getMaxZ() - weBounds.getMinZ() + 1;
                    if (width < 5 || depth < 5) {
                        TextUtil.sendPrefixed(player, "<red>Your WorldEdit selection is too small. "
                                + "Select at least a 5x5 area.");
                        return true;
                    }

                    int centerX = (weBounds.getMinX() + weBounds.getMaxX()) / 2;
                    int centerZ = (weBounds.getMinZ() + weBounds.getMaxZ()) / 2;
                    int minY = weBounds.getMinY();

                    int relMinX = weBounds.getMinX() - centerX;
                    int relMaxX = weBounds.getMaxX() - centerX;
                    int relMinZ = weBounds.getMinZ() - centerZ;
                    int relMaxZ = weBounds.getMaxZ() - centerZ;
                    int relMaxY = Math.max(25, weBounds.getMaxY() - minY);

                    bounds = new ArenaBounds(relMinX, 0, relMinZ, relMaxX, relMaxY, relMaxZ);
                    schematicFileName = id + ".schem";

                    // Actually copy the selected blocks into the schematic that the new
                    // arena cell will paste. Merely registering the bounds is not enough.
                    File schematicsFolder = plugin.getArenaManager().getSchematicsFolder();
                    if (schematicsFolder == null && plugin.getDataFolder() != null) {
                        schematicsFolder = new File(plugin.getDataFolder(), "schematics");
                    }
                    if (schematicsFolder == null) {
                        TextUtil.sendPrefixed(player, "<red>Could not locate the arena schematics folder.");
                        return true;
                    }
                    copiedSchematic = new File(schematicsFolder, schematicFileName);
                    boolean copied = com.axolotlpvp.integration.worldedit.WorldEditHook.saveRegionAsSchematic(
                            player.getWorld(),
                            weBounds.getMinX(), weBounds.getMinY(), weBounds.getMinZ(),
                            weBounds.getMaxX(), weBounds.getMaxY(), weBounds.getMaxZ(),
                            copiedSchematic);
                    if (!copied) {
                        TextUtil.sendPrefixed(player, "<red>Could not copy your WorldEdit selection into a schematic. "
                                + "Make sure FastAsyncWorldEdit or WorldEdit is installed and try again.");
                        return true;
                    }
                    TextUtil.sendPrefixed(player, "<green>Captured WorldEdit selection: <white>" +
                            width + "x" + depth + "</white> blocks and saved <white>" +
                            copiedSchematic.getName() + "</white>!");
                } else {
                    int radius = 30;
                    if (args.length >= 4) {
                        try {
                            radius = Integer.parseInt(args[3]);
                        } catch (NumberFormatException ignored) {}
                    }
                    bounds = new ArenaBounds(-radius, 0, -radius, radius, 40, radius);
                    TextUtil.sendPrefixed(player, "<yellow>No WorldEdit selection found. Defaulting to radius <gold>" + radius + "</gold> blocks.");
                }

                int halfX = bounds.getMaxX() * 2 / 3;
                ArenaTemplate.SpawnPoint spawnA = new ArenaTemplate.SpawnPoint(-halfX, 1.0, 0.5, -90.0f, 0.0f);
                ArenaTemplate.SpawnPoint spawnB = new ArenaTemplate.SpawnPoint(halfX, 1.0, 0.5, 90.0f, 0.0f);
                ArenaTemplate.SpawnPoint spec = new ArenaTemplate.SpawnPoint(0.5, 15.0, 0.5, 0.0f, 45.0f);

                boolean created = schematicFileName != null
                        ? plugin.getArenaManager().createTemplate(id, displayName, bounds, spawnA, spawnB, spec, schematicFileName)
                        : plugin.getArenaManager().createTemplate(id, displayName, bounds, spawnA, spawnB, spec);
                if (created) {
                    TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>ARENA CREATED!</bold></gradient> Arena <gold>" + displayName +
                            "</gold> (<yellow>" + id + "</yellow>) is now registered!\n" +
                            "<gray>Next step: Set your spawns with <yellow>/arena setspawn " + id + " <a|b|spec></yellow>.");
                    applyDefaultArenaIcon(sender, id);
                } else {
                    if (copiedSchematic != null) {
                        //noinspection ResultOfMethodCallIgnored
                        copiedSchematic.delete();
                    }
                    TextUtil.sendPrefixed(player, "<red>Failed to create arena template.");
                }
                return true;
            }

            case "list" -> {
                Collection<ArenaTemplate> templates = plugin.getArenaManager().getAllTemplates();
                sender.sendMessage(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Arena Templates</bold></gradient> <gray>(" + templates.size() + " loaded):</gray>"));
                for (ArenaTemplate t : templates) {
                    List<ArenaInstance> instances = plugin.getArenaManager().getInstances(t.getId());
                    int active = (int) instances.stream().filter(i -> i.getState() != com.axolotlpvp.arena.ArenaState.AVAILABLE).count();
                    int width = t.getRelativeBounds().getMaxX() - t.getRelativeBounds().getMinX();
                    int length = t.getRelativeBounds().getMaxZ() - t.getRelativeBounds().getMinZ();
                    sender.sendMessage(TextUtil.parse("<dark_gray>•</dark_gray> <gold>" + t.getId() + "</gold> » " + t.getDisplayName() +
                            " <gray>(" + width + "x" + length + " blocks | " + instances.size() + " instances, " + active + " active)</gray>"));
                }
                return true;
            }

            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can teleport to an arena."));
                    return true;
                }
                if (args.length < 2) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /arena tp <template> [instanceIndex]");
                    return true;
                }
                if (ArenaManager.isInternalTemplateId(args[1])) {
                    TextUtil.sendPrefixed(player, "<red>The practice drill arena is internal and cannot be teleported to.");
                    return true;
                }
                ArenaTemplate template = plugin.getArenaManager().getTemplate(args[1]);
                if (template == null) {
                    TextUtil.sendPrefixed(player, "<red>Arena template '<yellow>" + args[1] + "</yellow>' not found.");
                    return true;
                }
                List<ArenaInstance> instances = plugin.getArenaManager().getInstances(template.getId());
                if (instances.isEmpty()) {
                    TextUtil.sendPrefixed(player, "<red>No instances allocated for template '<yellow>" + args[1] + "</yellow>'.");
                    return true;
                }
                int requestedIndex = 0;
                if (args.length >= 3) {
                    try {
                        requestedIndex = Integer.parseInt(args[2]);
                        if (requestedIndex < 0) throw new NumberFormatException();
                    } catch (NumberFormatException e) {
                        TextUtil.sendPrefixed(player, "<red>Instance index must be a non-negative integer.");
                        return true;
                    }
                }
                final int instanceIndex = requestedIndex;
                ArenaInstance targetInstance = instances.stream()
                        .filter(i -> i.getInstanceIndex() == instanceIndex)
                        .findFirst()
                        .orElse(null);
                if (targetInstance == null) {
                    TextUtil.sendPrefixed(player, "<red>No instance <yellow>#" + instanceIndex + "</yellow> exists for '"
                            + template.getId() + "'. Available: "
                            + instances.stream().map(i -> "#" + i.getInstanceIndex()).toList());
                    return true;
                }
                Location loc = targetInstance.getSpectatorSpawn();
                player.teleportAsync(loc).thenAccept(success -> {
                    if (success) {
                        TextUtil.sendPrefixed(player, "<green>Teleported to instance <yellow>#" + targetInstance.getInstanceIndex()
                                + "</yellow> of <gold>" + template.getDisplayName() + "</gold>.");
                    } else {
                        TextUtil.sendPrefixed(player, "<red>Failed to teleport to arena world.");
                    }
                });
                return true;
            }

            case "setspawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can set spawn points."));
                    return true;
                }
                if (args.length < 3) {
                    TextUtil.sendPrefixed(player, "<red>Usage: /arena setspawn <template> <a|b|c|d|spec|ffa>");
                    return true;
                }
                String templateId = args[1].toLowerCase();
                if (ArenaManager.isInternalTemplateId(templateId)) {
                    TextUtil.sendPrefixed(player, "<red>The practice drill arena is internal and cannot be edited.");
                    return true;
                }
                ArenaTemplate template = plugin.getArenaManager().getTemplate(templateId);
                if (template == null) {
                    TextUtil.sendPrefixed(player, "<red>Arena template '<yellow>" + args[1] + "</yellow>' not found.");
                    return true;
                }

                String spawnType = args[2].toLowerCase();
                Location playerLoc = player.getLocation();

                boolean updated = switch (spawnType) {
                    case "a", "spawna", "spawn-a" -> plugin.getArenaManager().setSpawnA(templateId, playerLoc);
                    case "b", "spawnb", "spawn-b" -> plugin.getArenaManager().setSpawnB(templateId, playerLoc);
                    case "c", "spawnc", "spawn-c", "team3" -> plugin.getArenaManager().setSpawnC(templateId, playerLoc);
                    case "d", "spawnd", "spawn-d", "team4" -> plugin.getArenaManager().setSpawnD(templateId, playerLoc);
                    case "spec", "spectator" -> plugin.getArenaManager().setSpectatorSpawn(templateId, playerLoc);
                    case "ffa", "center" -> plugin.getArenaManager().setFfaSpawn(templateId, playerLoc);
                    default -> {
                        TextUtil.sendPrefixed(player, "<red>Invalid spawn type. Must be: a, b, c, d, spec, or ffa.");
                        yield false;
                    }
                };

                if (updated) {
                    ArenaTemplate updatedTemplate = plugin.getArenaManager().getTemplate(templateId);
                    ArenaTemplate.SpawnPoint sp = switch (spawnType) {
                        case "b", "spawnb", "spawn-b" -> updatedTemplate.getRelativeSpawnB();
                        case "c", "spawnc", "spawn-c", "team3" -> updatedTemplate.getRelativeSpawnC();
                        case "d", "spawnd", "spawn-d", "team4" -> updatedTemplate.getRelativeSpawnD();
                        case "spec", "spectator" -> updatedTemplate.getRelativeSpectatorSpawn();
                        case "ffa", "center" -> updatedTemplate.getRelativeFfaSpawn();
                        default -> updatedTemplate.getRelativeSpawnA();
                    };
                    String coords = (sp != null) ? String.format("%.1f, %.1f, %.1f", sp.x(), sp.y(), sp.z()) : "saved";
                    TextUtil.sendPrefixed(player, "<green>Successfully updated spawn <gold>" + spawnType + "</gold> for arena <yellow>" + template.getDisplayName() + "</yellow> at relative (" + coords + "). Changes are live!");
                } else {
                    TextUtil.sendPrefixed(player, "<red>Failed to update spawn point.");
                }
                return true;
            }

            case "reload" -> {
                plugin.getArenaManager().reloadTemplates();
                sender.sendMessage(TextUtil.parse("<green>Arena templates and instances reloaded successfully from arenas.yml!"));
                return true;
            }

            case "rebuild", "regenerate" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /arena rebuild <template|all>"));
                    sender.sendMessage(TextUtil.parse("<gray>Clears and re-pastes the arena cell(s) — use this to remove "
                            + "leftover bedrock/old platform blocks under an imported map.</gray>"));
                    return true;
                }
                String target = args[1].toLowerCase();
                if (target.equals("all") || target.equals("*")) {
                    int count = plugin.getArenaManager().rebuildArena(null);
                    sender.sendMessage(TextUtil.parse("<green>Rebuilt <gold>" + count
                            + "</gold> arena instance(s) across all templates.</green>"));
                    return true;
                }
                if (ArenaManager.isInternalTemplateId(target)) {
                    sender.sendMessage(TextUtil.parse("<red>The practice drill arena is managed automatically and cannot be rebuilt manually."));
                    return true;
                }
                if (plugin.getArenaManager().getTemplate(target) == null) {
                    sender.sendMessage(TextUtil.parse("<red>Arena template '<yellow>" + args[1] + "</yellow>' not found."));
                    return true;
                }
                int count = plugin.getArenaManager().rebuildArena(target);
                sender.sendMessage(TextUtil.parse("<green>Rebuilt <gold>" + count
                        + "</gold> instance(s) for arena <yellow>" + target + "</yellow>.</green>"));
                return true;
            }

            case "toggle" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /arena toggle <template>"));
                    return true;
                }
                String templateId = args[1].toLowerCase();
                ArenaTemplate template = plugin.getArenaManager().getTemplate(templateId);
                if (template == null) {
                    sender.sendMessage(TextUtil.parse("<red>Arena template '<yellow>" + args[1] + "</yellow>' not found."));
                    return true;
                }
                boolean newState = plugin.getArenaManager().toggleArenaEnabled(templateId);
                sender.sendMessage(TextUtil.parse(newState
                        ? "<green>Arena <gold>" + template.getDisplayName() + "</gold> (<yellow>" + templateId + "</yellow>) is now <bold>ENABLED</bold>."
                        : "<yellow>Arena <gold>" + template.getDisplayName() + "</gold> (<yellow>" + templateId + "</yellow>) is now in <bold>MAINTENANCE (DISABLED)</bold>."));
                return true;
            }

            case "seticon" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /arena seticon <template> [material]"));
                    return true;
                }
                String templateId = args[1].toLowerCase();
                if (ArenaManager.isInternalTemplateId(templateId)) {
                    sender.sendMessage(TextUtil.parse("<red>The practice drill arena is internal and cannot be edited."));
                    return true;
                }
                ArenaTemplate template = plugin.getArenaManager().getTemplate(templateId);
                if (template == null) {
                    sender.sendMessage(TextUtil.parse("<red>Arena template '<yellow>" + args[1] + "</yellow>' not found."));
                    return true;
                }

                org.bukkit.Material mat = null;
                if (args.length >= 3) {
                    mat = org.bukkit.Material.matchMaterial(args[2].toUpperCase());
                    if (mat == null) {
                        sender.sendMessage(TextUtil.parse("<red>Invalid material: " + args[2]));
                        return true;
                    }
                } else if (sender instanceof Player player) {
                    ItemStack hand = player.getInventory().getItemInMainHand();
                    if (hand.getType() != org.bukkit.Material.AIR) {
                        mat = hand.getType();
                    } else {
                        sender.sendMessage(TextUtil.parse("<red>Please hold an item in your hand or specify a material: /arena seticon " + templateId + " <material>"));
                        return true;
                    }
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Console must specify a material name: /arena seticon " + templateId + " <material>"));
                    return true;
                }

                plugin.getArenaManager().setArenaIcon(templateId, mat.name());
                sender.sendMessage(TextUtil.parse("<green>Set map icon for arena <gold>" + template.getDisplayName() + "</gold> to <yellow>" + mat.name() + "</yellow>!"));
                return true;
            }

            case "delete", "remove" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /arena delete <template>"));
                    return true;
                }
                String templateId = args[1].toLowerCase();
                if (ArenaManager.isInternalTemplateId(templateId)) {
                    sender.sendMessage(TextUtil.parse("<red>The practice drill arena is internal and cannot be deleted."));
                    return true;
                }
                ArenaTemplate template = plugin.getArenaManager().getTemplate(templateId);
                if (template == null) {
                    sender.sendMessage(TextUtil.parse("<red>Arena template '<yellow>" + args[1] + "</yellow>' not found."));
                    return true;
                }
                if (plugin.getArenaManager().deleteArena(templateId)) {
                    sender.sendMessage(TextUtil.parse("<green>Deleted arena <gold>" + template.getDisplayName()
                            + "</gold> (<yellow>" + templateId + "</yellow>)."));
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Could not delete arena '<yellow>" + templateId + "</yellow>'."));
                }
                return true;
            }

            default -> {
                sender.sendMessage(TextUtil.parse("<red>Unknown subcommand. Use /arena for help."));
                return true;
            }
        }
    }

    /**
     * Applies a sensible default map icon and, when none was chosen, actively asks the creator
     * to specify one. A held item is used automatically; otherwise a clickable prompt points at
     * the in-game icon editor.
     */
    private void applyDefaultArenaIcon(@NotNull CommandSender sender, @NotNull String arenaId) {
        if (sender instanceof Player player) {
            ItemStack hand = player.getInventory() != null ? player.getInventory().getItemInMainHand() : null;
            if (hand != null && !hand.getType().isAir()) {
                plugin.getArenaManager().setArenaIcon(arenaId, hand.getType().name());
                TextUtil.sendPrefixed(player, "<green>Map icon set from your held item: <aqua>"
                        + hand.getType().name() + "</aqua>.</green>");
                return;
            }
            TextUtil.sendPrefixed(player, "<yellow>No map icon chosen yet — hold the item you want and "
                    + "<click:run_command:'/arena seticon " + arenaId + "'><gold><u>click here</u></gold></click>"
                    + " to use it, or set it visually in <gold>/axel editor</gold>.</yellow>");
            return;
        }
        TextUtil.sendPrefixed(sender, "<yellow>No map icon chosen. Set one with "
                + "<gold>/arena seticon " + arenaId + " <material></gold>.</yellow>");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender,
                                                @NotNull Command command,
                                                @NotNull String label,
                                                @NotNull String[] args) {
        if (!sender.hasPermission("axolotlpvp.arena.admin")) {
            return Collections.emptyList();
        }

        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            completions.add("list");
            completions.add("create");
            completions.add("wizard");
            completions.add("wand");
            completions.add("import");
            completions.add("tp");
            completions.add("setspawn");
            completions.add("toggle");
            completions.add("delete");
            completions.add("seticon");
            completions.add("reload");
            completions.add("rebuild");
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("tp") || args[0].equalsIgnoreCase("setspawn") || args[0].equalsIgnoreCase("toggle") || args[0].equalsIgnoreCase("seticon") || args[0].equalsIgnoreCase("delete") || args[0].equalsIgnoreCase("remove"))) {
            for (ArenaTemplate t : plugin.getArenaManager().getAllTemplates()) {
                completions.add(t.getId());
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("rebuild")) {
            completions.add("all");
            for (ArenaTemplate t : plugin.getArenaManager().getAllTemplates()) {
                completions.add(t.getId());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("seticon")) {
            for (Material m : Material.values()) {
                if (m.isItem() && !m.isAir()) completions.add(m.name().toLowerCase());
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("import")) {
            completions.addAll(plugin.getArenaManager().getAvailableSchematicFiles());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("import")) {
            String guess = args[1].replace(".schem", "").replace(".schematic", "").toLowerCase();
            completions.add(guess);
        } else if (args.length == 3 && args[0].equalsIgnoreCase("tp")) {
            for (ArenaInstance instance : plugin.getArenaManager().getInstances(args[1])) {
                completions.add(String.valueOf(instance.getInstanceIndex()));
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("setspawn")) {
            completions.add("a");
            completions.add("b");
            completions.add("c");
            completions.add("d");
            completions.add("spec");
            completions.add("ffa");
        }
        return completions;
    }
}
