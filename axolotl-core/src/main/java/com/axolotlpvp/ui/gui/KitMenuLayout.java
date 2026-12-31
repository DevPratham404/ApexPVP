package com.axolotlpvp.ui.gui;

import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared category pagination for every kit-selection GUI.
 *
 * <p>Each category gets its own page(s). If a category grows beyond the
 * 28 display slots, extra pages are generated automatically, and the
 * Previous/Next arrow buttons move linearly across the whole category-book.</p>
 */
public final class KitMenuLayout {

    public static final int[] DISPLAY_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    public static final int PAGE_SIZE = DISPLAY_SLOTS.length;
    public static final int SLOT_PREV = 48;
    public static final int SLOT_INFO = 49;
    public static final int SLOT_NEXT = 50;

    public enum Category {
        CLASSIC(
                "classic",
                "Classic PvP",
                "<gradient:#FFAA00:#FF5555><bold>Classic PvP</bold></gradient>",
                Material.DIAMOND_SWORD,
                List.of("nodebuff", "netherite-pot", "debuff", "gapple", "classic", "vanilla",
                        "sword", "axe", "shield", "combo", "soup", "boxing", "sumo", "op"),
                List.of("classic-pvp", "pvp", "pot")),
        SMP_UHC(
                "smp",
                "SMP & UHC",
                "<gradient:#00FF88:#00AAFF><bold>SMP & UHC</bold></gradient>",
                Material.NETHERITE_CHESTPLATE,
                List.of("builduhc", "uhc", "hcf", "early-game", "late-game", "end-game",
                        "smp", "diamond-smp", "netherite-smp", "creeper", "cart", "insta-cart"),
                List.of("smp-uhc", "smp & uhc", "uhc", "smpuhc")),
        MACE_SPEAR(
                "mace",
                "Mace & Spear",
                "<gradient:#00FFAA:#00AAFF><bold>Mace & Spear</bold></gradient>",
                Material.MACE,
                List.of("mace", "spear", "spear-mace", "elytra-mace", "trident"),
                List.of("mace-spear", "mace & spear", "macespear")),
        CRYSTAL_ARCHERY(
                "crystal",
                "Crystal & Archery",
                "<gradient:#00FFAA:#00AAFF><bold>Crystal & Archery</bold></gradient>",
                Material.END_CRYSTAL,
                List.of("crystal", "anchor", "bow", "archer"),
                List.of("crystal-archery", "crystal & archery", "crystalarchery", "crystal-anchor", "archery")),
        OTHER(
                "other",
                "Other Kits",
                "<gradient:#00FFAA:#00AAFF><bold>Other Kits</bold></gradient>",
                Material.CHEST,
                List.of(),
                List.of("misc", "custom"));

        private final String key;
        private final String displayName;
        private final String title;
        private final Material icon;
        private final List<String> kitOrder;
        private final List<String> aliases;

        Category(@NotNull String key, @NotNull String displayName, @NotNull String title,
                 @NotNull Material icon, @NotNull List<String> kitOrder, @NotNull List<String> aliases) {
            this.key = key;
            this.displayName = displayName;
            this.title = title;
            this.icon = icon;
            this.kitOrder = kitOrder;
            this.aliases = aliases;
        }

        /** Canonical lowercase key stored in kits.yml (e.g. {@code "classic"}). */
        public String key() {
            return key;
        }

        public String displayName() {
            return displayName;
        }

        public String title() {
            return title;
        }

        public Material icon() {
            return icon;
        }

        public List<String> kitOrder() {
            return kitOrder;
        }

        int orderOf(@NotNull String kitId) {
            int idx = kitOrder.indexOf(kitId.toLowerCase(Locale.ROOT));
            return idx >= 0 ? idx : Integer.MAX_VALUE;
        }

        /** Resolves a category name, key or alias; {@code null}/unknown yields null. */
        @Nullable
        public static Category parse(@Nullable String raw) {
            if (raw == null) {
                return null;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT)
                    .replace('_', '-').replace(' ', '-');
            if (normalized.equals("auto") || normalized.equals("none")) {
                return null;
            }
            for (Category category : values()) {
                if (category.key.equals(normalized)) {
                    return category;
                }
                if (category.name().toLowerCase(Locale.ROOT).equals(normalized.replace('-', '_'))) {
                    return category;
                }
                for (String alias : category.aliases) {
                    if (alias.replace(' ', '-').replace('_', '-').equals(normalized)) {
                        return category;
                    }
                }
            }
            // Loose match: accept ids containing a distinctive keyword.
            if (normalized.contains("crystal") || normalized.contains("anchor") || normalized.contains("arch")) {
                return CRYSTAL_ARCHERY;
            }
            if (normalized.contains("mace") || normalized.contains("spear")) {
                return MACE_SPEAR;
            }
            if (normalized.contains("smp") || normalized.contains("uhc") || normalized.contains("hcf")) {
                return SMP_UHC;
            }
            if (normalized.contains("classic") || normalized.contains("pot") || normalized.contains("pvp")) {
                return CLASSIC;
            }
            return null;
        }
    }

