package com.axolotlpvp.practice.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.practice.BotFightMode;
import com.axolotlpvp.practice.PracticeManager;
import com.axolotlpvp.practice.drills.DrillCategory;
import com.axolotlpvp.practice.drills.DrillDefinition;
import com.axolotlpvp.practice.drills.DrillRegistry;
import com.axolotlpvp.training.bot.BotTierProfile;
import com.axolotlpvp.ui.gui.KitMenuLayout;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Standalone {@code /practice} hub: bot fights and PvP skill drills.
 * Every inventory owned by this listener cancels all clicks and drags.
 */
public class PracticeGui implements Listener {

    private static final BotTierProfile[] TIERS = {
            BotTierProfile.LT5, BotTierProfile.LT4, BotTierProfile.LT3,
            BotTierProfile.LT2, BotTierProfile.LT1, BotTierProfile.HT1
    };

    public static final int MAIN_SIZE = 27;
    public static final int MAIN_BOT_FIGHTS_SLOT = 11;
    public static final int MAIN_DRILLS_SLOT = 15;
    public static final int BACK_SLOT = 22;
    public static final int KIT_BACK_SLOT = 45;
    public static final int KIT_CLOSE_SLOT = 53;
    /** Top-row category tabs occupy slots 0..4; page tabs continue at 5..8. */
    public static final int KIT_CATEGORY_TAB_FIRST_SLOT = 0;
    public static final int KIT_PAGE_TAB_FIRST_SLOT = 5;
    public static final int KIT_PAGE_TAB_LIMIT = 4;
    public static final int TIER_BACK_SLOT = 22;
    public static final int KIT_SIZE = 54;
    public static final int DRILL_SIZE = 54;
    public static final int DRILL_BACK_SLOT = 45;
    public static final int DRILL_HARD_SLOT = 49;
    public static final int DRILL_CLOSE_SLOT = 53;
    public static final int DRILL_FIRST_SLOT = 19;

    public static final class MainHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public @NotNull Inventory getInventory() { return inventory; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
    }

    public static final class BotFightsHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public @NotNull Inventory getInventory() { return inventory; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
    }

    public static final class KitSelectHolder implements InventoryHolder {
        private final BotFightMode mode;
        private final KitMenuLayout.Category category;
        private final int page;
        private final int totalPages;
        private final Map<Integer, String> kitSlots = new HashMap<>();
        private final Map<Integer, KitMenuLayout.Category> categoryTabs = new HashMap<>();
        private final Map<Integer, Integer> pageTabs = new HashMap<>();
        private Inventory inventory;
        public KitSelectHolder(@NotNull BotFightMode mode) { this(mode, null, 0, 1); }
        public KitSelectHolder(@NotNull BotFightMode mode, int page, int totalPages) {
            this(mode, null, page, totalPages);
        }
        public KitSelectHolder(@NotNull BotFightMode mode,
                               @Nullable KitMenuLayout.Category category,
                               int page, int totalPages) {
            this.mode = mode;
            this.category = category;
            this.page = Math.max(0, page);
            this.totalPages = Math.max(1, totalPages);
        }
        @Override public @NotNull Inventory getInventory() { return inventory; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
        @NotNull public BotFightMode mode() { return mode; }
        @Nullable public KitMenuLayout.Category category() { return category; }
        public int page() { return page; }
        public int totalPages() { return totalPages; }
        @NotNull public Map<Integer, String> kitSlots() { return kitSlots; }
        /** Top-row category tabs: slot -> category. */
        @NotNull public Map<Integer, KitMenuLayout.Category> categoryTabs() { return categoryTabs; }
        /** Top-row page tabs shown for multi-page categories: slot -> page index. */
        @NotNull public Map<Integer, Integer> pageTabs() { return pageTabs; }
    }

    public static final class TierSelectHolder implements InventoryHolder {
        private final BotFightMode mode;
        private final String kitId;
        private Inventory inventory;
        public TierSelectHolder(@NotNull BotFightMode mode, @NotNull String kitId) {
            this.mode = mode;
            this.kitId = kitId;
        }
        @Override public @NotNull Inventory getInventory() { return inventory; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
        @NotNull public BotFightMode mode() { return mode; }
        @NotNull public String kitId() { return kitId; }
    }

