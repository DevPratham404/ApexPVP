package com.axolotlpvp.ui.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.bot.BotDifficulty;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.types.BotMatch;
import com.axolotlpvp.match.types.TeamPracticeMatch;
import com.axolotlpvp.party.Party;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Practice hub GUI mirroring the ranked matchmaking flow:
 * mode (solo/team) → kit → bot difficulty → match.
 */
public class PracticeMenuGUI implements Listener {

    public static final class PracticeMenuHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    public static final class PracticeKitSelectHolder implements InventoryHolder {
        private final boolean team;
        private final int page;
        private final int totalPages;
        private Inventory inventory;

        public PracticeKitSelectHolder(boolean team) {
            this(team, 0, 1);
        }

        public PracticeKitSelectHolder(boolean team, int page, int totalPages) {
            this.team = team;
            this.page = Math.max(0, page);
            this.totalPages = Math.max(1, totalPages);
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        public boolean isTeam() {
            return team;
        }

        public int getPage() {
            return page;
        }

        public int getTotalPages() {
            return totalPages;
        }
    }

    public static final class PracticeDifficultyHolder implements InventoryHolder {
        private final boolean team;
        private final String kitId;
        private Inventory inventory;

        public PracticeDifficultyHolder(boolean team, @NotNull String kitId) {
            this.team = team;
            this.kitId = kitId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        public boolean isTeam() {
            return team;
        }

        public String getKitId() {
            return kitId;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final NamespacedKey kitKey;
    private final NamespacedKey difficultyKey;

    public PracticeMenuGUI(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.kitKey = new NamespacedKey(plugin, "practice_kit_id");
        this.difficultyKey = new NamespacedKey(plugin, "practice_difficulty");
    }

    public void open(@NotNull Player player) {
        PracticeMenuHolder holder = new PracticeMenuHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.parse("<dark_gray>Practice Bot Arena"));
        holder.setInventory(inv);
        fill(inv, 27);

        double fee = practiceFee();
        boolean economyEnabled = plugin.getConfig() == null
                || plugin.getConfig().getBoolean("practice.economy.enabled", true);

        ItemStack info = new ItemStack(Material.NETHER_STAR);
        ItemMeta infoMeta = info.getItemMeta();
        if (infoMeta != null) {
            infoMeta.displayName(TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>Practice vs Bots</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Fight VexBot practice bots to warm up</gray>"));
            lore.add(TextUtil.parse("<gray>before jumping into ranked queues.</gray>"));
            lore.add(TextUtil.parse(""));
            lore.add(TextUtil.parse("<gray>Difficulties: <green>Easy</green> <yellow>Medium</yellow> <red>Hard</red> <dark_red>Hacker</dark_red>"));
            lore.add(TextUtil.parse("<gray>Entry fee: " + (economyEnabled && fee > 0
                    ? "<gold>" + String.format("%.2f", fee) + " coins</gold>"
                    : "<green>Free</green>")));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Pick a mode below to begin.</gray>"));
            infoMeta.lore(lore);
            info.setItemMeta(infoMeta);
        }
        inv.setItem(4, info);

        ItemStack solo = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta soloMeta = solo.getItemMeta();
        if (soloMeta != null) {
            soloMeta.displayName(TextUtil.parse("<gradient:#FFAA00:#FF5555><bold>Solo Practice (1v1)</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Fight one practice bot in a</gray>"));
            lore.add(TextUtil.parse("<gray>private arena with your chosen kit.</gray>"));
            lore.add(TextUtil.parse(""));
            lore.add(TextUtil.parse("<gray>Opponents: <yellow>1 bot</yellow>"));
            lore.add(TextUtil.parse("<gray>Next: <aqua>Choose kit → difficulty</aqua>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Start Solo Practice</yellow>"));
            soloMeta.lore(lore);
            solo.setItemMeta(soloMeta);
        }
        inv.setItem(11, solo);

        ItemStack team = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta teamMeta = team.getItemMeta();
        if (teamMeta != null) {
            teamMeta.displayName(TextUtil.parse("<gradient:#00FF88:#00AAFF><bold>Team Practice (Party vs Bots)</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>Bring your party into a bot</gray>"));
            lore.add(TextUtil.parse("<gray>scrimmage with a full enemy team.</gray>"));
            lore.add(TextUtil.parse(""));
            lore.add(TextUtil.parse("<gray>Your side: <yellow>Party of 2-4</yellow>"));
            lore.add(TextUtil.parse("<gray>Opponents: <red>4-5 practice bots</red>"));
            lore.add(TextUtil.parse("<gray>Requires: <yellow>Party leader</yellow>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Start Team Practice</yellow>"));
            teamMeta.lore(lore);
            team.setItemMeta(teamMeta);
        }
        inv.setItem(15, team);

        player.openInventory(inv);
    }

    public void openKitSelector(@NotNull Player player, boolean team) {
        openKitSelector(player, team, 0);
    }

    private void openKitSelector(@NotNull Player player, boolean team, int requestedPage) {
        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(plugin.getKitManager().getEnabledKits());
        int pageIndex = KitMenuLayout.clampPage(requestedPage, pages);
        KitMenuLayout.Page page = pages.get(pageIndex);
        int size = 54;

        PracticeKitSelectHolder holder = new PracticeKitSelectHolder(team, pageIndex, pages.size());
        String base = team ? "Team Practice » Select Kit" : "Solo Practice » Select Kit";
        String title = "<dark_gray>" + base + " » " + page.categoryTitle();
        Inventory inv = Bukkit.createInventory(holder, size, TextUtil.parse(title));
        holder.setInventory(inv);
        fill(inv, size);
        KitMenuLayout.placeNavigation(inv, pages, pageIndex);

        int slotIdx = 0;
        for (Kit kit : page.getKits()) {
            if (slotIdx >= KitMenuLayout.DISPLAY_SLOTS.length) break;
            int targetSlot = KitMenuLayout.DISPLAY_SLOTS[slotIdx++];

            ItemStack item = kit.getIcon().clone();
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(kit.getDisplayName()));
                List<Component> lore = new ArrayList<>();
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<gray>Category: <gold>" + page.categoryDisplayName() + "</gold>"));
                lore.add(TextUtil.parse("<gray>Mode: <yellow>" + (kit.getRules().sumoMode() ? "Sumo" : (kit.getRules().comboMode() ? "Combo" : "Standard")) + "</yellow>"));
                lore.add(TextUtil.parse("<gray>Building: " + (kit.getRules().allowBuild() ? "<green>Yes</green>" : "<red>No</red>")));
                lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
                lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Choose Bot Difficulty</yellow>"));
                meta.lore(lore);
                meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, kit.getId());
                item.setItemMeta(meta);
            }
            inv.setItem(targetSlot, item);
        }