    public static final class Page {
        private final @Nullable Category category;
        private final int categoryPage;
        private final int categoryPages;
        private final int totalInCategory;
        private final int categoryStartIndex;
        private final List<Kit> kits;

        Page(@Nullable Category category, int categoryPage, int categoryPages,
             int totalInCategory, int categoryStartIndex, @NotNull List<Kit> kits) {
            this.category = category;
            this.categoryPage = categoryPage;
            this.categoryPages = categoryPages;
            this.totalInCategory = totalInCategory;
            this.categoryStartIndex = categoryStartIndex;
            this.kits = List.copyOf(kits);
        }

        @Nullable
        public Category getCategory() {
            return category;
        }

        public int getCategoryPage() {
            return categoryPage;
        }

        public int getCategoryPages() {
            return categoryPages;
        }

        public int getTotalInCategory() {
            return totalInCategory;
        }

        public int getCategoryStartIndex() {
            return categoryStartIndex;
        }

        public List<Kit> getKits() {
            return kits;
        }

        public String categoryDisplayName() {
            return category == null ? "No Kits" : category.displayName();
        }

        public String categoryTitle() {
            return category == null ? "<gray><bold>No Kits Configured</bold></gray>" : category.title();
        }
    }

    private KitMenuLayout() {
    }

    public static @NotNull List<Page> buildPages(@NotNull Collection<Kit> kits) {
        Map<Category, List<Kit>> grouped = new EnumMap<>(Category.class);
        for (Kit kit : kits) {
            if (kit == null || kit.getId() == null) continue;
            Category category = categorize(kit);
            grouped.computeIfAbsent(category, ignored -> new ArrayList<>()).add(kit);
        }

        List<Page> pages = new ArrayList<>();
        for (Category category : Category.values()) {
            List<Kit> categoryKits = grouped.get(category);
            if (categoryKits == null || categoryKits.isEmpty()) continue;

            categoryKits.sort(Comparator
                    .comparingInt((Kit kit) -> category.orderOf(kit.getId()))
                    .thenComparing(kit -> kit.getId().toLowerCase(Locale.ROOT)));

            int total = categoryKits.size();
            int pageCount = Math.max(1, (int) Math.ceil(total / (double) PAGE_SIZE));
            for (int page = 0; page < pageCount; page++) {
                int from = page * PAGE_SIZE;
                int to = Math.min(total, from + PAGE_SIZE);
                pages.add(new Page(category, page, pageCount, total, from,
                        new ArrayList<>(categoryKits.subList(from, to))));
            }
        }

        if (pages.isEmpty()) {
            pages.add(new Page(null, 0, 1, 0, 0, List.of()));
        }
        return pages;
    }

    /**
     * Picks the menu category for a kit: an explicit {@code category} field
     * from kits.yml always wins, otherwise the built-in id ordering decides.
     */
    /**
     * Returns the pages belonging to one tab category, or a single empty page
     * when that category currently has no enabled kits.
     */
    @NotNull
    public static List<Page> pagesFor(@NotNull List<Page> pages, @NotNull Category category) {
        List<Page> result = new ArrayList<>();
        for (Page page : pages) {
            if (page.getCategory() == category) {
                result.add(page);
            }
        }
        if (result.isEmpty()) {
            result.add(new Page(category, 0, 1, 0, 0, List.of()));
        }
        return result;
    }

    /** First category (in tab order) that actually has at least one kit. */
    @NotNull
    public static Category firstPopulatedCategory(@NotNull List<Page> pages) {
        for (Page page : pages) {
            if (page.getCategory() != null && !page.getKits().isEmpty()) {
                return page.getCategory();
            }
        }
        return Category.CLASSIC;
    }

    public static @NotNull Category categorize(@NotNull Kit kit) {
        Category explicit = Category.parse(kit.getCategory());
        if (explicit != null) {
            return explicit;
        }
        return categorize(kit.getId());
    }