    public static final class DrillsHolder implements InventoryHolder {
        private final int categoryIndex;
        private final boolean hardMode;
        private final Map<Integer, String> drillSlots = new HashMap<>();
        private Inventory inventory;
        public DrillsHolder(int categoryIndex, boolean hardMode) {
            this.categoryIndex = Math.max(0, Math.min(DrillCategory.values().length - 1, categoryIndex));
            this.hardMode = hardMode;
        }
        @Override public @NotNull Inventory getInventory() { return inventory; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
        public int categoryIndex() { return categoryIndex; }
        public boolean hardMode() { return hardMode; }
        @NotNull public Map<Integer, String> drillSlots() { return drillSlots; }
    }

    private final AxolotlPvPPlugin plugin;

    public PracticeGui(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    public static boolean isPracticeHolder(@Nullable InventoryHolder holder) {
        return holder instanceof MainHolder
                || holder instanceof BotFightsHolder
                || holder instanceof KitSelectHolder
                || holder instanceof TierSelectHolder
                || holder instanceof DrillsHolder;
    }

    public void openMain(@NotNull Player player) {
        MainHolder holder = new MainHolder();
        Inventory inv = Bukkit.createInventory(holder, MAIN_SIZE, TextUtil.parse("<dark_gray>Practice Hub"));
        holder.setInventory(inv);
        fill(inv, MAIN_SIZE);

        inv.setItem(4, item(Material.NETHER_STAR, "<gradient:#00FFAA:#00AAFF><bold>Practice Hub</bold></gradient>", List.of(
                "<gray>Train against deterministic bots or</gray>",
                "<gray>grind real PvP skill drills.</gray>",
                "",
                "<aqua>Bot Fights</aqua> <dark_gray>•</dark_gray> <gray>Solo & team fights</gray>",
                "<aqua>Drills</aqua> <dark_gray>•</dark_gray> <gray>18 graded mechanics</gray>",
                "<dark_gray>Use /practice stop to exit at any time.</dark_gray>"
        )));

        inv.setItem(MAIN_BOT_FIGHTS_SLOT, item(Material.NETHERITE_SWORD,
                "<gradient:#FFAA00:#FF5555><bold>Bot Fights</bold></gradient>", List.of(
                        "<gray>Fight VexBot combat bots in solo</gray>",
                        "<gray>or team modes with your chosen kit.</gray>",
                        "",
                        "<gray>Modes: <yellow>Solo 1v1</yellow> <dark_gray>•</dark_gray> <yellow>1v2</yellow> <dark_gray>•</dark_gray> <yellow>2v2</yellow> <dark_gray>•</dark_gray> <yellow>3v3</yellow>",
                        "<gray>Kits: <gold>all MCPvP + PvPHQ kits</gold> <gray>(same roster as Ranked & Duels)</gray>",
                        "",
                        "<green><bold>CLICK</bold></green> <yellow>» Choose Bot Fight</yellow>"
                )));

        inv.setItem(MAIN_DRILLS_SLOT, item(Material.MACE,
                "<gradient:#00FFAA:#00AAFF><bold>PvP Skill Drills</bold></gradient>", List.of(
                        "<gray>Event-graded reps for mace, crystal,</gray>",
                        "<gray>cart, sword, and movement tech.</gray>",
                        "",
                        "<gray>5 categories <dark_gray>•</dark_gray> <gray>18 drills</gray>",
                        "<gray>Per-rep pass/fail feedback and streak tracking.</gray>",
                        "",
                        "<green><bold>CLICK</bold></green> <yellow>» Browse Drills</yellow>"
                )));

        player.openInventory(inv);
    }

    public void openBotFights(@NotNull Player player) {
        BotFightsHolder holder = new BotFightsHolder();
        Inventory inv = Bukkit.createInventory(holder, MAIN_SIZE, TextUtil.parse("<dark_gray>Practice » Bot Fights"));
        holder.setInventory(inv);
        fill(inv, MAIN_SIZE);

        inv.setItem(4, item(Material.PLAYER_HEAD, "<gradient:#FFAA00:#FF5555><bold>Select Bot Fight Mode</bold></gradient>", List.of(
                "<gray>Bots are powered by VexBot combat AI.</gray>",
                "<gray>Team bots only target enemies.</gray>"
        )));

        inv.setItem(10, modeItem(BotFightMode.SOLO, "1 enemy bot"));
        inv.setItem(12, modeItem(BotFightMode.ONE_V_TWO, "2 enemy bots vs you"));
        inv.setItem(14, modeItem(BotFightMode.TWO_V_TWO, "1 ally bot + you vs 2 bots"));
        inv.setItem(16, modeItem(BotFightMode.THREE_V_THREE, "2 ally bots + you vs 3 bots"));
        inv.setItem(BACK_SLOT, backItem("Return to the practice hub."));
        player.openInventory(inv);
    }

    private ItemStack modeItem(BotFightMode mode, String description) {
        List<String> lore = new ArrayList<>();
        lore.add("<gray>" + description + "</gray>");
        lore.add("<gray>Enemies: <red>" + mode.enemyBots() + "</red> <dark_gray>•</dark_gray> <gray>Allies: <green>" + mode.allyBots() + "</green>");
        lore.add("");
        lore.add("<green><bold>CLICK</bold></green> <yellow>» Select kit</yellow>");
        return item(mode.icon(), "<gold><bold>" + mode.displayName() + "</bold></gold>", lore);
    }

    public void openKitSelect(@NotNull Player player, @NotNull BotFightMode mode) {
        openKitSelect(player, mode, null, 0);
    }

    /**
     * Bot-fight kit browser laid out exactly like the PvP Skill Drills menu:
     * top-row category/page tabs, content in the middle rows, and the
     * back / prev / info / next / close row along the bottom.
     */
    public void openKitSelect(@NotNull Player player, @NotNull BotFightMode mode,
                              @Nullable KitMenuLayout.Category requestedCategory, int requestedPage) {
        List<Kit> enabled = plugin.getKitManager() != null
                ? List.copyOf(plugin.getKitManager().getEnabledKits())
                : List.of();
        List<KitMenuLayout.Page> allPages = KitMenuLayout.buildPages(enabled);
        KitMenuLayout.Category category = requestedCategory != null
                ? requestedCategory
                : KitMenuLayout.firstPopulatedCategory(allPages);
        List<KitMenuLayout.Page> pages = KitMenuLayout.pagesFor(allPages, category);
        int pageIndex = Math.max(0, Math.min(requestedPage, pages.size() - 1));
        KitMenuLayout.Page page = pages.get(pageIndex);

        KitSelectHolder holder = new KitSelectHolder(mode, category, pageIndex, pages.size());
        String pageSuffix = pages.size() > 1 ? " <gray>(" + (pageIndex + 1) + "/" + pages.size() + ")</gray>" : "";
        Inventory inv = Bukkit.createInventory(holder, KIT_SIZE,
                TextUtil.parse("<dark_gray>Bot Fights » " + mode.displayName() + " » " + page.categoryTitle() + pageSuffix));
        holder.setInventory(inv);
        fill(inv, KIT_SIZE);

        // Top row: one tab per kit category, active tab glows like the drill menu.
        KitMenuLayout.Category[] categories = KitMenuLayout.Category.values();
        for (int i = 0; i < categories.length; i++) {
            KitMenuLayout.Category tab = categories[i];
            int slot = KIT_CATEGORY_TAB_FIRST_SLOT + i;
            boolean active = tab == category;
            holder.categoryTabs().put(slot, tab);
            inv.setItem(slot, tabItem(tab.icon(), tab.title(), active,
                    active ? "<green>Currently viewing</green>" : "<gray>Click to open this category.</gray>"));
        }

        // Optional page tabs when a category grows past one page.
        if (pages.size() > 1) {
            int shown = Math.min(pages.size(), KIT_PAGE_TAB_LIMIT);
            for (int p = 0; p < shown; p++) {
                int slot = KIT_PAGE_TAB_FIRST_SLOT + p;
                boolean active = p == pageIndex;
                holder.pageTabs().put(slot, p);
                inv.setItem(slot, tabItem(Material.PAPER, "<gold><bold>Page " + (p + 1) + "</bold></gold>", active,
                        active ? "<green>Currently viewing</green>" : "<gray>Click to open page " + (p + 1) + ".</gray>"));
            }
        }

        // Content: same 28 display slots used by every other kit browser.
        int slotIdx = 0;
        for (Kit kit : page.getKits()) {
            if (slotIdx >= KitMenuLayout.DISPLAY_SLOTS.length) {
                break;
            }
            int slot = KitMenuLayout.DISPLAY_SLOTS[slotIdx++];
            holder.kitSlots().put(slot, kit.getId());
            ItemStack icon = kit.getIcon().clone();
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(kit.getDisplayName()));
                List<String> lore = new ArrayList<>();
                lore.add("<gray>Category: <gold>" + page.categoryDisplayName() + "</gold>");
                lore.add("<gray>Kit: <yellow>" + kit.getId() + "</yellow>");
                lore.add("<gray>Same loadout used by Ranked & Duels.</gray>");
                lore.add("");
                lore.add("<green><bold>CLICK</bold></green> <yellow>» Select bot tier</yellow>");
                List<Component> components = new ArrayList<>();
                for (String line : lore) {
                    components.add(TextUtil.parse(line));
                }
                meta.lore(components);
                icon.setItemMeta(meta);
            }
            inv.setItem(slot, icon);
        }

