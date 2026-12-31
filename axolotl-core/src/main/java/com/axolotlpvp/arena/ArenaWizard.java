package com.axolotlpvp.arena;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.integration.worldedit.WorldEditHook;
import com.axolotlpvp.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fully guided, in-game arena creation wizard.
 *
 * <p>Flow: area selection (wand corners, WorldEdit selection, or typed coordinates) →
 * Team 1 spawn → Team 2 spawn → Team 3 spawn → Team 4 spawn → spectator spawn →
 * arena name → arena detail editor for final features.</p>
 *
 * <p>The wizard intentionally supports two input styles at every step: stand still and
 * type {@code here}, or type explicit relative/world coordinates. Shift-right-clicking the
 * provided wand also captures the current step.</p>
 */
public class ArenaWizard implements Listener {

    private enum Step {
        AREA,
        TEAM_1,
        TEAM_2,
        TEAM_3,
        TEAM_4,
        SPECTATOR,
        NAME
    }

    /**
     * Resolved area for the wizard's first step. Explicit wand corners always win over
     * a WorldEdit selection because they are the most recent, deliberate input and a
     * stale selection can otherwise silently override the blocks the admin clicked.
     */
    record AreaSelection(@NotNull Location min, @NotNull Location max, boolean fromWand) {
    }

    @Nullable
    static AreaSelection resolveAreaSelection(@Nullable ArenaBounds worldEditBounds,
                                              @Nullable Location pos1,
                                              @Nullable Location pos2,
                                              @NotNull org.bukkit.World fallbackWorld) {
        if (pos1 != null && pos2 != null) {
            return new AreaSelection(pos1, pos2, true);
        }
        if (worldEditBounds != null) {
            Location min = new Location(fallbackWorld, worldEditBounds.getMinX(), worldEditBounds.getMinY(), worldEditBounds.getMinZ());
            Location max = new Location(fallbackWorld, worldEditBounds.getMaxX(), worldEditBounds.getMaxY(), worldEditBounds.getMaxZ());
            return new AreaSelection(min, max, false);
        }
        return null;
    }

    private static final class Session {
        private Step step = Step.AREA;
        private Location pos1;
        private Location pos2;
        private ArenaBounds relativeBounds;
        private Location selectionCenter;
        private ArenaTemplate.SpawnPoint team1;
        private ArenaTemplate.SpawnPoint team2;
        private ArenaTemplate.SpawnPoint team3;
        private ArenaTemplate.SpawnPoint team4;
        private ArenaTemplate.SpawnPoint spectator;
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey wandKey;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    public ArenaWizard(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.wandKey = new NamespacedKey(plugin, "arena_wizard_wand");
    }

    public boolean isActive(@NotNull Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    public void start(@NotNull Player player) {
        if (!player.hasPermission("axolotlpvp.arena.admin")) {
            TextUtil.sendPrefixed(player, "<red>You lack permission to create arenas.");
            return;
        }
        // Only one wizard-style chat flow may be active at a time.
        if (plugin.getArenaImportGUI() != null && plugin.getArenaImportGUI().hasPendingImport(player)) {
            plugin.getArenaImportGUI().cancelPending(player);
            TextUtil.sendPrefixed(player, "<yellow>Previous arena import cancelled.");
        }
        Session session = new Session();
        sessions.put(player.getUniqueId(), session);
        giveWand(player);
        sendHeader(player);
        prompt(player, session);
    }

    public void cancel(@NotNull Player player) {
        if (sessions.remove(player.getUniqueId()) != null) {
            TextUtil.sendPrefixed(player, "<yellow>Arena creation cancelled. Nothing was saved.");
        }
    }

    public void giveWand(@NotNull Player player) {
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Arena Creation Wand</bold></gradient>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Left-Click a block: <white>corner 1</white>"),
                    TextUtil.parse("<gray>Right-Click a block: <white>corner 2</white>"),
                    TextUtil.parse("<gold>Shift-Right-Click:</gold> <white>capture current spawn step</white>"),
                    TextUtil.parse("<gray>Then type <yellow>confirm</yellow> in chat."),
                    TextUtil.parse("<dark_gray>Type <red>cancel</red> anytime to abort.")));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        player.getInventory().addItem(wand);
    }

