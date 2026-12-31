package com.axolotlpvp.ui.gui.admin;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaBounds;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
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
 * Admin schematic import browser.
 *
 * <p>Lists every {@code .schem}/{@code .schematic} file found in the AxolotlPvP maps and
 * schematics folders, with per-file import, info, reload, and delete actions. Importing
 * prompts for a display name in chat, creates the arena, then opens the arena detail
 * editor so the admin can configure spawns and features.</p>
 */
public class ArenaImportGUI implements Listener {

    public static final class ImportListHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    public static final class ImportDetailHolder implements InventoryHolder {
        private final String fileName;
        private Inventory inventory;

        public ImportDetailHolder(@NotNull String fileName) {
            this.fileName = fileName;
        }

        public String getFileName() {
            return fileName;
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
    private final NamespacedKey fileKey;
    private final Map<UUID, String> pendingImports = new ConcurrentHashMap<>();

    public ArenaImportGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.fileKey = new NamespacedKey(plugin, "arena_import_file");
    }

    public boolean hasPendingImport(@NotNull Player player) {
        return pendingImports.containsKey(player.getUniqueId());
    }

    public void cancelPending(@NotNull Player player) {
        pendingImports.remove(player.getUniqueId());
    }

    // ---------------------------------------------------------------------
    // File list
    // ---------------------------------------------------------------------

    public void open(@NotNull Player player) {
        if (!player.hasPermission("axolotlpvp.arena.admin")) {
            TextUtil.sendPrefixed(player, "<red>You lack permissions to import arenas.");
            return;
        }
        if (Bukkit.getServer() == null) return;

        List<String> files = plugin.getArenaManager().getAvailableSchematicFiles();
        ImportListHolder holder = new ImportListHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.parse("<dark_gray>Arena Import » Schematics"));
        holder.setInventory(inv);
        fill(inv, 54);

        int slot = 0;
        for (String fileName : files) {
            if (slot >= 45) break;
            File file = plugin.getArenaManager().getSchematicFile(fileName);
            if (file == null) continue;
            inv.setItem(slot++, fileItem(fileName, file));
        }