        // Bottom row: back 45, prev 48, info 49, next 50, close 53.
        KitMenuLayout.placeNavigation(inv, pages, pageIndex);
        inv.setItem(KIT_BACK_SLOT, backItem("Return to bot fight modes."));
        inv.setItem(KIT_CLOSE_SLOT, item(Material.BARRIER, "<red><bold>Close</bold></red>", List.of(
                "<gray>Close the menu.</gray>",
                "<gray>Use the tabs above to switch kit categories.</gray>"
        )));
        player.openInventory(inv);
    }

    private static ItemStack tabItem(Material material, String name, boolean active, String loreLine) {
        ItemStack stack = item(material, name, List.of(loreLine));
        if (active) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.setEnchantmentGlintOverride(true);
                stack.setItemMeta(meta);
            }
        }
        return stack;
    }

    public void openTierSelect(@NotNull Player player, @NotNull BotFightMode mode, @NotNull String kitId) {
        TierSelectHolder holder = new TierSelectHolder(mode, kitId);
        Inventory inv = Bukkit.createInventory(holder, MAIN_SIZE, TextUtil.parse("<dark_gray>Bot Fights » " + kitId + " » Tier"));
        holder.setInventory(inv);
        fill(inv, MAIN_SIZE);
        inv.setItem(4, item(Material.DIAMOND, "<gold><bold>Select Bot Tier</bold></gold>", List.of(
                "<gray>Mode: <yellow>" + mode.displayName() + "</yellow>",
                "<gray>Kit: <yellow>" + kitId + "</yellow>",
                "<gray>Lower tiers react slower and aim looser.</gray>"
        )));
        for (int i = 0; i < TIERS.length; i++) {
            BotTierProfile tier = TIERS[i];
            List<String> lore = new ArrayList<>();
            lore.add("<gray>Reaction delay: <yellow>" + tier.reactionDelayTicks() + " ticks</yellow>");
            lore.add("<gray>Aim noise: <yellow>" + String.format("%.2f", tier.aimNoiseDegrees()) + "°</yellow>");
            lore.add("");
            lore.add("<green><bold>CLICK</bold></green> <yellow>» Launch bot fight</yellow>");
            inv.setItem(10 + i, item(tierMaterial(i), "<gold><bold>" + tier.displayName() + "</bold></gold>", lore));
        }
        inv.setItem(TIER_BACK_SLOT, backItem("Return to kit selection."));
        player.openInventory(inv);
    }