    private boolean isWand(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onWandInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.get(player.getUniqueId());
        if (session == null) return;
        if (!isWand(event.getItem())) return;

        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedBlock() == null) return;
        Location clicked = event.getClickedBlock().getLocation().add(0.5, 0, 0.5);

        if (player.isSneaking() && action == Action.RIGHT_CLICK_BLOCK) {
            if (session.step == Step.AREA) {
                TextUtil.sendPrefixed(player, "<yellow>Select the area first, then shift-right-click for team spawns.");
                return;
            }
            captureSpawn(player, session, player.getLocation());
            return;
        }

        if (action == Action.LEFT_CLICK_BLOCK) {
            session.pos1 = clicked;
            TextUtil.sendPrefixed(player, "<green>Corner 1 set: <white>"
                    + clicked.getBlockX() + ", " + clicked.getBlockY() + ", " + clicked.getBlockZ() + "</white>");
        } else {
            session.pos2 = clicked;
            TextUtil.sendPrefixed(player, "<green>Corner 2 set: <white>"
                    + clicked.getBlockX() + ", " + clicked.getBlockY() + ", " + clicked.getBlockZ() + "</white>");
        }

        if (session.pos1 != null && session.pos2 != null) {
            TextUtil.sendPrefixed(player, "<aqua>Both corners set. Type <yellow>confirm</yellow> to use this area, "
                    + "or keep clicking to adjust.");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Session session = sessions.get(player.getUniqueId());
        if (session == null) return;

        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (message.startsWith("/")) return;

        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> handleInput(player, session, message));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessions.remove(event.getPlayer().getUniqueId());
    }

    private void handleInput(@NotNull Player player, @NotNull Session session, @NotNull String input) {
        // The session may have been cancelled while the chat event was being scheduled.
        if (sessions.get(player.getUniqueId()) != session) return;

        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.equals("cancel") || lower.equals("stop") || lower.equals("exit")) {
            cancel(player);
            return;
        }

        if (session.step == Step.AREA) {
            handleAreaInput(player, session, input, lower);
            return;
        }

        if (session.step == Step.NAME) {
            handleNameInput(player, session, input);
            return;
        }

        // Spawn steps
        if (lower.equals("here") || lower.equals("set") || lower.equals("confirm") || lower.equals("yes")) {
            captureSpawn(player, session, player.getLocation());
            return;
        }
        if (lower.equals("skip")) {
            captureSpawn(player, session, spawnFallback(session));
            return;
        }
        double[] coords = parseDoubles(input);
        if (coords != null && coords.length == 3) {
            Location location = new Location(player.getWorld(), coords[0], coords[1], coords[2],
                    player.getLocation().getYaw(), player.getLocation().getPitch());
            captureSpawn(player, session, location);
            return;
        }
        TextUtil.sendPrefixed(player, "<red>Type <yellow>here</yellow> to use your location, "
                + "<yellow>x y z</yellow> for explicit coordinates, <yellow>skip</yellow> for the centre, "
                + "or <yellow>cancel</yellow>.");
    }

    private void handleAreaInput(@NotNull Player player, @NotNull Session session, @NotNull String input, @NotNull String lower) {
        if (lower.equals("here") || lower.equals("skip")) {
            // A tiny 21x21 default platform centred on the player.
            Location base = player.getLocation();
            applySelection(player, session, base.clone().add(-10, -1, -10), base.clone().add(10, 14, 10));
            return;
        }
        if (lower.equals("confirm") || lower.equals("use") || lower.equals("selection")) {
            ArenaBounds we = WorldEditHook.getPlayerSelectionBounds(player);
            AreaSelection selection = resolveAreaSelection(we, session.pos1, session.pos2, player.getWorld());
            if (selection != null) {
                applySelection(player, session, selection.min(), selection.max());
                return;
            }
            TextUtil.sendPrefixed(player, "<red>No WorldEdit selection or wand corners found. "
                    + "Use the wand (both corners) or type <yellow>x1 y1 z1 x2 y2 z2</yellow>.");
            return;
        }
        double[] coords = parseDoubles(input);
        if (coords != null && coords.length == 6) {
            Location min = new Location(player.getWorld(), coords[0], coords[1], coords[2]);
            Location max = new Location(player.getWorld(), coords[3], coords[4], coords[5]);
            applySelection(player, session, min, max);
            return;
        }
        TextUtil.sendPrefixed(player, "<red>Unrecognised area input. Type <yellow>confirm</yellow> to use your "
                + "WorldEdit/wand selection, or <yellow>x1 y1 z1 x2 y2 z2</yellow>, or <yellow>here</yellow> for a small default platform.");
    }

    private void applySelection(@NotNull Player player, @NotNull Session session, @NotNull Location a, @NotNull Location b) {
        int minX = Math.min(a.getBlockX(), b.getBlockX());
        int minY = Math.min(a.getBlockY(), b.getBlockY());
        int minZ = Math.min(a.getBlockZ(), b.getBlockZ());
        int maxX = Math.max(a.getBlockX(), b.getBlockX());
        int maxY = Math.max(a.getBlockY(), b.getBlockY());
        int maxZ = Math.max(a.getBlockZ(), b.getBlockZ());

        if (maxX - minX < 5 || maxZ - minZ < 5) {
            TextUtil.sendPrefixed(player, "<red>The selected area is too small. Choose at least a 6x6 region.");
            return;
        }

        int centerX = (minX + maxX) / 2;
        int centerZ = (minZ + maxZ) / 2;
        int height = Math.max(25, maxY - minY);

        // Remember the exact selected cuboid so the blocks can be copied verbatim
        // into the arena world when the wizard finishes.
        session.pos1 = new Location(player.getWorld(), minX, minY, minZ);
        session.pos2 = new Location(player.getWorld(), maxX, maxY, maxZ);

        session.relativeBounds = new ArenaBounds(minX - centerX, 0, minZ - centerZ,
                maxX - centerX, height, maxZ - centerZ);
        session.selectionCenter = new Location(a.getWorld(), centerX, minY, centerZ);
        session.step = Step.TEAM_1;

        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>AREA CAPTURED!</bold></gradient> "
                + "<white>" + (maxX - minX + 1) + " x " + (maxZ - minZ + 1) + "</white> blocks, "
                + "height <white>" + height + "</white>.");
        playClick(player);
        prompt(player, session);
    }

    private void captureSpawn(@NotNull Player player, @NotNull Session session, @NotNull Location location) {
        if (session.selectionCenter == null) {
            TextUtil.sendPrefixed(player, "<red>Select the arena area first.");
            return;
        }
        ArenaTemplate.SpawnPoint spawn = toRelative(session, location);

        switch (session.step) {
            case TEAM_1 -> {
                session.team1 = spawn;
                session.step = Step.TEAM_2;
                TextUtil.sendPrefixed(player, "<green>Team 1 spawn saved.");
            }
            case TEAM_2 -> {
                session.team2 = spawn;
                session.step = Step.TEAM_3;
                TextUtil.sendPrefixed(player, "<green>Team 2 spawn saved.");
            }
            case TEAM_3 -> {
                session.team3 = spawn;
                session.step = Step.TEAM_4;
                TextUtil.sendPrefixed(player, "<green>Team 3 spawn saved.");
            }
            case TEAM_4 -> {
                session.team4 = spawn;
                session.step = Step.SPECTATOR;
                TextUtil.sendPrefixed(player, "<green>Team 4 spawn saved.");
            }
            case SPECTATOR -> {
                session.spectator = spawn;
                session.step = Step.NAME;
                TextUtil.sendPrefixed(player, "<green>Spectator spawn saved.");
            }
            default -> {
                TextUtil.sendPrefixed(player, "<yellow>This step does not accept a spawn.");
                return;
            }
        }
        playClick(player);
        prompt(player, session);
    }

    private void handleNameInput(@NotNull Player player, @NotNull Session session, @NotNull String name) {
        String displayName = name.trim();
        if (displayName.length() < 2) {
            TextUtil.sendPrefixed(player, "<red>Please type a longer arena name (at least 2 characters).");
            return;
        }
        if (displayName.length() > 48) {
            displayName = displayName.substring(0, 48);
        }

        String id = uniqueId(displayName);

        if (session.relativeBounds == null || session.pos1 == null || session.pos2 == null
                || session.pos1.getWorld() == null) {
            TextUtil.sendPrefixed(player, "<red>Your arena selection is missing. Type <yellow>cancel</yellow> and start again.");
            return;
        }

        // Copy the actual selected blocks into a schematic. Without this the new
        // arena would only ever show the generated fallback platform.
        File schematic = new File(plugin.getArenaManager().getSchematicsFolder(), id + ".schem");
        boolean copied = com.axolotlpvp.integration.worldedit.WorldEditHook.saveRegionAsSchematic(
                session.pos1.getWorld(),
                session.pos1.getBlockX(), session.pos1.getBlockY(), session.pos1.getBlockZ(),
                session.pos2.getBlockX(), session.pos2.getBlockY(), session.pos2.getBlockZ(),
                schematic);
        if (!copied) {
            TextUtil.sendPrefixed(player, "<red>Could not copy the selected blocks. "
                    + "Make sure WorldEdit or FastAsyncWorldEdit is installed, then try again.");
            return;
        }
        TextUtil.sendPrefixed(player, "<gray>Saved <white>" + (session.pos2.getBlockX() - session.pos1.getBlockX() + 1)
                + "x" + (session.pos2.getBlockZ() - session.pos1.getBlockZ() + 1)
                + "</white> arena blocks to <white>" + schematic.getName() + "</white>.");

        boolean created = plugin.getArenaManager().createTemplate(
                id, displayName, session.relativeBounds,
                session.team1, session.team2, session.team3, session.team4, session.spectator,
                false, false, true, false, true, true, schematic.getName()
        );

        if (!created) {
            // Do not leave an orphaned schematic behind.
            //noinspection ResultOfMethodCallIgnored
            schematic.delete();
            TextUtil.sendPrefixed(player, "<red>Could not create the arena. Please try a different name.");
            return;
        }

        sessions.remove(player.getUniqueId());
        playSuccess(player);

        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>ARENA CREATED!</bold></gradient>");
        TextUtil.sendPrefixed(player, "<gray>Arena: <gold>" + displayName + "</gold> <dark_gray>(id: " + id + ")</dark_gray>");
        TextUtil.sendPrefixed(player, "<gray>Opening the arena details screen so you can enable building, hunger, mobs, regeneration and more.");
        TextUtil.sendPrefixed(player, "<gray>Tip: use <yellow>/arena tp " + id + "</yellow> to inspect it, and "
                + "<yellow>/arena setspawn " + id + " <a|b|c|d|spec></yellow> to fine-tune spawns.");
        plugin.getArenaDetailEditorGUI().open(player, id);
    }

    private @NotNull ArenaTemplate.SpawnPoint toRelative(@NotNull Session session, @NotNull Location location) {
        Location center = session.selectionCenter;
        return new ArenaTemplate.SpawnPoint(
                location.getX() - center.getX(),
                location.getY() - center.getY(),
                location.getZ() - center.getZ(),
                location.getYaw(),
                location.getPitch());
    }

    private @NotNull Location spawnFallback(@NotNull Session session) {
        Location center = session.selectionCenter.clone();
        center.add(0, 1, 0);
        return center;
    }

    private @NotNull String uniqueId(@NotNull String displayName) {
        String base = displayName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
        if (base.isBlank()) base = "arena";
        if (base.length() > 20) base = base.substring(0, 20);
        String candidate = base;
        int suffix = 2;
        while (plugin.getArenaManager().getTemplate(candidate) != null) {
            candidate = base + suffix++;
        }
        return candidate;
    }

    private void prompt(@NotNull Player player, @NotNull Session session) {
        switch (session.step) {
            case AREA -> {
                TextUtil.sendPrefixed(player, "<yellow><bold>Step 1/7 — Select the arena area</bold></yellow>");
                TextUtil.sendPrefixed(player, "<gray>• Use the blaze-rod wand: <white>left-click</white> one corner, <white>right-click</white> the other.");
                TextUtil.sendPrefixed(player, "<gray>• Or use your WorldEdit selection.");
                TextUtil.sendPrefixed(player, "<gray>• Or type <yellow>x1 y1 z1 x2 y2 z2</yellow> in chat.");
                TextUtil.sendPrefixed(player, "<gray>Then type <green>confirm</green>. Type <red>cancel</red> to abort.");
            }
            case TEAM_1 -> promptSpawn(player, "Step 2/7", "Team 1 spawn", "red");
            case TEAM_2 -> promptSpawn(player, "Step 3/7", "Team 2 spawn", "blue");
            case TEAM_3 -> promptSpawn(player, "Step 4/7", "Team 3 spawn", "green");
            case TEAM_4 -> promptSpawn(player, "Step 5/7", "Team 4 spawn", "gold");
            case SPECTATOR -> promptSpawn(player, "Step 6/7", "Spectator spawn", "light_purple");
            case NAME -> {
                TextUtil.sendPrefixed(player, "<yellow><bold>Step 7/7 — Name your arena</bold></yellow>");
                TextUtil.sendPrefixed(player, "<gray>Type the display name in chat, e.g. <white>Sky Temple</white>.");
                TextUtil.sendPrefixed(player, "<gray>The arena is created right after this, then the features editor opens.");
            }
        }
    }

    private void promptSpawn(@NotNull Player player, @NotNull String step, @NotNull String label, @NotNull String colour) {
        TextUtil.sendPrefixed(player, "<yellow><bold>" + step + " — " + label + "</bold></yellow>");
        TextUtil.sendPrefixed(player, "<gray>Stand where this team should spawn, then type <green>here</green>.");
        TextUtil.sendPrefixed(player, "<gray>Or type <yellow>x y z</yellow>, or <gold>shift-right-click with the wand</gold>.");
        TextUtil.sendPrefixed(player, "<dark_gray>Type <yellow>skip</yellow> to use the arena centre.</dark_gray>");
    }

    private void sendHeader(@NotNull Player player) {
        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>╔═══ ARENA CREATION WIZARD ═══╗</bold></gradient>");
        TextUtil.sendPrefixed(player, "<gray>I will guide you through region, four team spawns, spectator spawn,");
        TextUtil.sendPrefixed(player, "<gray>naming, and the final feature toggles. Everything can be edited later.");
    }

    private void playClick(@NotNull Player player) {
        try {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
        } catch (Throwable ignored) {
        }
    }

    private void playSuccess(@NotNull Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.3f);
        } catch (Throwable ignored) {
        }
    }

    private @Nullable double[] parseDoubles(@NotNull String input) {
        String[] parts = input.trim().split("[\\s,]+");
        List<Double> values = new ArrayList<>();
        for (String part : parts) {
            try {
                values.add(Double.parseDouble(part));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        double[] result = new double[values.size()];
        for (int i = 0; i < values.size(); i++) {
            result[i] = values.get(i);
        }
        return result;
    }
}
