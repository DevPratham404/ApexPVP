package com.axolotlpvp.practice.gui;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.practice.PracticeManager;
import com.axolotlpvp.practice.drills.DrillDefinition;
import com.axolotlpvp.practice.drills.DrillSession;
import com.axolotlpvp.practice.drills.DrillSignal;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live drill progress &amp; options screen. Shows per-rep outcomes, the ordered
 * step checklist, streak and timers, and lets the player restart or leave the
 * drill without typing a command. While this screen is open the drill freezes
 * its timer and bot so checking progress is never punished.
 */
public class DrillProgressGui implements Listener {

    public static final int SIZE = 45;

    public static final int SUMMARY_SLOT = 4;
    public static final int REPS_FIRST_SLOT = 9;
    public static final int STEPS_FIRST_SLOT = 18;
    public static final int STATS_PASSED_SLOT = 28;
    public static final int STATS_STREAK_SLOT = 30;
    public static final int STATS_BEST_SLOT = 32;
    public static final int STATS_TIME_SLOT = 34;
    public static final int RESTART_SLOT = 38;
    public static final int CLOSE_SLOT = 40;
    public static final int LEAVE_SLOT = 42;

    public static final class Holder implements InventoryHolder {
        private final UUID playerUuid;
        private Inventory inventory;

        public Holder(@NotNull UUID playerUuid) {
            this.playerUuid = playerUuid;
        }