    public void openDrills(@NotNull Player player, int categoryIndex, boolean hardMode) {
        DrillCategory[] categories = DrillCategory.values();
        int index = Math.max(0, Math.min(categories.length - 1, categoryIndex));
        DrillCategory category = categories[index];

        DrillsHolder holder = new DrillsHolder(index, hardMode);
        Inventory inv = Bukkit.createInventory(holder, DRILL_SIZE, TextUtil.parse("<dark_gray>PvP Skill Drills » " + category.displayName()));
        holder.setInventory(inv);
        fill(inv, DRILL_SIZE);

        for (int i = 0; i < categories.length; i++) {
            DrillCategory tab = categories[i];
            boolean active = i == index;
            List<String> lore = new ArrayList<>();
            lore.add(active ? "<green>Currently viewing</green>" : "<gray>Click to open this category.</gray>");
            ItemStack tabItem = item(tab.icon(), tab.coloredName(), lore);
            if (active) {
                ItemMeta meta = tabItem.getItemMeta();
                if (meta != null) {
                    meta.setEnchantmentGlintOverride(true);
                    tabItem.setItemMeta(meta);
                }
            }
            inv.setItem(i, tabItem);
        }

        List<DrillDefinition> drills = DrillRegistry.byCategory(category);
        int configuredReps = configuredReps();
        for (int i = 0; i < drills.size(); i++) {
            DrillDefinition drill = drills.get(i);
            int slot = DRILL_FIRST_SLOT + i;
            holder.drillSlots().put(slot, drill.id());
            int reps = Math.max(1, configuredReps > 0 ? configuredReps : drill.defaultReps());
            List<String> lore = new ArrayList<>();
            lore.add("<gray>" + drill.description() + "</gray>");
            lore.add("");
            lore.add("<gray>Kit: <gold>" + drill.kitId() + "</gold>");
            lore.add("<gray>Reps: <yellow>" + reps + "</yellow>");
            lore.add("<gray>Bot: <aqua>" + drill.behavior().name() + "</aqua>");
            lore.add("<gray>Sequence: <white>" + drill.describeSequence() + "</white>");
            lore.add("<gray>Arena: <aqua>Private Practice Drill Arena</aqua>");
            lore.add("<gray>Mode: " + (hardMode ? "<red><bold>HARD</bold></red>" : "<green>Normal</green>"));
            lore.add("");
            lore.add("<green><bold>CLICK</bold></green> <yellow>» Start drill (" + reps + " reps)</yellow>");
            inv.setItem(slot, item(drill.icon(), "<gold><bold>" + drill.displayName() + "</bold></gold>", lore));
        }

        inv.setItem(DRILL_BACK_SLOT, backItem("Return to the practice hub."));

        List<String> hardLore = new ArrayList<>();
        hardLore.add("<gray>Hard mode makes the drill bot faster</gray>");
        hardLore.add("<gray>and more aggressive between reps.</gray>");
        hardLore.add("");
        hardLore.add("<gray>Current: " + (hardMode ? "<red><bold>ON</bold></red>" : "<green>OFF</green>"));
        hardLore.add("<yellow>Click to toggle</yellow>");
        inv.setItem(DRILL_HARD_SLOT, item(hardMode ? Material.REDSTONE_TORCH : Material.TORCH,
                "<red><bold>Hard Mode</bold></red>", hardLore));

        inv.setItem(DRILL_CLOSE_SLOT, item(Material.BARRIER, "<red><bold>Close</bold></red>", List.of(
                "<gray>Close the menu.</gray>",
                "<gray>In a drill: <yellow>Clock</yellow> for progress, <yellow>drop it</yellow> or <yellow>/practice stop</yellow> to leave.</gray>"
        )));

        player.openInventory(inv);
    }

