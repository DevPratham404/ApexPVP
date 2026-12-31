package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.ArmorTrimSelection;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitArmorTrims;
import com.axolotlpvp.kit.KitArmorTrims.ArmorPiece;
import com.axolotlpvp.profile.PlayerProfile;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Per-player armor trim picker with a kit-specific armor flow:
 * armor piece → trim material → trim pattern → back to armor pieces, with
 * explicit Save and Reset to Default actions on the armor piece screen.
 *
 * <p>Iron rank or above is required both to open the picker and to save a selection.
 * Changes are drafted in the holder and only written to the profile when Save is
 * clicked; Reset to Default clears the kit's saved trims immediately.</p>
 */
public class ArmorTrimGUI implements Listener {

    public enum Stage { ARMOR, MATERIAL, PATTERN }

    public static final class ArmorTrimGUIHolder implements InventoryHolder {
        private final String kitId;
        private final Stage stage;
        @Nullable
        private final ArmorPiece selectedPiece;
        @Nullable
        private final String pendingMaterial;
        private final EnumMap<ArmorPiece, ArmorTrimSelection> draft;
        private final Map<Integer, String> slotKeys;
        private Inventory inventory;

        public ArmorTrimGUIHolder(@NotNull String kitId, @NotNull Stage stage,
                                  @Nullable ArmorPiece selectedPiece,
                                  @Nullable String pendingMaterial,
                                  @NotNull Map<ArmorPiece, ArmorTrimSelection> draft,
                                  @NotNull Map<Integer, String> slotKeys) {
            this.kitId = Objects.requireNonNull(kitId, "kitId cannot be null");
            this.stage = Objects.requireNonNull(stage, "stage cannot be null");
            this.selectedPiece = selectedPiece;
            this.pendingMaterial = pendingMaterial;
            this.draft = new EnumMap<>(ArmorPiece.class);
            if (draft != null) {
                this.draft.putAll(draft);
            }
            // Keep the caller's map by reference: material/pattern screens populate
            // slot keys after constructing the holder.
            this.slotKeys = slotKeys;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @NotNull
        public String getKitId() {
            return kitId;
        }

        @NotNull
        public Stage getStage() {
            return stage;
        }

        @Nullable
        public ArmorPiece getSelectedPiece() {
            return selectedPiece;
        }

        @Nullable
        public String getPendingMaterial() {
            return pendingMaterial;
        }

        @NotNull
        public EnumMap<ArmorPiece, ArmorTrimSelection> getDraft() {
            return draft;
        }

        @Nullable
        public String keyAt(int slot) {
            return slotKeys.get(slot);
        }
    }