    public static @NotNull Category categorize(@NotNull String kitId) {
        String id = kitId.toLowerCase(Locale.ROOT);
        for (Category category : Category.values()) {
            if (category.kitOrder().contains(id)) {
                return category;
            }
        }
        return Category.OTHER;
    }

    /**
     * Normalizes a user-supplied category (key, display name or alias) to the
     * canonical lowercase key stored in kits.yml. Returns {@code null} for
     * blank or unrecognized input.
     */
    @Nullable
    public static String normalizeCategory(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Category category = Category.parse(raw);
        return category == null ? null : category.key();
    }

    /**
     * Human-readable list of accepted category names for command feedback/docs.
     */
    @NotNull
    public static String categoryKeys() {
        StringBuilder sb = new StringBuilder();
        for (Category category : Category.values()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(category.key());
        }
        return sb.toString();
    }

    public static int clampPage(int requestedPage, @NotNull List<Page> pages) {
        if (pages.isEmpty()) return 0;
        return Math.max(0, Math.min(requestedPage, pages.size() - 1));
    }

    /**
     * Places the Previous/Next arrows and category info item in the bottom row.
     */
    public static void placeNavigation(@NotNull Inventory inv, @NotNull List<Page> pages, int pageIndex) {
        int clamped = clampPage(pageIndex, pages);
        Page current = pages.get(clamped);

        inv.setItem(SLOT_PREV, navButton(clamped > 0,
                clamped > 0 ? pages.get(clamped - 1) : null, false));
        inv.setItem(SLOT_NEXT, navButton(clamped < pages.size() - 1,
                clamped < pages.size() - 1 ? pages.get(clamped + 1) : null, true));
        inv.setItem(SLOT_INFO, infoButton(current, clamped + 1, pages.size()));
    }

    private static @NotNull ItemStack navButton(boolean enabled, @Nullable Page target, boolean forward) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String base = forward ? "Next Page »" : "« Previous Page";
        if (enabled) {
            meta.displayName(TextUtil.parse("<yellow><bold>" + base + "</bold></yellow>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<gray>Go to <gold>" + (target == null ? "" : target.categoryDisplayName()) + "</gold>."));
            if (target != null && target.getCategoryPages() > 1) {
                lore.add(TextUtil.parse("<gray>Category page " + (target.getCategoryPage() + 1)
                        + " / " + target.getCategoryPages() + "</gray>"));
            }
            lore.add(TextUtil.parse("<dark_gray>Click to browse kits.</dark_gray>"));
            meta.lore(lore);
        } else {
            meta.displayName(TextUtil.parse("<dark_gray><bold>" + base + "</bold></dark_gray>"));
            meta.lore(List.of(TextUtil.parse(forward
                    ? "<gray>You are on the last page.</gray>"
                    : "<gray>You are on the first page.</gray>")));
        }
        item.setItemMeta(meta);
        return item;
    }

    private static @NotNull ItemStack infoButton(@NotNull Page page, int overallPage, int overallPages) {
        Category category = page.getCategory();
        ItemStack item = new ItemStack(category == null ? Material.BARRIER : Material.BOOK);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        StringBuilder title = new StringBuilder(page.categoryTitle());
        if (page.getCategoryPages() > 1) {
            title.append(" <gray>(").append(page.getCategoryPage() + 1)
                    .append("/").append(page.getCategoryPages()).append(")</gray>");
        }
        meta.displayName(TextUtil.parse(title.toString()));

        List<Component> lore = new ArrayList<>();
        lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
        if (category != null) {
            lore.add(TextUtil.parse("<gray>Category: <gold>" + category.displayName() + "</gold>"));
            int first = page.getCategoryStartIndex() + 1;
            int last = page.getCategoryStartIndex() + page.getKits().size();
            lore.add(TextUtil.parse("<gray>Showing: <white>" + first + "-" + last
                    + "</white> of <white>" + page.getTotalInCategory() + "</white> kits</gray>"));
        } else {
            lore.add(TextUtil.parse("<gray>No enabled kits are available.</gray>"));
        }
        lore.add(TextUtil.parse("<gray>Category page: <yellow>" + (page.getCategoryPage() + 1)
                + "</yellow> / <yellow>" + page.getCategoryPages() + "</yellow></gray>"));
        lore.add(TextUtil.parse("<gray>Book page: <yellow>" + overallPage + "</yellow> / <yellow>"
                + overallPages + "</yellow></gray>"));
        lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
        lore.add(TextUtil.parse("<gray>Use the arrow buttons to move</gray>"));
        lore.add(TextUtil.parse("<gray>between kit categories and pages.</gray>"));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