    private int configuredReps() {
        return plugin.getConfig() != null ? plugin.getConfig().getInt("practice.drills.reps", 5) : 5;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!isPracticeHolder(holder)) {
            return;
        }
        // Always cancel first so no item can ever be taken, moved, or duplicated.
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) {
            return;
        }
        try {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
        PracticeManager manager = plugin.getPracticeManager();
        if (manager == null) {
            player.closeInventory();
            return;
        }

        if (holder instanceof MainHolder) {
            if (slot == MAIN_BOT_FIGHTS_SLOT) {
                manager.openBotFights(player);
            } else if (slot == MAIN_DRILLS_SLOT) {
                manager.openDrills(player, 0, false);
            }
            return;
        }

        if (holder instanceof BotFightsHolder) {
            switch (slot) {
                case 10 -> manager.openKitSelect(player, BotFightMode.SOLO);
                case 12 -> manager.openKitSelect(player, BotFightMode.ONE_V_TWO);
                case 14 -> manager.openKitSelect(player, BotFightMode.TWO_V_TWO);
                case 16 -> manager.openKitSelect(player, BotFightMode.THREE_V_THREE);
                case BACK_SLOT -> manager.openHub(player);
                default -> { }
            }
            return;
        }

        if (holder instanceof KitSelectHolder kitHolder) {
            KitMenuLayout.Category tabCategory = kitHolder.categoryTabs().get(slot);
            if (tabCategory != null) {
                manager.openKitSelect(player, kitHolder.mode(), tabCategory, 0);
                return;
            }
            Integer tabPage = kitHolder.pageTabs().get(slot);
            if (tabPage != null) {
                manager.openKitSelect(player, kitHolder.mode(), kitHolder.category(), tabPage);
                return;
            }
            if (slot == KIT_BACK_SLOT) {
                manager.openBotFights(player);
                return;
            }
            if (slot == KIT_CLOSE_SLOT) {
                player.closeInventory();
                return;
            }
            if (slot == KitMenuLayout.SLOT_PREV) {
                if (kitHolder.page() > 0) {
                    manager.openKitSelect(player, kitHolder.mode(), kitHolder.category(), kitHolder.page() - 1);
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_NEXT) {
                if (kitHolder.page() < kitHolder.totalPages() - 1) {
                    manager.openKitSelect(player, kitHolder.mode(), kitHolder.category(), kitHolder.page() + 1);
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_INFO) {
                return;
            }
            String kitId = kitHolder.kitSlots().get(slot);
            if (kitId != null) {
                manager.openTierSelect(player, kitHolder.mode(), kitId);
            }
            return;
        }

        if (holder instanceof TierSelectHolder tierHolder) {
            if (slot == TIER_BACK_SLOT) {
                manager.openKitSelect(player, tierHolder.mode());
                return;
            }
            int index = slot - 10;
            if (index >= 0 && index < TIERS.length) {
                player.closeInventory();
                manager.startBotFight(player, tierHolder.mode(), tierHolder.kitId(), TIERS[index]);
            }
            return;
        }

        if (holder instanceof DrillsHolder drillHolder) {
            if (slot < DrillCategory.values().length) {
                manager.openDrills(player, slot, drillHolder.hardMode());
                return;
            }
            if (slot == DRILL_BACK_SLOT) {
                manager.openHub(player);
                return;
            }
            if (slot == DRILL_HARD_SLOT) {
                manager.openDrills(player, drillHolder.categoryIndex(), !drillHolder.hardMode());
                return;
            }
            if (slot == DRILL_CLOSE_SLOT) {
                player.closeInventory();
                return;
            }
            String drillId = drillHolder.drillSlots().get(slot);
            DrillDefinition definition = DrillRegistry.byId(drillId);
            if (definition != null) {
                player.closeInventory();
                manager.startDrill(player, definition, drillHolder.hardMode());
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isPracticeHolder(event.getInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    private static Material fallbackKitIcon(String kitId) {
        return switch (kitId) {
            case "mace" -> Material.MACE;
            case "crystal" -> Material.END_CRYSTAL;
            case "spear" -> Material.TRIDENT;
            case "smp" -> Material.SHIELD;
            case "sword" -> Material.DIAMOND_SWORD;
            default -> Material.CHEST;
        };
    }

    private static Material tierMaterial(int index) {
        return switch (index) {
            case 0 -> Material.COAL;
            case 1 -> Material.IRON_INGOT;
            case 2 -> Material.GOLD_INGOT;
            case 3 -> Material.DIAMOND;
            case 4 -> Material.EMERALD;
            default -> Material.NETHERITE_INGOT;
        };
    }

    private static ItemStack backItem(String loreLine) {
        return item(Material.ARROW, "<yellow><bold>Back</bold></yellow>", List.of("<gray>" + loreLine + "</gray>"));
    }

    private static ItemStack item(Material material, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(name));
            List<Component> lore = new ArrayList<>();
            for (String line : loreLines) {
                lore.add(TextUtil.parse(line));
            }
            meta.lore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static void fill(Inventory inv, int size) {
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
}
