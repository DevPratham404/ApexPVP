package com.axolotlpvp.ui.gui.admin;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaTemplate;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.ui.gui.KitMenuLayout;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Detailed In-Game Arena Editor GUI.
 * Lets administrators configure maintenance, regeneration, teleport locations,
 * four team spawns, spectator/FFA spawns, arena rules, cloning, and deletion.
 */
public class ArenaDetailEditorGUI implements Listener {

    public enum Page {
        MAIN,
        SETTINGS,
        MODES
    }

    public static final class ArenaDetailHolder implements InventoryHolder {
        private final String arenaId;
        private final Page page;
        private final int modesPage;
        private final int modesTotalPages;
        private Inventory inventory;

        public ArenaDetailHolder(@NotNull String arenaId, @NotNull Page page) {
            this(arenaId, page, 0, 1);
        }

        public ArenaDetailHolder(@NotNull String arenaId, @NotNull Page page,
                                 int modesPage, int modesTotalPages) {
            this.arenaId = arenaId;
            this.page = page;
            this.modesPage = Math.max(0, modesPage);
            this.modesTotalPages = Math.max(1, modesTotalPages);
        }

        public String getArenaId() {
            return arenaId;
        }

        public Page getPage() {
            return page;
        }

        public int getModesPage() {
            return modesPage;
        }