        if (files.isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER);
            ItemMeta meta = empty.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse("<red><bold>No schematics found</bold></red>"));
                meta.lore(List.of(
                        TextUtil.parse("<gray>Put a <white>.schem</white> or <white>.schematic</white> file into:</gray>"),
                        TextUtil.parse("<yellow>plugins/AxolotlPvP/maps/</yellow>"),
                        TextUtil.parse("<gray>or</gray>"),
                        TextUtil.parse("<yellow>plugins/AxolotlPvP/schematics/</yellow>"),
                        Component.empty(),
                        TextUtil.parse("<gray>Then click <yellow>Reload Files</yellow>.</gray>")));
                empty.setItemMeta(meta);
            }
            inv.setItem(22, empty);
        }

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(TextUtil.parse("<yellow>« Back to Arena List</yellow>"));
            back.setItemMeta(backMeta);
        }
        inv.setItem(45, back);

        ItemStack reload = new ItemStack(Material.REDSTONE);
        ItemMeta reloadMeta = reload.getItemMeta();
        if (reloadMeta != null) {
            reloadMeta.displayName(TextUtil.parse("<green><bold>Reload Files</bold></green>"));
            reloadMeta.lore(List.of(
                    TextUtil.parse("<gray>Re-scans the maps and schematics folders.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to reload</yellow>")));
            reload.setItemMeta(reloadMeta);
        }
        inv.setItem(49, reload);

        ItemStack help = new ItemStack(Material.BOOK);
        ItemMeta helpMeta = help.getItemMeta();
        if (helpMeta != null) {
            helpMeta.displayName(TextUtil.parse("<aqua><bold>How Importing Works</bold></aqua>"));
            helpMeta.lore(List.of(
                    TextUtil.parse("<gray>1. Choose a schematic.</gray>"),
                    TextUtil.parse("<gray>2. Click <green>Import Arena</green>.</gray>"),
                    TextUtil.parse("<gray>3. Type the display name in chat.</gray>"),
                    TextUtil.parse("<gray>4. Configure spawns & features in the editor.</gray>")));
            help.setItemMeta(helpMeta);
        }
        inv.setItem(53, help);

        player.openInventory(inv);
        playClick(player);
    }

    private ItemStack fileItem(@NotNull String fileName, @NotNull File file) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<yellow><bold>" + fileName + "</bold></yellow>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Folder: <white>" + folderOf(file) + "</white>"));
            lore.add(TextUtil.parse("<gray>Size: <white>" + sizeOf(file) + "</white>"));

            ArenaBounds bounds = com.axolotlpvp.integration.worldedit.WorldEditHook.getSchematicBounds(file);
            if (bounds != null) {
                int width = bounds.getMaxX() - bounds.getMinX() + 1;
                int length = bounds.getMaxZ() - bounds.getMinZ() + 1;
                lore.add(TextUtil.parse("<gray>Dimensions: <white>" + width + " x " + length + "</white>"));
                lore.add(TextUtil.parse("<gray>Height: <white>" + (bounds.getMaxY() - bounds.getMinY()) + "</white>"));
            } else {
                lore.add(TextUtil.parse("<gray>Dimensions: <red>could not read</red>"));
            }

            List<String> usedBy = arenasUsing(fileName);
            if (usedBy.isEmpty()) {
                lore.add(TextUtil.parse("<gray>Used by: <green>no arena yet</green>"));
            } else {
                lore.add(TextUtil.parse("<gray>Used by: <aqua>" + String.join(", ", usedBy) + "</aqua>"));
            }

            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>LEFT-CLICK</bold></green> <white>» Open import actions</white>"));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(fileKey, PersistentDataType.STRING, fileName);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ---------------------------------------------------------------------
    // File detail
    // ---------------------------------------------------------------------

    public void openDetail(@NotNull Player player, @NotNull String fileName) {
        File file = plugin.getArenaManager().getSchematicFile(fileName);
        if (file == null || !file.exists()) {
            TextUtil.sendPrefixed(player, "<red>That schematic file no longer exists.");
            open(player);
            return;
        }

        ImportDetailHolder holder = new ImportDetailHolder(fileName);
        String title = fileName.length() > 24 ? fileName.substring(0, 24) : fileName;
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.parse("<dark_gray>Import » " + title));
        holder.setInventory(inv);
        fill(inv, 27);

        ArenaBounds bounds = com.axolotlpvp.integration.worldedit.WorldEditHook.getSchematicBounds(file);
        List<String> usedBy = arenasUsing(fileName);

        ItemStack info = new ItemStack(Material.PAPER);
        ItemMeta infoMeta = info.getItemMeta();
        if (infoMeta != null) {
            infoMeta.displayName(TextUtil.parse("<yellow><bold>" + fileName + "</bold></yellow>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Path: <white>" + file.getAbsolutePath() + "</white>"));
            lore.add(TextUtil.parse("<gray>Size: <white>" + sizeOf(file) + "</white>"));
            if (bounds != null) {
                lore.add(TextUtil.parse("<gray>Width: <white>" + (bounds.getMaxX() - bounds.getMinX() + 1) + "</white>"));
                lore.add(TextUtil.parse("<gray>Length: <white>" + (bounds.getMaxZ() - bounds.getMinZ() + 1) + "</white>"));
                lore.add(TextUtil.parse("<gray>Height: <white>" + (bounds.getMaxY() - bounds.getMinY()) + "</white>"));
            } else {
                lore.add(TextUtil.parse("<red>Could not read schematic bounds.</red>"));
                lore.add(TextUtil.parse("<gray>Check that the file is a valid .schem/.schematic.</gray>"));
            }
            lore.add(TextUtil.parse("<gray>Used by: <aqua>" + (usedBy.isEmpty() ? "no arena yet" : String.join(", ", usedBy)) + "</aqua>"));
            infoMeta.lore(lore);
            info.setItemMeta(infoMeta);
        }
        inv.setItem(4, info);

        ItemStack importItem = new ItemStack(Material.EMERALD_BLOCK);
        ItemMeta importMeta = importItem.getItemMeta();
        if (importMeta != null) {
            importMeta.displayName(TextUtil.parse("<green><bold>Import as New Arena</bold></green>"));
            importMeta.lore(List.of(
                    TextUtil.parse("<gray>Creates a new arena template from this file.</gray>"),
                    TextUtil.parse("<gray>You will be asked for a display name in chat.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<green><bold>CLICK</bold></green> <white>» Begin import</white>")));
            importItem.setItemMeta(importMeta);
        }
        inv.setItem(11, importItem);

        ItemStack refresh = new ItemStack(Material.COMPASS);
        ItemMeta refreshMeta = refresh.getItemMeta();
        if (refreshMeta != null) {
            refreshMeta.displayName(TextUtil.parse("<aqua><bold>Re-read File Info</bold></aqua>"));
            refreshMeta.lore(List.of(
                    TextUtil.parse("<gray>Re-scans dimensions, size, and usage.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to refresh</yellow>")));
            refresh.setItemMeta(refreshMeta);
        }
        inv.setItem(13, refresh);

        ItemStack delete = new ItemStack(Material.BARRIER);
        ItemMeta deleteMeta = delete.getItemMeta();
        if (deleteMeta != null) {
            deleteMeta.displayName(TextUtil.parse("<red><bold>Delete Schematic File</bold></red>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Permanently deletes the file from disk.</gray>"));
            if (!usedBy.isEmpty()) {
                lore.add(TextUtil.parse("<red>In use by: " + String.join(", ", usedBy) + "</red>"));
                lore.add(TextUtil.parse("<red>Delete those arenas first.</red>"));
            } else {
                lore.add(TextUtil.parse("<dark_red>Shift-Click to confirm deletion.</dark_red>"));
            }
            deleteMeta.lore(lore);
            delete.setItemMeta(deleteMeta);
        }
        inv.setItem(15, delete);

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(TextUtil.parse("<yellow>« Back to File List</yellow>"));
            back.setItemMeta(backMeta);
        }
        inv.setItem(22, back);

        player.openInventory(inv);
        playClick(player);
    }

    // ---------------------------------------------------------------------
    // Clicks
    // ---------------------------------------------------------------------

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof ImportListHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;

            int slot = event.getRawSlot();
            if (slot == 45) {
                plugin.getAdminArenaListGUI().open(player);
                return;
            }
            if (slot == 49) {
                playClick(player);
                open(player);
                return;
            }

            ItemStack item = event.getCurrentItem();
            if (item == null || item.getType().isAir()) return;
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;
            String fileName = meta.getPersistentDataContainer().get(fileKey, PersistentDataType.STRING);
            if (fileName != null) {
                openDetail(player, fileName);
            }
            return;
        }

        if (event.getInventory().getHolder() instanceof ImportDetailHolder holder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;

            int slot = event.getRawSlot();
            String fileName = holder.getFileName();
            File file = plugin.getArenaManager().getSchematicFile(fileName);

            switch (slot) {
                case 11 -> beginImport(player, fileName, file);
                case 13 -> openDetail(player, fileName);
                case 15 -> deleteFile(player, file);
                case 22 -> open(player);
                default -> { }
            }
        }
    }

    private void beginImport(@NotNull Player player, @NotNull String fileName, @Nullable File file) {
        if (file == null || !file.exists()) {
            TextUtil.sendPrefixed(player, "<red>That schematic file no longer exists.");
            open(player);
            return;
        }
        if (!com.axolotlpvp.integration.worldedit.WorldEditHook.isAvailable()) {
            TextUtil.sendPrefixed(player, "<red>WorldEdit/FastAsyncWorldEdit is required to import schematics.");
            return;
        }

        // Only one wizard-style chat flow may be active at a time.
        plugin.getArenaWizard().cancel(player);
        pendingImports.put(player.getUniqueId(), fileName);
        player.closeInventory();

        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>Import: " + fileName + "</bold></gradient>");
        TextUtil.sendPrefixed(player, "<gray>Type the <yellow>arena display name</yellow> in chat.");
        TextUtil.sendPrefixed(player, "<dark_gray>A unique id is generated automatically. Type <red>cancel</red> to abort.</dark_gray>");
    }

    private void deleteFile(@NotNull Player player, @Nullable File file) {
        if (file == null || !file.exists()) {
            TextUtil.sendPrefixed(player, "<red>That schematic file no longer exists.");
            open(player);
            return;
        }
        List<String> usedBy = arenasUsing(file.getName());
        if (!usedBy.isEmpty()) {
            TextUtil.sendPrefixed(player, "<red>Cannot delete <gold>" + file.getName() + "</gold> — it is used by: <yellow>"
                    + String.join(", ", usedBy) + "</yellow>. Delete those arenas first.");
            playFail(player);
            return;
        }
        if (!player.isSneaking()) {
            TextUtil.sendPrefixed(player, "<yellow>Shift-Click the Barrier to confirm deleting <gold>" + file.getName() + "</gold>.");
            return;
        }
        boolean deleted = file.delete();
        if (deleted) {
            TextUtil.sendPrefixed(player, "<green>Deleted schematic <gold>" + file.getName() + "</gold>.");
            playSuccess(player);
            open(player);
        } else {
            TextUtil.sendPrefixed(player, "<red>Could not delete that file. Check file permissions.");
            playFail(player);
        }
    }

    // ---------------------------------------------------------------------
    // Chat name prompt
    // ---------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String fileName = pendingImports.get(player.getUniqueId());
        if (fileName == null) return;

        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (message.startsWith("/")) return;

        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> finishImport(player, fileName, message));
    }

    private void finishImport(@NotNull Player player, @NotNull String fileName, @NotNull String input) {
        if (!pendingImports.containsKey(player.getUniqueId())) return;

        if (input.equalsIgnoreCase("cancel") || input.equalsIgnoreCase("stop")) {
            pendingImports.remove(player.getUniqueId());
            TextUtil.sendPrefixed(player, "<yellow>Arena import cancelled.");
            return;
        }

        String displayName = input.trim();
        if (displayName.length() < 2) {
            TextUtil.sendPrefixed(player, "<red>Please type a longer name (at least 2 characters).");
            return;
        }
        if (displayName.length() > 48) {
            displayName = displayName.substring(0, 48);
        }

        File file = plugin.getArenaManager().getSchematicFile(fileName);
        if (file == null || !file.exists()) {
            pendingImports.remove(player.getUniqueId());
            TextUtil.sendPrefixed(player, "<red>That schematic file no longer exists. Import cancelled.");
            return;
        }

        String id = uniqueId(displayName);
        ArenaTemplate created = plugin.getArenaManager().importSchematic(file, id, displayName);
        if (created == null) {
            TextUtil.sendPrefixed(player, "<red>Import failed. The arena id <yellow>" + id + "</yellow> may already exist.");
            playFail(player);
            return;
        }

        pendingImports.remove(player.getUniqueId());
        playSuccess(player);
        TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>ARENA IMPORTED!</bold></gradient>");
        TextUtil.sendPrefixed(player, "<gray>Arena: <gold>" + displayName + "</gold> <dark_gray>(id: " + id + ")</dark_gray>");
        TextUtil.sendPrefixed(player, "<gray>Now configure the spawns and feature toggles in the editor.");
        plugin.getArenaDetailEditorGUI().open(player, id);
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

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingImports.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof ImportListHolder
                || event.getInventory().getHolder() instanceof ImportDetailHolder) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private @NotNull List<String> arenasUsing(@NotNull String fileName) {
        List<String> ids = new ArrayList<>();
        for (ArenaTemplate template : plugin.getArenaManager().getAllTemplates()) {
            if (template.getSchematicFile() != null
                    && template.getSchematicFile().equalsIgnoreCase(fileName)) {
                ids.add(template.getId());
            }
        }
        return ids;
    }

    private @NotNull String folderOf(@NotNull File file) {
        String path = file.getAbsolutePath();
        if (path.contains(File.separator + "schematics" + File.separator)) {
            return "schematics/";
        }
        return "maps/";
    }

    private @NotNull String sizeOf(@NotNull File file) {
        long bytes = file.length();
        if (bytes >= 1024 * 1024) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.1f KB", Math.max(0.1, bytes / 1024.0));
    }

    private void fill(@NotNull Inventory inv, int size) {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            filler.setItemMeta(meta);
        }
        for (int i = 0; i < size; i++) {
            inv.setItem(i, filler);
        }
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

    private void playFail(@NotNull Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
    }
}