        public UUID playerUuid() {
            return playerUuid;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private final AxolotlPvPPlugin plugin;
    private final Map<UUID, BukkitTask> refreshTasks = new ConcurrentHashMap<>();

    public DrillProgressGui(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    public static boolean isProgressHolder(@Nullable InventoryHolder holder) {
        return holder instanceof Holder;
    }

    public void open(@NotNull Player player, @NotNull DrillSession session) {
        cancelTask(player.getUniqueId());
        Holder holder = new Holder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, SIZE,
                TextUtil.parse("<dark_gray>Drill Progress » " + session.definition().displayName()));
        holder.setInventory(inv);
        populate(inv, session);
        player.openInventory(inv);

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                cancelTask(player.getUniqueId());
                return;
            }
            if (!session.isActive()) {
                cancelTask(player.getUniqueId());
                if (isProgressHolder(player.getOpenInventory().getTopInventory().getHolder())) {
                    player.closeInventory();
                }
                return;
            }
            Inventory top = player.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof Holder open && open.playerUuid().equals(player.getUniqueId())) {
                populate(top, session);
            } else {
                cancelTask(player.getUniqueId());
            }
        }, 10L, 10L);
        refreshTasks.put(player.getUniqueId(), task);
    }

    private void cancelTask(@NotNull UUID playerUuid) {
        BukkitTask previous = refreshTasks.remove(playerUuid);
        if (previous != null && !previous.isCancelled()) {
            previous.cancel();
        }
    }

    private void populate(@NotNull Inventory inv, @NotNull DrillSession session) {
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < SIZE; i++) {
            inv.setItem(i, filler);
        }

        DrillDefinition definition = session.definition();
        boolean active = session.isActive();
        List<String> summaryLore = new ArrayList<>();
        summaryLore.add("<gray>" + definition.description() + "</gray>");
        summaryLore.add("");
        summaryLore.add("<gray>Category: <aqua>" + definition.category().displayName() + "</aqua>");
        summaryLore.add("<gray>Kit: <gold>" + definition.kitId() + "</gold>");
        summaryLore.add("<gray>Mode: " + (session.hardMode() ? "<red><bold>HARD</bold></red>" : "<green>Normal</green>"));
        summaryLore.add("<gray>Status: " + (!active ? "<gray>Ended</gray>"
                : session.isAwaitingNextRep() ? "<yellow>Waiting for next rep…</yellow>" : "<green>In progress</green>"));
        inv.setItem(SUMMARY_SLOT, item(definition.icon(),
                "<gradient:#00FFAA:#00AAFF><bold>" + definition.displayName() + "</bold></gradient>", summaryLore));

        // ── Rep history ──────────────────────────────────────────────
        int totalReps = session.totalReps();
        List<Boolean> history = session.repHistory();
        int shown = Math.min(totalReps, 9);
        for (int i = 0; i < shown; i++) {
            int slot = REPS_FIRST_SLOT + i;
            String name;
            List<String> lore = new ArrayList<>();
            Material mat;
            if (i < history.size()) {
                boolean passed = history.get(i);
                mat = passed ? Material.LIME_WOOL : Material.RED_WOOL;
                long time = i < session.repTimes().size() ? session.repTimes().get(i) : 0L;
                name = (passed ? "<green><bold>Rep " : "<red><bold>Rep ") + (i + 1) + " • " + (passed ? "PASSED" : "FAILED") + "</bold></" + (passed ? "green" : "red") + ">";
                lore.add("<gray>Completed in <yellow>" + formatTime(time) + "</yellow>");
            } else if (i == session.attemptsDone() && active) {
                mat = Material.YELLOW_WOOL;
                name = "<yellow><bold>Rep " + (i + 1) + " • In progress</bold></yellow>";
                lore.add("<gray>Step <yellow>" + Math.min(session.stepIndex() + 1, definition.sequence().size())
                        + "/" + definition.sequence().size() + "</yellow>");
                if (session.currentExpectedSignal() != null) {
                    lore.add("<gray>Next: <white>" + pretty(session.currentExpectedSignal()) + "</white>");
                }
                lore.add("<gray>Rep time: <yellow>" + formatTime(session.repElapsedMillis()) + "</yellow>");
            } else {
                mat = Material.GRAY_WOOL;
                name = "<gray><bold>Rep " + (i + 1) + " • Pending</bold></gray>";
                lore.add("<gray>Not attempted yet.</gray>");
            }
            inv.setItem(slot, item(mat, name, lore));
        }
        if (totalReps > shown) {
            inv.setItem(REPS_FIRST_SLOT + shown - 1, item(Material.PAPER,
                    "<yellow><bold>Reps " + shown + "–" + totalReps + "</bold></yellow>",
                    List.of("<gray>Passed: <green>" + session.repsPassed() + "</green>",
                            "<gray>Failed: <red>" + session.repsFailed() + "</red>")));
        }

        // ── Ordered step checklist ───────────────────────────────────
        List<DrillSignal> sequence = definition.sequence();
        int stepIndex = session.stepIndex();
        boolean awaiting = session.isAwaitingNextRep();
        boolean lastFailed = awaiting && !history.isEmpty() && !history.get(history.size() - 1);
        for (int i = 0; i < sequence.size() && i < 9; i++) {
            int slot = STEPS_FIRST_SLOT + i;
            DrillSignal signal = sequence.get(i);
            Material mat;
            String status;
            if (i < stepIndex) {
                mat = Material.LIME_DYE;
                status = "<green>✔ Completed</green>";
            } else if (i == stepIndex && lastFailed) {
                mat = Material.RED_DYE;
                status = "<red>✘ Failed here</red>";
            } else if (i == stepIndex && !awaiting) {
                mat = Material.YELLOW_DYE;
                status = "<yellow>➜ Next step</yellow>";
            } else {
                mat = Material.GRAY_DYE;
                status = "<gray>Pending</gray>";
            }
            inv.setItem(slot, item(mat,
                    (i == stepIndex && (!awaiting || lastFailed) ? "<yellow>" : "<gray>")
                            + "<bold>Step " + (i + 1) + ":</bold> " + pretty(signal),
                    List.of(status)));
        }

        // ── Stats ────────────────────────────────────────────────────
        inv.setItem(STATS_PASSED_SLOT, item(Material.LIME_DYE,
                "<green><bold>Reps Passed</bold></green>",
                List.of("<gray>Passed: <green><bold>" + session.repsPassed() + "</bold></green> <dark_gray>/</dark_gray> <yellow>" + totalReps + "</yellow>",
                        "<gray>Failed: <red>" + session.repsFailed() + "</red>",
                        "<gray>Attempts: <yellow>" + session.attemptsDone() + "/" + totalReps + "</yellow>")));
        inv.setItem(STATS_STREAK_SLOT, item(Material.BLAZE_POWDER,
                "<gold><bold>Current Streak</bold></gold>",
                List.of("<gray>Consecutive passes: <green><bold>" + session.streak() + "</bold></green>")));
        inv.setItem(STATS_BEST_SLOT, item(Material.NETHER_STAR,
                "<aqua><bold>Best Streak</bold></aqua>",
                List.of("<gray>Session best: <aqua><bold>" + session.bestStreak() + "</bold></aqua>")));
        inv.setItem(STATS_TIME_SLOT, item(Material.CLOCK,
                "<yellow><bold>Timers</bold></yellow>",
                List.of("<gray>Session: <yellow>" + formatTime(session.sessionElapsedMillis()) + "</yellow>",
                        "<gray>Current rep: <yellow>" + formatTime(session.repElapsedMillis()) + "</yellow>",
                        "",
                        "<dark_gray>Timer pauses while this menu is open.</dark_gray>")));

        // ── Actions ──────────────────────────────────────────────────
        inv.setItem(RESTART_SLOT, item(Material.COMPASS,
                "<yellow><bold>Restart Drill</bold></yellow>",
                List.of("<gray>Reset every rep, streak and timer.", "", "<yellow>Click to restart</yellow>")));
        inv.setItem(CLOSE_SLOT, item(Material.ARROW,
                "<green><bold>Resume Drill</bold></green>",
                List.of("<gray>Close this menu and continue.", "", "<green>Click to close</green>")));
        inv.setItem(LEAVE_SLOT, item(Material.BARRIER,
                "<red><bold>Leave Drill</bold></red>",
                List.of("<gray>Exit the drill, remove the bot,", "<gray>restore your inventory and return.", "",
                        "<red>Click to leave</red>")));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof Holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= SIZE) {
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
        if (slot == RESTART_SLOT) {
            manager.restartDrill(player);
        } else if (slot == CLOSE_SLOT) {
            player.closeInventory();
        } else if (slot == LEAVE_SLOT) {
            player.closeInventory();
            manager.stop(player);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (isProgressHolder(event.getInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (isProgressHolder(event.getInventory().getHolder())) {
            cancelTask(event.getPlayer().getUniqueId());
        }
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

    public static String pretty(@Nullable DrillSignal signal) {
        if (signal == null) {
            return "?";
        }
        return signal.name().replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    private static String formatTime(long millis) {
        return String.format(Locale.ROOT, "%.1fs", Math.max(0L, millis) / 1000.0);
    }
}