        public int getModesTotalPages() {
            return modesTotalPages;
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

    public ArenaDetailEditorGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    public void open(@NotNull Player player, @NotNull String arenaId) {
        open(player, arenaId, Page.MAIN);
    }

    private void open(@NotNull Player player, @NotNull String arenaId, @NotNull Page page) {
        open(player, arenaId, page, 0);
    }

    private void open(@NotNull Player player, @NotNull String arenaId, @NotNull Page page, int requestedModesPage) {
        if (!player.hasPermission("axolotlpvp.arena.admin")) {
            TextUtil.sendPrefixed(player, "<red>You lack permissions to configure arenas.");
            return;
        }

        ArenaTemplate template = plugin.getArenaManager().getTemplate(arenaId);
        if (template == null) {
            TextUtil.sendPrefixed(player, "<red>Arena '<gold>" + arenaId + "</gold>' not found.");
            return;
        }

        if (Bukkit.getServer() == null) return;

        List<KitMenuLayout.Page> modePages = KitMenuLayout.buildPages(sortedKits());
        int modesPage = page == Page.MODES
                ? KitMenuLayout.clampPage(requestedModesPage, modePages)
                : 0;
        int modesTotalPages = page == Page.MODES ? modePages.size() : 1;
        ArenaDetailHolder holder = new ArenaDetailHolder(arenaId, page, modesPage, modesTotalPages);
        Inventory inv = switch (page) {
            case SETTINGS -> Bukkit.createInventory(holder, 27,
                    TextUtil.parse("<dark_gray>Match Settings » " + template.getDisplayName()));
            case MODES -> Bukkit.createInventory(holder, 54,
                    TextUtil.parse("<dark_gray>Allowed Game Modes » " + template.getDisplayName()));
            case MAIN -> Bukkit.createInventory(holder, 54,
                    TextUtil.parse("<dark_gray>Editor » " + template.getDisplayName()));
        };
        holder.setInventory(inv);

        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fMeta = filler.getItemMeta();
        if (fMeta != null) {
            fMeta.displayName(Component.empty());
            filler.setItemMeta(fMeta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        switch (page) {
            case SETTINGS -> {
                renderSettingsPage(player, template, inv);
                return;
            }
            case MODES -> {
                renderModesPage(player, template, inv, holder.getModesPage());
                return;
            }
            case MAIN -> { }
        }

        // Row 1: general arena settings
        inv.setItem(10, statusItem(template));

        boolean regen = template.isRegeneration();
        inv.setItem(11, simpleToggle(Material.STRUCTURE_BLOCK,
                "Arena Regeneration", regen,
                "Automatically restores the arena after a match."));

        boolean toLobby = template.isTeleportToLobby();
        inv.setItem(12, simpleToggle(Material.ENDER_PEARL,
                "Post-Match Return", toLobby,
                toLobby ? "Returns players to the lobby." : "Returns players to their join location."));

        ItemStack modesItem = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta moMeta = modesItem.getItemMeta();
        if (moMeta != null) {
            moMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FF5555><bold>Allowed Game Modes</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            String modes = describeAllowedModes(template);
            lore.add(TextUtil.parse("<gray>Active:</gray> <yellow>" + modes + "</yellow>"));
            lore.add(Component.empty());
            lore.add(TextUtil.parse("<yellow>▶ Click to manage kits with toggle buttons</yellow>"));
            moMeta.lore(lore);
            modesItem.setItemMeta(moMeta);
        }
        inv.setItem(13, modesItem);
        inv.setItem(15, matchSettingsItem(template));

        // Row 2: spawns
        inv.setItem(19, spawnItem(Material.RED_BED, "Team 1 / Spawn A", template.getRelativeSpawnA()));
        inv.setItem(20, spawnItem(Material.BLUE_BED, "Team 2 / Spawn B", template.getRelativeSpawnB()));
        inv.setItem(21, spawnItem(Material.LIME_BED, "Team 3 / Spawn C", template.getRelativeSpawnC()));
        inv.setItem(22, spawnItem(Material.ORANGE_BED, "Team 4 / Spawn D", template.getRelativeSpawnD()));
        inv.setItem(23, spawnItem(Material.ENDER_EYE, "Spectator Spawn", template.getRelativeSpectatorSpawn()));
        inv.setItem(24, spawnItem(Material.WHITE_BED, "Free-For-All (FFA) Spawn", template.getRelativeFfaSpawn()));

        // Row 3: arena rule toggles
        inv.setItem(29, ruleToggle(Material.BRICKS, "Allow Building", template.isAllowBuild(),
                "Players may place blocks during a match."));
        inv.setItem(30, ruleToggle(Material.IRON_PICKAXE, "Allow Block Breaking", template.isAllowBlockBreak(),
                "Players may break blocks during a match."));
        inv.setItem(31, ruleToggle(Material.BREAD, "Allow Hunger", template.isAllowHunger(),
                "Food depletion is active."));
        inv.setItem(32, ruleToggle(Material.ZOMBIE_SPAWN_EGG, "Allow Mob Spawning", template.isAllowMobs(),
                "Natural mob spawning is allowed."));
        inv.setItem(33, ruleToggle(Material.GOLDEN_APPLE, "Natural Regeneration", template.isNaturalRegeneration(),
                "Vanilla health regeneration is active."));
        inv.setItem(34, ruleToggle(Material.FEATHER, "Fall Damage", template.isFallDamage(),
                "Players take fall damage."));

        // Row 4: icon / clone / delete
        Material iconMat = null;
        if (template.getIconMaterial() != null) {
            iconMat = Material.matchMaterial(template.getIconMaterial());
        }
        if (iconMat == null || iconMat.isAir()) {
            iconMat = Material.FILLED_MAP;
        }
        ItemStack iconItem = new ItemStack(iconMat);
        ItemMeta icMeta = iconItem.getItemMeta();
        if (icMeta != null) {
            icMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Map Display Icon</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            String current = (template.getIconMaterial() != null) ? template.getIconMaterial() : "<italic>Default Theme Material</italic>";
            lore.add(TextUtil.parse("<gray>Current Icon: <yellow>" + current + "</yellow></gray>"));
            lore.add(Component.empty());
            lore.add(TextUtil.parse("<yellow>▶ Left-Click:</yellow> <white>Set to item held in main hand</white>"));
            lore.add(TextUtil.parse("<gold>▶ Right-Click:</gold> <white>Cycle aesthetic materials</white>"));
            lore.add(TextUtil.parse("<red>▶ Shift-Right-Click:</red> <white>Reset to Default Theme Material</white>"));
            icMeta.lore(lore);
            iconItem.setItemMeta(icMeta);
        }
        inv.setItem(38, iconItem);

        ItemStack cloneItem = new ItemStack(Material.REPEATER);
        ItemMeta clMeta = cloneItem.getItemMeta();
        if (clMeta != null) {
            clMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Clone Arena</bold></gradient>"));
            clMeta.lore(List.of(
                    TextUtil.parse("<gray>Duplicates arena configuration,</gray>"),
                    TextUtil.parse("<gray>spawns, rules, and allocates a new instance.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to clone as " + template.getId() + "_2</yellow>")));
            cloneItem.setItemMeta(clMeta);
        }
        inv.setItem(40, cloneItem);

        ItemStack delItem = new ItemStack(Material.BARRIER);
        ItemMeta dMeta = delItem.getItemMeta();
        if (dMeta != null) {
            dMeta.displayName(TextUtil.parse("<red><bold>Delete Arena</bold></red>"));
            dMeta.lore(List.of(
                    TextUtil.parse("<gray>Removes template and instances permanently.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<dark_red>▶ Shift-Click to confirm deletion</dark_red>")));
            delItem.setItemMeta(dMeta);
        }
        inv.setItem(42, delItem);

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        if (bMeta != null) {
            bMeta.displayName(TextUtil.parse("<yellow>« Back to Arenas List</yellow>"));
            back.setItemMeta(bMeta);
        }
        inv.setItem(49, back);

        player.openInventory(inv);
        try {
            player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.8f, 1.2f);
        } catch (Throwable ignored) {}
    }

    /**
     * Sentinel stored in {@code allowed-modes} when the admin disables every kit.
     * An empty list means "all modes allowed", so a real value is required to
     * represent "none allowed" without collapsing back to the all-mode state.
     */
    private static final String NONE_SENTINEL = "__none__";

    private void renderModesPage(@NotNull Player player, @NotNull ArenaTemplate template,
                                 @NotNull Inventory inv, int requestedPage) {
        ItemStack header = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta hMeta = header.getItemMeta();
        if (hMeta != null) {
            hMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FF5555><bold>Allowed Game Modes</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Arena: <yellow>" + template.getDisplayName() + "</yellow>"));
            lore.add(TextUtil.parse("<gray>Active: <yellow>" + describeAllowedModes(template) + "</yellow>"));
            lore.add(Component.empty());
            lore.add(TextUtil.parse("<yellow>▶ Click a kit to enable or disable it.</yellow>"));
            lore.add(TextUtil.parse("<dark_gray>All kits enabled = every mode allowed.</dark_gray>"));
            hMeta.lore(lore);
            header.setItemMeta(hMeta);
        }
        inv.setItem(4, header);

        List<Kit> kits = sortedKits();
        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(kits);
        int pageIndex = KitMenuLayout.clampPage(requestedPage, pages);
        KitMenuLayout.Page page = pages.get(pageIndex);
        KitMenuLayout.placeNavigation(inv, pages, pageIndex);

        if (kits.isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER);
            ItemMeta eMeta = empty.getItemMeta();
            if (eMeta != null) {
                eMeta.displayName(TextUtil.parse("<red><bold>No Kits Configured</bold></red>"));
                eMeta.lore(List.of(
                        TextUtil.parse("<gray>Create a kit first, then return here</gray>"),
                        TextUtil.parse("<gray>to allow or deny it per arena.</gray>")));
                empty.setItemMeta(eMeta);
            }
            inv.setItem(22, empty);
        } else {
            boolean allAllowed = template.getAllowedModes().isEmpty();
            Set<String> enabledIds = new LinkedHashSet<>();
            for (Kit kit : kits) {
                String kitId = kit.getId().toLowerCase(Locale.ROOT);
                if (allAllowed || template.getAllowedModes().contains(kitId)) {
                    enabledIds.add(kitId);
                }
            }

            for (int i = 0; i < page.getKits().size()
                    && i < KitMenuLayout.DISPLAY_SLOTS.length; i++) {
                Kit kit = page.getKits().get(i);
                boolean enabled = enabledIds.contains(kit.getId().toLowerCase(Locale.ROOT));
                inv.setItem(KitMenuLayout.DISPLAY_SLOTS[i], kitToggleItem(kit, enabled));
            }
        }

        ItemStack allowAll = new ItemStack(Material.LIME_DYE);
        ItemMeta aMeta = allowAll.getItemMeta();
        if (aMeta != null) {
            aMeta.displayName(TextUtil.parse("<green><bold>Allow All Modes</bold></green>"));
            aMeta.lore(List.of(
                    TextUtil.parse("<gray>Reset this arena to allow every kit.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to allow all</yellow>")));
            allowAll.setItemMeta(aMeta);
        }
        inv.setItem(45, allowAll);

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        if (bMeta != null) {
            bMeta.displayName(TextUtil.parse("<yellow>« Back to Arena Editor</yellow>"));
            back.setItemMeta(bMeta);
        }
        inv.setItem(53, back);

        player.openInventory(inv);
    }

    private ItemStack kitToggleItem(@NotNull Kit kit, boolean enabled) {
        ItemStack icon = kit.getIcon();
        if (icon == null || icon.getType().isAir()) {
            icon = new ItemStack(Material.PAPER);
        } else {
            icon = icon.clone();
        }
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse((enabled ? "<green><bold>" : "<red><bold>")
                    + kit.getDisplayName() + "</bold>" + (enabled ? "</green>" : "</red>")));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>Kit ID: " + kit.getId() + "</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Status: " + (enabled
                    ? "<green>ENABLED</green>" : "<red>DISABLED</red>")));
            lore.add(Component.empty());
            lore.add(TextUtil.parse(enabled
                    ? "<yellow>▶ Click to disable this mode</yellow>"
                    : "<yellow>▶ Click to enable this mode</yellow>"));
            meta.lore(lore);
            if (enabled) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private void handleModesClick(@NotNull Player player, @NotNull String arenaId,
                                  @NotNull ArenaTemplate template, int slot,
                                  int modesPage, int modesTotalPages) {
        if (slot == 53) {
            open(player, arenaId, Page.MAIN);
            return;
        }
        if (slot == 45) {
            plugin.getArenaManager().setArenaAllowedModes(arenaId, List.of());
            playSuccessSound(player);
            TextUtil.sendPrefixed(player, "<green>All game modes are now allowed in <gold>"
                    + template.getDisplayName() + "</gold>.");
            open(player, arenaId, Page.MODES, modesPage);
            return;
        }
        if (slot == KitMenuLayout.SLOT_PREV) {
            if (modesPage > 0) {
                open(player, arenaId, Page.MODES, modesPage - 1);
            }
            return;
        }
        if (slot == KitMenuLayout.SLOT_NEXT) {
            if (modesPage < modesTotalPages - 1) {
                open(player, arenaId, Page.MODES, modesPage + 1);
            }
            return;
        }
        if (slot == KitMenuLayout.SLOT_INFO) {
            return;
        }

        List<Kit> kits = sortedKits();
        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(kits);
        int pageIndex = KitMenuLayout.clampPage(modesPage, pages);
        List<Kit> pageKits = pages.get(pageIndex).getKits();
        int index = -1;
        for (int i = 0; i < KitMenuLayout.DISPLAY_SLOTS.length; i++) {
            if (KitMenuLayout.DISPLAY_SLOTS[i] == slot) {
                index = i;
                break;
            }
        }
        if (index < 0 || index >= pageKits.size()) {
            return;
        }

        Kit clicked = pageKits.get(index);
        String clickedId = clicked.getId().toLowerCase(Locale.ROOT);

        boolean allAllowed = template.getAllowedModes().isEmpty();
        Set<String> enabledIds = new LinkedHashSet<>();
        for (Kit kit : kits) {
            String kitId = kit.getId().toLowerCase(Locale.ROOT);
            if (allAllowed || template.getAllowedModes().contains(kitId)) {
                enabledIds.add(kitId);
            }
        }

        if (!enabledIds.remove(clickedId)) {
            enabledIds.add(clickedId);
        }

        List<String> next;
        if (enabledIds.size() == kits.size()) {
            next = List.of();
        } else if (enabledIds.isEmpty()) {
            next = List.of(NONE_SENTINEL);
        } else {
            next = new ArrayList<>(enabledIds);
        }

        plugin.getArenaManager().setArenaAllowedModes(arenaId, next);
        playSuccessSound(player);
        TextUtil.sendPrefixed(player, enabledIds.contains(clickedId)
                ? "<green>Enabled <gold>" + clicked.getDisplayName() + "</gold> for <gold>"
                    + template.getDisplayName() + "</gold>."
                : "<yellow>Disabled <gold>" + clicked.getDisplayName() + "</gold> for <gold>"
                    + template.getDisplayName() + "</gold>.");
        open(player, arenaId, Page.MODES, modesPage);
    }

    private @NotNull List<Kit> sortedKits() {
        List<Kit> kits = new ArrayList<>(plugin.getKitManager().getAllKits());
        kits.sort(java.util.Comparator.comparing(kit -> kit.getId().toLowerCase(Locale.ROOT)));
        return kits;
    }

    private @NotNull String describeAllowedModes(@NotNull ArenaTemplate template) {
        List<String> modes = template.getAllowedModes();
        if (modes.isEmpty()) {
            return "ALL MODES ALLOWED";
        }
        List<String> real = new ArrayList<>();
        for (String mode : modes) {
            if (!NONE_SENTINEL.equalsIgnoreCase(mode)) {
                real.add(mode);
            }
        }
        if (real.isEmpty()) {
            return "NO MODES ALLOWED";
        }
        return String.join(", ", real);
    }

    private static final int[] MATCH_DURATIONS = {120, 300, 600, 900, 1200, 1800};
    private static final int[] SHRINK_DELAYS = {30, 60, 90, 120, 180, 240, 300, 600};
    private static final int[] SHRINK_DURATIONS = {15, 30, 45, 60, 90, 120, 180};
    private static final double[] MIN_RADII = {2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 16.0, 20.0};
    private static final double[] BORDER_DAMAGE = {0.5, 1.0, 2.0, 3.0, 4.0, 5.0, 8.0, 10.0};

    private void renderSettingsPage(@NotNull Player player, @NotNull ArenaTemplate template, @NotNull Inventory inv) {
        ItemStack header = new ItemStack(Material.COMPARATOR);
        ItemMeta hMeta = header.getItemMeta();
        if (hMeta != null) {
            hMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FFFF55><bold>Match & Safe Zone</bold></gradient>"));
            hMeta.lore(List.of(
                    TextUtil.parse("<gray>Arena: <yellow>" + template.getDisplayName() + "</yellow>"),
                    TextUtil.parse("<gray>These values override the global</gray>"),
                    TextUtil.parse("<gray>config defaults for this arena only.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click any value to cycle it</yellow>")));
            header.setItemMeta(hMeta);
        }
        inv.setItem(4, header);

        ItemStack safeZone = stateItem(Material.BEACON, "Safe Zone", template.isSafeZoneEnabled(),
                "<gray>Shrinking world border with</gray>",
                "<gray>damage outside the zone.</gray>");
        inv.setItem(10, safeZone);

        inv.setItem(11, cycleItem(Material.CLOCK, "Match Duration",
                timeLabel(template.getMatchDurationSeconds()), "120 / 300 / 600 / 900 / 1200 / 1800s"));
        inv.setItem(12, cycleItem(Material.REPEATER, "Border Shrink Delay",
                timeLabel(template.getBorderShrinkDelaySeconds()), "30 / 60 / 90 / 120 / 180 / 240 / 300 / 600s"));
        inv.setItem(13, cycleItem(Material.COMPASS, "Shrink Duration",
                timeLabel(template.getBorderShrinkDurationSeconds()), "15 / 30 / 45 / 60 / 90 / 120 / 180s"));
        inv.setItem(14, cycleItem(Material.TARGET, "Safe Zone Min Radius",
                format(template.getBorderMinimumRadius()) + " blocks", "2 / 4 / 6 / 8 / 10 / 12 / 16 / 20"));
        inv.setItem(15, cycleItem(Material.LAVA_BUCKET, "Outside Damage",
                format(template.getBorderDamagePerSecond()) + " ❤/sec", "0.5 / 1 / 2 / 3 / 4 / 5 / 8 / 10"));

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bMeta = back.getItemMeta();
        if (bMeta != null) {
            bMeta.displayName(TextUtil.parse("<yellow>« Back to Arena Editor</yellow>"));
            back.setItemMeta(bMeta);
        }
        inv.setItem(22, back);

        ItemStack reset = new ItemStack(Material.REDSTONE_BLOCK);
        ItemMeta rMeta = reset.getItemMeta();
        if (rMeta != null) {
            rMeta.displayName(TextUtil.parse("<red><bold>Reset Match Settings</bold></red>"));
            rMeta.lore(List.of(
                    TextUtil.parse("<gray>Restore engine defaults for this arena:</gray>"),
                    TextUtil.parse("<gray>10m match, 3m delay, 60s shrink,</gray>"),
                    TextUtil.parse("<gray>6 block radius, 2 ❤/sec.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<red>▶ Click to reset</red>")));
            reset.setItemMeta(rMeta);
        }
        inv.setItem(26, reset);

        player.openInventory(inv);
    }

    private ItemStack matchSettingsItem(@NotNull ArenaTemplate template) {
        ItemStack item = new ItemStack(Material.COMPARATOR);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gradient:#FFAA00:#FFFF55><bold>Match & Safe Zone</bold></gradient>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Per-arena timers and border rules:</gray>"),
                    TextUtil.parse("<gray>• Safe Zone: " + (template.isSafeZoneEnabled() ? "<green>ON</green>" : "<red>OFF</red>")),
                    TextUtil.parse("<gray>• Match Duration: <yellow>" + timeLabel(template.getMatchDurationSeconds()) + "</yellow>"),
                    TextUtil.parse("<gray>• Shrink Delay: <yellow>" + timeLabel(template.getBorderShrinkDelaySeconds()) + "</yellow>"),
                    TextUtil.parse("<gray>• Shrink Duration: <yellow>" + timeLabel(template.getBorderShrinkDurationSeconds()) + "</yellow>"),
                    TextUtil.parse("<gray>• Min Radius: <yellow>" + format(template.getBorderMinimumRadius()) + "</yellow>"),
                    TextUtil.parse("<gray>• Outside Damage: <yellow>" + format(template.getBorderDamagePerSecond()) + " ❤/sec</yellow>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to open settings</yellow>")));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack stateItem(@NotNull Material material, @NotNull String name, boolean enabled,
                                @NotNull String line1, @NotNull String line2) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse((enabled ? "<green><bold>" : "<red><bold>") + name
                    + (enabled ? ": ON</bold></green>" : ": OFF</bold></red>")));
            meta.lore(List.of(
                    TextUtil.parse(line1),
                    TextUtil.parse(line2),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to toggle</yellow>")));
            if (enabled) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack cycleItem(@NotNull Material material, @NotNull String name,
                                @NotNull String current, @NotNull String values) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>" + name + "</bold></gold>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Current: <yellow>" + current + "</yellow>"),
                    TextUtil.parse("<dark_gray>Options: " + values + "</dark_gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to cycle</yellow>")));
            item.setItemMeta(meta);
        }
        return item;
    }

    private @NotNull String timeLabel(int seconds) {
        if (seconds % 60 == 0) {
            return (seconds / 60) + "m";
        }
        return seconds + "s";
    }

    private int nextInt(int[] values, int current) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                return values[(i + 1) % values.length];
            }
        }
        return values[0];
    }

    private double nextDouble(double[] values, double current) {
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - current) < 0.0001) {
                return values[(i + 1) % values.length];
            }
        }
        return values[0];
    }

    private ItemStack statusItem(@NotNull ArenaTemplate template) {
        boolean enabled = template.isEnabled();
        ItemStack item = new ItemStack(enabled ? Material.LIME_WOOL : Material.RED_WOOL);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(enabled
                    ? "<green><bold>Status: ENABLED</bold></green>"
                    : "<red><bold>Status: MAINTENANCE (DISABLED)</bold></red>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Type: " + (template.isPrebuilt() ? "<gradient:#FFAA00:#FF5555>Prebuilt Arena</gradient>" : "<gradient:#00FFAA:#00AAFF>Custom Map</gradient>")),
                    TextUtil.parse("<gray>When disabled, players cannot select</gray>"),
                    TextUtil.parse("<gray>or queue inside this arena.</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to toggle status</yellow>")));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack simpleToggle(@NotNull Material material, @NotNull String name, boolean enabled, @NotNull String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse((enabled ? "<green><bold>" : "<red><bold>") + name
                    + (enabled ? ": ON</bold></green>" : ": OFF</bold></red>")));
            meta.lore(List.of(
                    TextUtil.parse("<gray>" + description + "</gray>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to toggle</yellow>")));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack ruleToggle(@NotNull Material material, @NotNull String name, boolean enabled, @NotNull String description) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(enabled
                    ? "<green><bold>" + name + "</bold></green>"
                    : "<red><bold>" + name + "</bold></red>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>" + description + "</gray>"),
                    TextUtil.parse("<gray>Current: " + (enabled ? "<green>ENABLED</green>" : "<red>DISABLED</red>")),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Click to toggle</yellow>")));
            if (enabled) {
                meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack spawnItem(@NotNull Material material, @NotNull String name, @NotNull ArenaTemplate.SpawnPoint spawn) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<aqua><bold>" + name + "</bold></aqua>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Rel Pos: <white>X:" + format(spawn.x()) + " Y:" + format(spawn.y()) + " Z:" + format(spawn.z()) + "</white>"),
                    Component.empty(),
                    TextUtil.parse("<yellow>▶ Left-Click:</yellow> <white>Teleport to spawn</white>"),
                    TextUtil.parse("<gold>▶ Shift-Left-Click:</gold> <white>Set to your current location</white>")));
            item.setItemMeta(meta);
        }
        return item;
    }

    private String format(double value) {
        return String.format(java.util.Locale.US, "%.1f", value);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ArenaDetailHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        String arenaId = holder.getArenaId();
        ArenaTemplate template = plugin.getArenaManager().getTemplate(arenaId);
        if (template == null) {
            player.closeInventory();
            return;
        }

        int slot = event.getRawSlot();
        ClickType click = event.getClick();

        if (holder.getPage() == Page.SETTINGS) {
            handleSettingsClick(player, arenaId, template, slot);
            return;
        }
        if (holder.getPage() == Page.MODES) {
            handleModesClick(player, arenaId, template, slot,
                    holder.getModesPage(), holder.getModesTotalPages());
            return;
        }

        switch (slot) {
            case 10 -> {
                boolean next = !template.isEnabled();
                plugin.getArenaManager().setArenaEnabled(arenaId, next);
                playSuccessSound(player);
                TextUtil.sendPrefixed(player, next
                        ? "<green>Arena '<gold>" + template.getDisplayName() + "</gold>' is now <bold>ENABLED</bold>."
                        : "<yellow>Arena '<gold>" + template.getDisplayName() + "</gold>' is now in <bold>MAINTENANCE</bold>.");
                open(player, arenaId);
            }
            case 11 -> {
                boolean next = !template.isRegeneration();
                plugin.getArenaManager().setArenaRegeneration(arenaId, next);
                playSuccessSound(player);
                TextUtil.sendPrefixed(player, next
                        ? "<green>Regeneration enabled for <gold>" + template.getDisplayName() + "</gold>."
                        : "<yellow>Regeneration disabled for <gold>" + template.getDisplayName() + "</gold>.");
                open(player, arenaId);
            }
            case 12 -> {
                boolean next = !template.isTeleportToLobby();
                plugin.getArenaManager().setArenaTeleportToLobby(arenaId, next);
                playSuccessSound(player);
                TextUtil.sendPrefixed(player, next
                        ? "<green>Post-match returns players to <aqua>Lobby</aqua>."
                        : "<green>Post-match returns players to <yellow>Pre-Match Location</yellow>.");
                open(player, arenaId);
            }
            case 15 -> open(player, arenaId, Page.SETTINGS);
            case 13 -> open(player, arenaId, Page.MODES);
            case 19 -> handleSpawnAction(player, arenaId, "a", click);
            case 20 -> handleSpawnAction(player, arenaId, "b", click);
            case 21 -> handleSpawnAction(player, arenaId, "c", click);
            case 22 -> handleSpawnAction(player, arenaId, "d", click);
            case 23 -> handleSpawnAction(player, arenaId, "spec", click);
            case 24 -> handleSpawnAction(player, arenaId, "ffa", click);
            case 29 -> toggleRule(player, arenaId, template, "build", !template.isAllowBuild());
            case 30 -> toggleRule(player, arenaId, template, "break", !template.isAllowBlockBreak());
            case 31 -> toggleRule(player, arenaId, template, "hunger", !template.isAllowHunger());
            case 32 -> toggleRule(player, arenaId, template, "mobs", !template.isAllowMobs());
            case 33 -> toggleRule(player, arenaId, template, "regen", !template.isNaturalRegeneration());
            case 34 -> toggleRule(player, arenaId, template, "fall", !template.isFallDamage());
            case 38 -> {
                if (event.isShiftClick() && event.isRightClick()) {
                    plugin.getArenaManager().setArenaIcon(arenaId, null);
                    playSuccessSound(player);
                    TextUtil.sendPrefixed(player, "<yellow>Reset map icon for <gold>" + arenaId + "</gold> to default theme material.");
                    open(player, arenaId);
                    return;
                }
                if (event.isRightClick()) {
                    List<String> aesthetic = List.of(
                            "GRASS_BLOCK", "SAND", "SNOW_BLOCK", "NETHERRACK", "END_STONE",
                            "OBSIDIAN", "AMETHYST_BLOCK", "PRISMARINE", "DEEPSLATE_BRICKS",
                            "DIAMOND_BLOCK", "GOLD_BLOCK", "IRON_BLOCK", "EMERALD_BLOCK",
                            "CHERRY_SAPLING", "SEA_LANTERN", "CRYING_OBSIDIAN"
                    );
                    String current = template.getIconMaterial();
                    int nextIdx = 0;
                    if (current != null) {
                        int idx = aesthetic.indexOf(current.toUpperCase());
                        if (idx >= 0) {
                            nextIdx = (idx + 1) % aesthetic.size();
                        }
                    }
                    String chosen = aesthetic.get(nextIdx);
                    plugin.getArenaManager().setArenaIcon(arenaId, chosen);
                    playSuccessSound(player);
                    TextUtil.sendPrefixed(player, "<green>Cycled map icon for <gold>" + arenaId + "</gold> to <aqua>" + chosen + "</aqua>!");
                    open(player, arenaId);
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    playFailSound(player);
                    TextUtil.sendPrefixed(player, "<red>Hold the item in your main hand that you want as the map icon, then click this button!");
                    return;
                }
                String matName = hand.getType().name();
                plugin.getArenaManager().setArenaIcon(arenaId, matName);
                playSuccessSound(player);
                TextUtil.sendPrefixed(player, "<green>Set map icon for arena <gold>" + arenaId + "</gold> to <aqua>" + matName + "</aqua> from held item!");
                open(player, arenaId);
            }
            case 40 -> {
                String newId = arenaId + "_2";
                String newName = template.getDisplayName() + " 2";
                boolean success = plugin.getArenaManager().cloneArena(arenaId, newId, newName);
                if (success) {
                    playSuccessSound(player);
                    TextUtil.sendPrefixed(player, "<gradient:#00FFAA:#00AAFF><bold>CLONED ARENA!</bold></gradient> Successfully cloned to <gold>" + newId + "</gold>!");
                    plugin.getAdminArenaListGUI().open(player);
                } else {
                    TextUtil.sendPrefixed(player, "<red>Failed to clone arena. An arena with ID '<gold>" + newId + "</gold>' already exists.");
                }
            }
            case 42 -> {
                if (click.isShiftClick()) {
                    plugin.getArenaManager().deleteArena(arenaId);
                    try {
                        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
                    } catch (Throwable ignored) {}
                    TextUtil.sendPrefixed(player, "<red>Arena '<gold>" + arenaId + "</gold>' was permanently deleted.");
                    plugin.getAdminArenaListGUI().open(player);
                } else {
                    TextUtil.sendPrefixed(player, "<yellow>Please <red>Shift-Click</red> the Barrier to confirm arena deletion.");
                }
            }
            case 49 -> plugin.getAdminArenaListGUI().open(player);
            default -> { }
        }
    }

    private void handleSettingsClick(@NotNull Player player, @NotNull String arenaId,
                                     @NotNull ArenaTemplate template, int slot) {
        switch (slot) {
            case 10 -> {
                plugin.getArenaManager().setArenaSafeZoneEnabled(arenaId, !template.isSafeZoneEnabled());
                playSuccessSound(player);
                open(player, arenaId, Page.SETTINGS);
            }
            case 11 -> {
                plugin.getArenaManager().setArenaMatchDurationSeconds(arenaId,
                        nextInt(MATCH_DURATIONS, template.getMatchDurationSeconds()));
                playSuccessSound(player);
                open(player, arenaId, Page.SETTINGS);
            }
            case 12 -> {
                plugin.getArenaManager().setArenaBorderShrinkDelaySeconds(arenaId,
                        nextInt(SHRINK_DELAYS, template.getBorderShrinkDelaySeconds()));
                playSuccessSound(player);
                open(player, arenaId, Page.SETTINGS);
            }
            case 13 -> {
                plugin.getArenaManager().setArenaBorderShrinkDurationSeconds(arenaId,
                        nextInt(SHRINK_DURATIONS, template.getBorderShrinkDurationSeconds()));
                playSuccessSound(player);
                open(player, arenaId, Page.SETTINGS);
            }
            case 14 -> {
                plugin.getArenaManager().setArenaBorderMinimumRadius(arenaId,
                        nextDouble(MIN_RADII, template.getBorderMinimumRadius()));
                playSuccessSound(player);
                open(player, arenaId, Page.SETTINGS);
            }
            case 15 -> {
                plugin.getArenaManager().setArenaBorderDamagePerSecond(arenaId,
                        nextDouble(BORDER_DAMAGE, template.getBorderDamagePerSecond()));
                playSuccessSound(player);
                open(player, arenaId, Page.SETTINGS);
            }
            case 22 -> open(player, arenaId);
            case 26 -> {
                plugin.getArenaManager().resetArenaMatchSettings(arenaId);
                playSuccessSound(player);
                TextUtil.sendPrefixed(player, "<yellow>Reset match settings for <gold>" + arenaId + "</gold>.");
                open(player, arenaId, Page.SETTINGS);
            }
            default -> { }
        }
    }

    private void toggleRule(@NotNull Player player, @NotNull String arenaId,
                            @NotNull ArenaTemplate template, @NotNull String rule, boolean value) {
        boolean success = switch (rule) {
            case "build" -> plugin.getArenaManager().setArenaAllowBuild(arenaId, value);
            case "break" -> plugin.getArenaManager().setArenaAllowBlockBreak(arenaId, value);
            case "hunger" -> plugin.getArenaManager().setArenaAllowHunger(arenaId, value);
            case "mobs" -> plugin.getArenaManager().setArenaAllowMobs(arenaId, value);
            case "regen" -> plugin.getArenaManager().setArenaNaturalRegeneration(arenaId, value);
            case "fall" -> plugin.getArenaManager().setArenaFallDamage(arenaId, value);
            default -> false;
        };
        if (success) {
            playSuccessSound(player);
            TextUtil.sendPrefixed(player, "<green>Set <gold>" + rule.toUpperCase() + "</gold> to <yellow>"
                    + (value ? "ENABLED" : "DISABLED") + "</yellow> for arena <gold>" + template.getDisplayName() + "</gold>.");
            open(player, arenaId);
        }
    }

    private void handleSpawnAction(@NotNull Player player, @NotNull String arenaId, @NotNull String spawnType, @NotNull ClickType click) {
        if (click.isShiftClick()) {
            boolean success = switch (spawnType) {
                case "a" -> plugin.getArenaManager().setSpawnA(arenaId, player.getLocation());
                case "b" -> plugin.getArenaManager().setSpawnB(arenaId, player.getLocation());
                case "c" -> plugin.getArenaManager().setSpawnC(arenaId, player.getLocation());
                case "d" -> plugin.getArenaManager().setSpawnD(arenaId, player.getLocation());
                case "spec" -> plugin.getArenaManager().setSpectatorSpawn(arenaId, player.getLocation());
                case "ffa" -> plugin.getArenaManager().setFfaSpawn(arenaId, player.getLocation());
                default -> false;
            };

            if (success) {
                playSuccessSound(player);
                TextUtil.sendPrefixed(player, "<green>Updated <gold>" + spawnType.toUpperCase() + "</gold> spawn for arena <gold>" + arenaId + "</gold> at your current position!");
                open(player, arenaId);
            }
        } else {
            player.closeInventory();
            ArenaInstance inst = plugin.getArenaManager().getInstance(arenaId, 0);
            if (inst == null) {
                TextUtil.sendPrefixed(player, "<red>No active instance found for arena '<gold>" + arenaId + "</gold>'.");
                return;
            }
            Location target = switch (spawnType) {
                case "a" -> inst.getSpawnA();
                case "b" -> inst.getSpawnB();
                case "c" -> inst.getSpawnC();
                case "d" -> inst.getSpawnD();
                case "spec" -> inst.getSpectatorSpawn();
                case "ffa" -> inst.getFfaSpawn();
                default -> inst.getSpectatorSpawn();
            };
            player.teleportAsync(target);
            TextUtil.sendPrefixed(player, "<green>Teleported to <gold>" + spawnType.toUpperCase() + "</gold> spawn of <gold>" + arenaId + "</gold>.");
        }
    }

    private void playSuccessSound(@NotNull Player player) {
        try {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
        } catch (Throwable ignored) {}
    }

    private void playFailSound(@NotNull Player player) {
        try {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        } catch (Throwable ignored) {}
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof ArenaDetailHolder) {
            event.setCancelled(true);
        }
    }
}