        player.openInventory(inv);
    }

    public void openDifficultySelector(@NotNull Player player, boolean team, @NotNull String kitId) {
        PracticeDifficultyHolder holder = new PracticeDifficultyHolder(team, kitId);
        String title = team ? "<dark_gray>Team Practice » Bot Difficulty" : "<dark_gray>Solo Practice » Bot Difficulty";
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.parse(title));
        holder.setInventory(inv);
        fill(inv, 27);

        BotDifficulty[] difficulties = {BotDifficulty.EASY, BotDifficulty.MEDIUM, BotDifficulty.HARD, BotDifficulty.HACKER};
        int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < difficulties.length; i++) {
            inv.setItem(slots[i], difficultyItem(difficulties[i]));
        }

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(TextUtil.parse("<yellow><bold>Back</bold></yellow>"));
            backMeta.lore(List.of(TextUtil.parse("<gray>Return to the practice hub.</gray>")));
            back.setItemMeta(backMeta);
        }
        inv.setItem(22, back);

        player.openInventory(inv);
    }

    private ItemStack difficultyItem(@NotNull BotDifficulty difficulty) {
        Material material = switch (difficulty) {
            case EASY -> Material.WOODEN_SWORD;
            case MEDIUM -> Material.IRON_SWORD;
            case HARD -> Material.DIAMOND_SWORD;
            case HACKER -> Material.NETHERITE_SWORD;
        };
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>" + difficulty.getDisplayName() + " Bot</bold></gold>"));
            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<gray>CPS: <yellow>" + difficulty.getMinCps() + "-" + difficulty.getMaxCps() + "</yellow>"));
            lore.add(TextUtil.parse("<gray>Reach: <yellow>" + String.format("%.1f", difficulty.getReachLimit()) + " blocks</yellow>"));
            lore.add(TextUtil.parse("<gray>Heals below: <yellow>" + String.format("%.1f", difficulty.getHealHpThreshold()) + " HP</yellow>"));
            lore.add(TextUtil.parse("<dark_gray>──────────────────────────────</dark_gray>"));
            lore.add(TextUtil.parse("<green><bold>CLICK</bold></green> <yellow>» Start Practice</yellow>"));
            meta.lore(lore);
            meta.getPersistentDataContainer().set(difficultyKey, PersistentDataType.STRING, difficulty.name());
            item.setItemMeta(meta);
        }
        return item;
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

    /**
     * Starts a solo practice match. Shared by the GUI and the legacy
     * {@code /practice <kit> [difficulty]} fast path.
     */
    public boolean startSoloPractice(@NotNull Player player,
                                     @NotNull Kit kit,
                                     @NotNull BotDifficulty difficulty) {
        if (!plugin.isVexBotAvailable()) {
            TextUtil.sendPrefixed(player, "<red>Practice Bot combat is currently unavailable (VexBot is required).");
            return false;
        }
        if (plugin.getMatchManager().isInMatch(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a match!");
            return false;
        }
        if (plugin.getQueueManager().isInQueue(player.getUniqueId())) {
            TextUtil.sendPrefixed(player, "<red>You must leave the matchmaking queue before starting practice.");
            return false;
        }

        ArenaInstance arena = plugin.getArenaManager().findAvailableInstanceForKit(kit.getId());
        if (arena == null) {
            TextUtil.sendPrefixed(player, "<yellow>No arenas are currently available for this kit. Auto-scaling instance, please try again in a moment...");
            return false;
        }

        if (!chargeEntry(player, practiceFee())) {
            return false;
        }

        BotMatch match = new BotMatch(plugin, arena, kit, player, difficulty.name());
        plugin.getMatchManager().registerMatch(match);
        match.start();

        TextUtil.sendPrefixed(player, "<green>Practice match against a <gold>" + difficulty.getDisplayName() + "</gold> bot started!");
        return true;
    }

    /**
     * Starts a party-vs-bots match. Every online party member is charged the practice
     * fee up front; if any withdrawal fails, earlier charges are refunded.
     */
    public boolean startTeamPractice(@NotNull Player leader,
                                     @NotNull Kit kit,
                                     @NotNull BotDifficulty difficulty) {
        if (!plugin.isCitizensAvailable()) {
            TextUtil.sendPrefixed(leader, "<red>Practice Bot combat is currently unavailable (Citizens 2 API is required).");
            return false;
        }

        Party party = plugin.getPartyManager().getParty(leader);
        if (party == null) {
            TextUtil.sendPrefixed(leader, "<red>You need to be in a party to start Team Practice! Create one with <yellow>/team create</yellow>.");
            return false;
        }
        if (!party.isLeader(leader.getUniqueId())) {
            TextUtil.sendPrefixed(leader, "<red>Only the party leader can start Team Practice.");
            return false;
        }
        if (party.getSize() < 2 || party.getSize() > 4) {
            TextUtil.sendPrefixed(leader, "<red>Team Practice requires a party of 2 to 4 players (your party has " + party.getSize() + ").");
            return false;
        }

        List<Player> members = new ArrayList<>();
        for (var uuid : party.getMembers()) {
            Player online = Bukkit.getPlayer(uuid);
            if (online == null || !online.isOnline()) continue;
            if (plugin.getMatchManager().isInMatch(online)) {
                TextUtil.sendPrefixed(leader, "<red>" + online.getName() + " is already in a match!");
                return false;
            }
            if (plugin.getQueueManager().isInQueue(uuid)) {
                TextUtil.sendPrefixed(leader, "<red>" + online.getName() + " is still in the matchmaking queue. Leave the queue first.");
                return false;
            }
            members.add(online);
        }
        if (members.size() < 2) {
            TextUtil.sendPrefixed(leader, "<red>At least 2 online party members are required for Team Practice.");
            return false;
        }

        ArenaInstance arena = plugin.getArenaManager().findAvailableInstanceForKit(kit.getId());
        if (arena == null) {
            TextUtil.sendPrefixed(leader, "<yellow>No arenas are currently available for this kit. Auto-scaling instance, please try again in a moment...");
            return false;
        }

        double fee = practiceFee();
        if (!chargeTeam(members, fee)) {
            return false;
        }

        TeamPracticeMatch match = new TeamPracticeMatch(plugin, arena, kit, members, difficulty.name());
        plugin.getMatchManager().registerMatch(match);
        match.start();

        TextUtil.sendPrefixed(leader, "<green>Team Practice started against <gold>" + match.getBotCount()
                + "</gold> " + difficulty.getDisplayName() + " bots!");
        for (Player member : members) {
            if (!member.equals(leader)) {
                TextUtil.sendPrefixed(member, "<green>" + leader.getName() + " started Team Practice against <gold>"
                        + match.getBotCount() + "</gold> " + difficulty.getDisplayName() + " bots!");
            }
        }
        return true;
    }

    private double practiceFee() {
        double fee = plugin.getConfig() != null
                ? plugin.getConfig().getDouble("practice.economy.flat-fee", 10.0)
                : 10.0;
        return Math.max(0.0, fee);
    }

    private boolean chargeEntry(@NotNull Player player, double feePerPlayer) {
        if (plugin.getConfig() != null && !plugin.getConfig().getBoolean("practice.economy.enabled", true)) {
            return true;
        }
        if (feePerPlayer <= 0.0) {
            return true;
        }
        Economy economy = plugin.getEconomy();
        if (economy == null) {
            return true;
        }
        if (!economy.has(player, feePerPlayer)) {
            TextUtil.sendPrefixed(player, "<red>You need at least <gold>" + String.format("%.2f", feePerPlayer)
                    + "</gold> coins to enter Practice mode!");
            return false;
        }
        var result = economy.withdrawPlayer(player, feePerPlayer);
        if (!result.transactionSuccess()) {
            TextUtil.sendPrefixed(player, "<red>Failed to deduct the practice fee.");
            return false;
        }
        return true;
    }

    private boolean chargeTeam(@NotNull List<Player> members, double feePerPlayer) {
        if (plugin.getConfig() != null && !plugin.getConfig().getBoolean("practice.economy.enabled", true)) {
            return true;
        }
        if (feePerPlayer <= 0.0) {
            return true;
        }
        Economy economy = plugin.getEconomy();
        if (economy == null) {
            return true;
        }

        for (Player member : members) {
            if (!economy.has(member, feePerPlayer)) {
                TextUtil.sendPrefixed(members.get(0), "<red>" + member.getName()
                        + " needs at least <gold>" + String.format("%.2f", feePerPlayer) + "</gold> coins to enter Practice mode!");
                return false;
            }
        }

        List<Player> charged = new ArrayList<>();
        for (Player member : members) {
            var result = economy.withdrawPlayer(member, feePerPlayer);
            if (!result.transactionSuccess()) {
                for (Player refunded : charged) {
                    economy.depositPlayer(refunded, feePerPlayer);
                }
                TextUtil.sendPrefixed(members.get(0), "<red>Failed to deduct the practice fee for " + member.getName() + ". Charges were refunded.");
                return false;
            }
            charged.add(member);
        }
        return true;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof PracticeMenuHolder
                || holder instanceof PracticeKitSelectHolder
                || holder instanceof PracticeDifficultyHolder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int slot = event.getRawSlot();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);

        if (holder instanceof PracticeMenuHolder) {
            if (slot == 11) {
                openKitSelector(player, false);
            } else if (slot == 15) {
                Party party = plugin.getPartyManager().getParty(player);
                if (party == null) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>You need to be in a party to start Team Practice! Create one with <yellow>/team create</yellow>.");
                    return;
                }
                if (!party.isLeader(player.getUniqueId())) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>Only the party leader can start Team Practice.");
                    return;
                }
                if (party.getSize() < 2 || party.getSize() > 4) {
                    player.closeInventory();
                    TextUtil.sendPrefixed(player, "<red>Team Practice requires a party of 2 to 4 players.");
                    return;
                }
                openKitSelector(player, true);
            }
        } else if (holder instanceof PracticeKitSelectHolder kitHolder) {
            if (slot == KitMenuLayout.SLOT_PREV) {
                if (kitHolder.getPage() > 0) {
                    openKitSelector(player, kitHolder.isTeam(), kitHolder.getPage() - 1);
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_NEXT) {
                if (kitHolder.getPage() < kitHolder.getTotalPages() - 1) {
                    openKitSelector(player, kitHolder.isTeam(), kitHolder.getPage() + 1);
                }
                return;
            }
            if (slot == KitMenuLayout.SLOT_INFO) return;
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;
            ItemMeta meta = clicked.getItemMeta();
            if (meta == null) return;
            String kitId = meta.getPersistentDataContainer().get(kitKey, PersistentDataType.STRING);
            if (kitId == null) return;
            openDifficultySelector(player, kitHolder.isTeam(), kitId);
        } else if (holder instanceof PracticeDifficultyHolder diffHolder) {
            if (slot == 22) {
                open(player);
                return;
            }
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;
            ItemMeta meta = clicked.getItemMeta();
            if (meta == null) return;
            String raw = meta.getPersistentDataContainer().get(difficultyKey, PersistentDataType.STRING);
            if (raw == null) return;

            Kit kit = plugin.getKitManager().getKit(diffHolder.getKitId());
            if (kit == null) {
                TextUtil.sendPrefixed(player, "<red>That kit is no longer available.");
                open(player);
                return;
            }

            BotDifficulty difficulty = BotDifficulty.fromString(raw);
            player.closeInventory();
            if (diffHolder.isTeam()) {
                startTeamPractice(player, kit, difficulty);
            } else {
                startSoloPractice(player, kit, difficulty);
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (holder instanceof PracticeMenuHolder
                || holder instanceof PracticeKitSelectHolder
                || holder instanceof PracticeDifficultyHolder) {
            event.setCancelled(true);
        }
    }
}