    /** Helmet, chestplate, leggings, boots in display order. */
    private static final ArmorPiece[] ARMOR_ORDER = {
            ArmorPiece.HELMET, ArmorPiece.CHESTPLATE, ArmorPiece.LEGGINGS, ArmorPiece.BOOTS
    };
    private static final int[] ARMOR_SLOTS = {20, 21, 23, 24};
    private static final int[] MATERIAL_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22};
    private static final int[] PATTERN_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31};

    private static final int SLOT_INFO = 4;
    private static final int SLOT_BACK = 45;
    private static final int SLOT_RESET = 45;
    private static final int SLOT_CLEAR_PIECE = 48;
    private static final int SLOT_SAVE = 49;
    private static final int SLOT_CLOSE = 53;

    private final AxolotlPvPPlugin plugin;

    public ArmorTrimGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
    }

    public void open(@NotNull Player player, @NotNull Kit kit) {
        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(player, "<red>Profile data not loaded.");
            return;
        }
        if (!ArmorTrimSelection.canUseTrims(profile.getRank())) {
            TextUtil.sendPrefixed(player, "<red>Armor trims are only available to <gold>Iron</gold> rank and above.");
            return;
        }
        KitArmorTrims existing = KitArmorTrims.deserialize(profile.getArmorTrim(kit.getId()));
        EnumMap<ArmorPiece, ArmorTrimSelection> draft = new EnumMap<>(ArmorPiece.class);
        draft.putAll(existing.asMap());
        openArmorMenu(player, kit, draft);
    }

    // ------------------------------------------------------------------
    // Armor piece selection screen (main menu)
    // ------------------------------------------------------------------

    private void openArmorMenu(@NotNull Player player, @NotNull Kit kit,
                               @NotNull Map<ArmorPiece, ArmorTrimSelection> draft) {
        ArmorTrimGUIHolder holder = new ArmorTrimGUIHolder(kit.getId(), Stage.ARMOR, null, null,
                draft, Map.of());
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.parse("<dark_gray>Armor Trims » <yellow>Choose Armor Piece</yellow>"));
        holder.setInventory(inv);
        fill(inv);

        // Info button
        ItemStack info = kit.getIcon();
        ItemMeta infoMeta = info.getItemMeta();
        if (infoMeta != null) {
            infoMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>" + kit.getDisplayName() + "</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Customize armor trims for each piece</gray>"));
            lore.add(TextUtil.parse("<gray>of this kit's armor. Iron rank or above.</gray>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Trimmed pieces: <yellow>" + countTrimmed(kit, draft) + "/"
                    + countArmorPieces(kit) + "</yellow>"));
            lore.add(TextUtil.parse("<yellow>Pick an armor piece below to begin.</yellow>"));
            infoMeta.lore(lore);
            info.setItemMeta(infoMeta);
        }
        inv.setItem(SLOT_INFO, info);

        // Actual kit armor pieces with the draft trim previewed
        ItemStack[] kitArmor = kit.getArmorContents();
        for (int i = 0; i < ARMOR_ORDER.length; i++) {
            ArmorPiece piece = ARMOR_ORDER[i];
            ItemStack base = piece.getArmorSlot() < kitArmor.length ? kitArmor[piece.getArmorSlot()] : null;
            ArmorTrimSelection selection = draft.get(piece);
            int slot = ARMOR_SLOTS[i];

            if (base == null || base.getType().isAir()) {
                ItemStack placeholder = item(Material.GRAY_STAINED_GLASS_PANE,
                        "<gray>" + piece.getDisplayName() + " <dark_gray>(not in this kit)</dark_gray>",
                        List.of(TextUtil.parse("<red>This kit has no " + piece.getDisplayName().toLowerCase(Locale.ROOT) + ".</red>")));
                inv.setItem(slot, placeholder);
                continue;
            }

            ItemStack display = ArmorTrimSelection.applyToItem(base, selection);
            if (display == null) display = base.clone();
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse("<yellow><bold>" + piece.getDisplayName() + "</bold></yellow>"));
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                if (selection != null) {
                    lore.add(TextUtil.parse("<gray>Trim: <gold>" + capitalize(selection.material())
                            + "</gold> / <gold>" + capitalize(selection.pattern()) + "</gold>"));
                } else {
                    lore.add(TextUtil.parse("<gray>Trim: <red>Default (none)</red>"));
                }
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<green>Click to choose material & pattern</green>"));
                meta.lore(lore);
                display.setItemMeta(meta);
            }
            inv.setItem(slot, display);
        }

        // Reset to Default
        inv.setItem(SLOT_RESET, item(Material.BARRIER, "<red><bold>RESET TO DEFAULT</bold></red>", List.of(
                TextUtil.parse("<gray>Removes all saved trims for this kit.</gray>"),
                TextUtil.parse("<yellow>Click to reset every piece</yellow>"))));

        // Save
        inv.setItem(SLOT_SAVE, item(Material.EMERALD_BLOCK, "<green><bold>SAVE CHANGES</bold></green>", List.of(
                TextUtil.parse("<gray>Save your trims for <gold>" + kit.getDisplayName() + "</gold>.</gray>"),
                TextUtil.parse("<gray>Pieces trimmed: <yellow>" + countTrimmed(kit, draft) + "</yellow>"),
                TextUtil.parse("<green>Click to save and close</green>"))));

        // Close / discard
        inv.setItem(SLOT_CLOSE, item(Material.ARROW, "<yellow>Close</yellow>", List.of(
                TextUtil.parse("<gray>Close without saving unsaved changes.</gray>"))));

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------
    // Material selection screen
    // ------------------------------------------------------------------

    private void openMaterial(@NotNull Player player, @NotNull Kit kit,
                              @NotNull ArmorPiece piece,
                              @NotNull Map<ArmorPiece, ArmorTrimSelection> draft) {
        List<String> materials = ArmorTrimSelection.availableMaterials();
        Map<Integer, String> slotKeys = new HashMap<>();
        ArmorTrimGUIHolder holder = new ArmorTrimGUIHolder(kit.getId(), Stage.MATERIAL, piece, null, draft, slotKeys);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.parse("<dark_gray>Armor Trim » <yellow>Material</yellow> » " + piece.getDisplayName()));
        holder.setInventory(inv);
        fill(inv);

        ArmorTrimSelection current = draft.get(piece);
        for (int i = 0; i < materials.size() && i < MATERIAL_SLOTS.length; i++) {
            String key = materials.get(i);
            int slot = MATERIAL_SLOTS[i];
            slotKeys.put(slot, key);
            inv.setItem(slot, materialButton(key, current));
        }

        inv.setItem(SLOT_INFO, item(Material.PAPER,
                "<gold><bold>" + piece.getDisplayName() + "</bold></gold>",
                List.of(
                        TextUtil.parse("<gray>Step 1 of 2: choose a trim material.</gray>"),
                        current == null
                                ? TextUtil.parse("<gray>Current: <red>Default (no trim)</red>")
                                : TextUtil.parse("<gray>Current: <gold>" + capitalize(current.material())
                                + "</gold> / <gold>" + capitalize(current.pattern()) + "</gold>"))));

        inv.setItem(SLOT_BACK, item(Material.ARROW, "<yellow>« Back to Armor Pieces</yellow>",
                List.of(TextUtil.parse("<gray>Return without changing this piece.</gray>"))));
        if (current != null) {
            inv.setItem(SLOT_CLEAR_PIECE, item(Material.BARRIER, "<red>Clear this piece's trim</red>",
                    List.of(TextUtil.parse("<gray>Removes the trim from " + piece.getDisplayName().toLowerCase(Locale.ROOT) + ".</gray>"))));
        }
        inv.setItem(SLOT_CLOSE, item(Material.GRAY_DYE, "<yellow>Close</yellow>",
                List.of(TextUtil.parse("<gray>Unsaved changes are discarded.</gray>"))));

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------
    // Pattern selection screen
    // ------------------------------------------------------------------

    private void openPattern(@NotNull Player player, @NotNull Kit kit,
                             @NotNull ArmorPiece piece, @NotNull String material,
                             @NotNull Map<ArmorPiece, ArmorTrimSelection> draft) {
        List<String> patterns = ArmorTrimSelection.availablePatterns();
        Map<Integer, String> slotKeys = new HashMap<>();
        ArmorTrimGUIHolder holder = new ArmorTrimGUIHolder(kit.getId(), Stage.PATTERN, piece, material, draft, slotKeys);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.parse("<dark_gray>Armor Trim » <yellow>Pattern</yellow> » " + piece.getDisplayName()));
        holder.setInventory(inv);
        fill(inv);

        ArmorTrimSelection current = draft.get(piece);
        for (int i = 0; i < patterns.size() && i < PATTERN_SLOTS.length; i++) {
            String key = patterns.get(i);
            int slot = PATTERN_SLOTS[i];
            slotKeys.put(slot, key);
            inv.setItem(slot, patternButton(key, material, current));
        }

        inv.setItem(SLOT_INFO, item(Material.PAPER,
                "<gold><bold>" + piece.getDisplayName() + "</bold></gold>",
                List.of(
                        TextUtil.parse("<gray>Step 2 of 2: choose a trim pattern.</gray>"),
                        TextUtil.parse("<gray>Material: <gold>" + capitalize(material) + "</gold>"),
                        TextUtil.parse("<gray>Clicking a pattern returns you to the armor piece menu.</gray>"))));

        inv.setItem(SLOT_BACK, item(Material.ARROW, "<yellow>« Back to Materials</yellow>",
                List.of(TextUtil.parse("<gray>Choose a different material.</gray>"))));
        if (current != null) {
            inv.setItem(SLOT_CLEAR_PIECE, item(Material.BARRIER, "<red>Clear this piece's trim</red>",
                    List.of(TextUtil.parse("<gray>Removes the trim from " + piece.getDisplayName().toLowerCase(Locale.ROOT) + ".</gray>"))));
        }
        inv.setItem(SLOT_CLOSE, item(Material.GRAY_DYE, "<yellow>Close</yellow>",
                List.of(TextUtil.parse("<gray>Unsaved changes are discarded.</gray>"))));

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------
    // Click handling
    // ------------------------------------------------------------------

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ArmorTrimGUIHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) {
            return;
        }

        Kit kit = plugin.getKitManager().getKit(holder.getKitId());
        if (kit == null) {
            player.closeInventory();
            TextUtil.sendPrefixed(player, "<red>That kit is no longer available.");
            return;
        }
        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null || !ArmorTrimSelection.canUseTrims(profile.getRank())) {
            TextUtil.sendPrefixed(player, "<red>Armor trims are only available to <gold>Iron</gold> rank and above.");
            player.closeInventory();
            return;
        }

        switch (holder.getStage()) {
            case ARMOR -> handleArmorClick(player, kit, holder, slot);
            case MATERIAL -> handleMaterialClick(player, kit, holder, slot);
            case PATTERN -> handlePatternClick(player, kit, holder, slot);
        }
    }

    private void handleArmorClick(@NotNull Player player, @NotNull Kit kit,
                                  @NotNull ArmorTrimGUIHolder holder, int slot) {
        if (slot == SLOT_CLOSE) {
            player.closeInventory();
            return;
        }
        if (slot == SLOT_RESET) {
            holder.getDraft().clear();
            plugin.getProfileManager().resetArmorTrim(player.getUniqueId(), kit.getId());
            playSound(player, Sound.BLOCK_ANVIL_USE, 0.8f, 1.2f);
            TextUtil.sendPrefixed(player, "<yellow>Armor trims reset to default for <gold>"
                    + kit.getDisplayName() + "</gold>.");
            openArmorMenu(player, kit, holder.getDraft());
            return;
        }
        if (slot == SLOT_SAVE) {
            save(player, kit, holder.getDraft());
            return;
        }

        ArmorPiece piece = pieceAtArmorSlot(slot);
        if (piece == null) {
            return;
        }
        ItemStack[] kitArmor = kit.getArmorContents();
        ItemStack base = piece.getArmorSlot() < kitArmor.length ? kitArmor[piece.getArmorSlot()] : null;
        if (base == null || base.getType().isAir()) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            TextUtil.sendPrefixed(player, "<red>This kit has no " + piece.getDisplayName().toLowerCase(Locale.ROOT) + " to trim.");
            return;
        }
        playSound(player, Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
        openMaterial(player, kit, piece, holder.getDraft());
    }

    private void handleMaterialClick(@NotNull Player player, @NotNull Kit kit,
                                     @NotNull ArmorTrimGUIHolder holder, int slot) {
        ArmorPiece piece = holder.getSelectedPiece();
        if (piece == null) {
            openArmorMenu(player, kit, holder.getDraft());
            return;
        }
        if (slot == SLOT_CLOSE) {
            player.closeInventory();
            return;
        }
        if (slot == SLOT_BACK) {
            playSound(player, Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            openArmorMenu(player, kit, holder.getDraft());
            return;
        }
        if (slot == SLOT_CLEAR_PIECE) {
            holder.getDraft().remove(piece);
            playSound(player, Sound.BLOCK_ANVIL_USE, 0.7f, 1.2f);
            TextUtil.sendPrefixed(player, "<yellow>" + piece.getDisplayName() + " trim cleared. Choose another piece or click <gold>Save Changes</gold>.");
            openArmorMenu(player, kit, holder.getDraft());
            return;
        }
        String key = holder.keyAt(slot);
        if (key == null) {
            return;
        }
        playSound(player, Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
        openPattern(player, kit, piece, key, holder.getDraft());
    }

    private void handlePatternClick(@NotNull Player player, @NotNull Kit kit,
                                    @NotNull ArmorTrimGUIHolder holder, int slot) {
        ArmorPiece piece = holder.getSelectedPiece();
        if (piece == null) {
            openArmorMenu(player, kit, holder.getDraft());
            return;
        }
        if (slot == SLOT_CLOSE) {
            player.closeInventory();
            return;
        }
        if (slot == SLOT_BACK) {
            playSound(player, Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            openMaterial(player, kit, piece, holder.getDraft());
            return;
        }
        if (slot == SLOT_CLEAR_PIECE) {
            holder.getDraft().remove(piece);
            playSound(player, Sound.BLOCK_ANVIL_USE, 0.7f, 1.2f);
            TextUtil.sendPrefixed(player, "<yellow>" + piece.getDisplayName() + " trim cleared. Choose another piece or click <gold>Save Changes</gold>.");
            openArmorMenu(player, kit, holder.getDraft());
            return;
        }
        String patternKey = holder.keyAt(slot);
        String material = holder.getPendingMaterial();
        if (patternKey == null || material == null) {
            return;
        }
        ArmorTrimSelection selection = new ArmorTrimSelection(material, patternKey);
        if (!selection.isValid()) {
            TextUtil.sendPrefixed(player, "<red>That trim combination is not available.");
            return;
        }
        holder.getDraft().put(piece, selection);
        playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
        TextUtil.sendPrefixed(player, "<green>" + piece.getDisplayName() + " trim set to <gold>"
                + capitalize(selection.material()) + "</gold> / <gold>" + capitalize(selection.pattern())
                + "</gold>. Pick another armor piece or click <yellow>Save Changes</yellow>.");
        openArmorMenu(player, kit, holder.getDraft());
    }

    private void save(@NotNull Player player, @NotNull Kit kit,
                      @NotNull Map<ArmorPiece, ArmorTrimSelection> draft) {
        PlayerProfile profile = plugin.getProfileManager().getProfile(player.getUniqueId());
        if (profile == null) {
            TextUtil.sendPrefixed(player, "<red>Profile data not loaded.");
            player.closeInventory();
            return;
        }
        KitArmorTrims result = new KitArmorTrims(draft);
        if (result.isEmpty()) {
            plugin.getProfileManager().resetArmorTrim(player.getUniqueId(), kit.getId());
        } else {
            profile.setArmorTrim(kit.getId(), result.serialize());
            plugin.getProfileManager().saveProfile(profile);
        }
        playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        if (result.isEmpty()) {
            TextUtil.sendPrefixed(player, "<green>Saved <gold>" + kit.getDisplayName()
                    + "</gold> armor trims: <yellow>Default (no trims)</yellow>.");
        } else {
            TextUtil.sendPrefixed(player, "<green>Saved armor trims for <gold>" + kit.getDisplayName()
                    + "</gold> (<yellow>" + result.size() + "</yellow> piece"
                    + (result.size() == 1 ? "" : "s") + " trimmed).");
        }
        player.closeInventory();
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ArmorTrimGUIHolder) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    @Nullable
    private static ArmorPiece pieceAtArmorSlot(int slot) {
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            if (ARMOR_SLOTS[i] == slot) {
                return ARMOR_ORDER[i];
            }
        }
        return null;
    }

    private static int countTrimmed(@NotNull Kit kit, @NotNull Map<ArmorPiece, ArmorTrimSelection> draft) {
        ItemStack[] kitArmor = kit.getArmorContents();
        int count = 0;
        for (ArmorPiece piece : ArmorPiece.values()) {
            if (!draft.containsKey(piece)) continue;
            ItemStack base = piece.getArmorSlot() < kitArmor.length ? kitArmor[piece.getArmorSlot()] : null;
            if (base != null && !base.getType().isAir()) {
                count++;
            }
        }
        return count;
    }

    private static int countArmorPieces(@NotNull Kit kit) {
        ItemStack[] kitArmor = kit.getArmorContents();
        int count = 0;
        for (ItemStack item : kitArmor) {
            if (item != null && !item.getType().isAir()) count++;
        }
        return count;
    }

    private static ItemStack materialButton(@NotNull String key, @Nullable ArmorTrimSelection current) {
        Material icon = switch (key) {
            case "amethyst" -> Material.AMETHYST_SHARD;
            case "copper" -> Material.COPPER_INGOT;
            case "diamond" -> Material.DIAMOND;
            case "emerald" -> Material.EMERALD;
            case "gold" -> Material.GOLD_INGOT;
            case "iron" -> Material.IRON_INGOT;
            case "lapis" -> Material.LAPIS_LAZULI;
            case "netherite" -> Material.NETHERITE_INGOT;
            case "quartz" -> Material.QUARTZ;
            case "redstone" -> Material.REDSTONE;
            case "resin" -> Material.RESIN_BRICK;
            default -> Material.PAPER;
        };
        List<Component> lore = new ArrayList<>();
        if (current != null && current.material().equals(key)) {
            lore.add(TextUtil.parse("<green>Currently selected material for this piece</green>"));
        }
        lore.add(TextUtil.parse("<gray>Click to choose a pattern.</gray>"));
        return item(icon, "<yellow><bold>" + capitalize(key) + "</bold></yellow>", lore);
    }

    private static ItemStack patternButton(@NotNull String key, @NotNull String material,
                                           @Nullable ArmorTrimSelection current) {
        Material icon = Material.matchMaterial(key.toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE");
        if (icon == null) icon = Material.PAPER;
        List<Component> lore = new ArrayList<>();
        lore.add(TextUtil.parse("<gray>Material: <gold>" + capitalize(material) + "</gold>"));
        if (current != null && current.material().equals(material) && current.pattern().equals(key)) {
            lore.add(TextUtil.parse("<green>Currently selected pattern for this piece</green>"));
        }
        lore.add(TextUtil.parse("<green>Click to apply this trim and return to armor pieces.</green>"));
        return item(icon, "<yellow><bold>" + capitalize(key) + "</bold></yellow>", lore);
    }

    private static ItemStack item(Material material, String name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse(name));
            meta.lore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static void fill(Inventory inv) {
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane);
        }
    }

    private static String capitalize(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }

    private static void playSound(@NotNull Player player, @NotNull Sound sound, float volume, float pitch) {
        try {
            player.playSound(player.getLocation(), sound, volume, pitch);
        } catch (Throwable ignored) {
        }
    }
}
