package com.axolotlpvp.practice.drills;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.integration.vexbot.VexBotBridge;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.PlayerRestoreSnapshot;
import com.axolotlpvp.practice.PracticeManager;
import com.axolotlpvp.practice.gui.DrillProgressGui;
import com.axolotlpvp.util.TextUtil;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.WindCharge;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One live drill run: deterministic bot, event-graded reps, rep feedback,
 * tracked block/entity cleanup, and arena rollback when the session ends.
 */
public class DrillSession {

    private static final long PASS_FEEDBACK_MILLIS = 1_400L;
    private static final long FAIL_FEEDBACK_MILLIS = 1_000L;
    private static final long BOT_SPAWN_TIMEOUT_MILLIS = 15_000L;
    /** Gentle descent speed while the STUN_SLAM player drops toward the bot. */
    private static final double STUN_SLAM_MAX_FALL_SPEED = 0.18;
    /** Hotbar slot holding the right-click Drill Menu / drop-to-leave item. */
    public static final int CONTROL_SLOT = 8;
    public static final String CONTROL_KEY_NAME = "drill_control";
    public static final String CONTROL_VALUE_MENU = "menu";

    private final AxolotlPvPPlugin plugin;
    private final PracticeManager manager;
    private final Player player;
    private final UUID playerUuid;
    private final DrillDefinition definition;
    private final ArenaInstance arena;
    private final Kit kit;
    private final int totalReps;
    private final boolean hardMode;

    private final Set<Location> placedBlocks = new HashSet<>();
    private final Set<UUID> trackedEntities = new HashSet<>();
    private final List<Boolean> repHistory = new ArrayList<>();
    private final List<Long> repTimes = new ArrayList<>();

    @Nullable private String botName;
    private UUID botEntityUuid;
    private PlayerRestoreSnapshot snapshot;
    private DrillGrader grader;
    private BukkitTask task;
    @Nullable private BukkitTask spawnTask;

    private boolean active;
    private boolean arenaAcquired;
    private boolean awaitingNextRep;
    private boolean finalRepPending;
    private long nextRepAt;
    private long pauseStartedAt;
    private int streak;
    private int bestStreak;
    private long sessionStart;
    private long repStart;
    private long lastActionbarAt;
    private long nextAxeSwingAt;
    private long nextPearlAt;
    private int ticksInRep;
    private long tickCounter;

    // Per-rep event context shared with the listener.
    private boolean botShieldRaised;
    private boolean spacedSignalSent;
    private boolean pearlThrown;
    private boolean windChargeThrown;
    private boolean crystalTouched;
    private boolean anchorCharged;
    private boolean cartPlaced;
    private long lastWindHitAt;
    private int pearlThrowCount;
    private boolean stunFallActive;

    public DrillSession(@NotNull AxolotlPvPPlugin plugin,
                        @NotNull PracticeManager manager,
                        @NotNull Player player,
                        @NotNull DrillDefinition definition,
                        @NotNull ArenaInstance arena,
                        @NotNull Kit kit,
                        int totalReps,
                        boolean hardMode) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.manager = Objects.requireNonNull(manager, "manager");
        this.player = Objects.requireNonNull(player, "player");
        this.playerUuid = player.getUniqueId();
        this.definition = Objects.requireNonNull(definition, "definition");
        this.arena = Objects.requireNonNull(arena, "arena");
        this.kit = Objects.requireNonNull(kit, "kit");
        this.totalReps = Math.max(1, totalReps);
        this.hardMode = hardMode;
        this.grader = new DrillGrader(definition);
    }

    /**
     * Starts the session. The caller has already verified match/queue state.
     *
     * @return true if the arena was acquired and the drill is live.
     */
    public boolean start() {
        if (!arena.acquire(plugin)) {
            return false;
        }
        arenaAcquired = true;
        this.snapshot = new PlayerRestoreSnapshot(player);
        this.sessionStart = System.currentTimeMillis();

        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge == null || !bridge.isAvailable()) {
            finish("Practice bots are unavailable (VexBot required).", false);
            return false;
        }

        Location spawn = arena.getSpawnB();
        if (spawn == null || spawn.getWorld() == null) {
            finish("Failed to spawn the drill bot.", false);
            return false;
        }

        // Drill bots run under VexBot manual control so the deterministic
        // drill behaviours below own every movement and attack decision.
        this.botName = bridge.spawnBot(spawn, "Drill", null, definition.kitId(), true);
        if (this.botName == null) {
            finish("Failed to spawn the drill bot.", false);
            return false;
        }

        active = true;
        this.spawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollBotReady, 1L, 2L);
        return true;
    }

    private void pollBotReady() {
        if (!active) {
            cancelSpawnTask();
            return;
        }
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || !online.isOnline()) {
            finish("You disconnected.", false);
            return;
        }
        if (botEntityUuid != null) {
            cancelSpawnTask();
            return;
        }
        if (System.currentTimeMillis() - sessionStart > BOT_SPAWN_TIMEOUT_MILLIS) {
            finish("Failed to spawn the drill bot.", false);
            return;
        }
        Player botPlayer = resolveBotPlayer();
        if (botPlayer == null || !botPlayer.isOnline()) {
            return;
        }
        cancelSpawnTask();
        botPlayer.setGameMode(GameMode.SURVIVAL);
        botEntityUuid = botPlayer.getUniqueId();
        manager.bindBot(botEntityUuid, this);
        sessionStart = System.currentTimeMillis();
        beginRep();
        showStartBanner();
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void cancelSpawnTask() {
        if (spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
        }
    }

    @Nullable
    private Player resolveBotPlayer() {
        if (botName != null) {
            VexBotBridge bridge = plugin.getVexBotBridge();
            Player resolved = bridge == null ? null : bridge.getBotPlayer(botName);
            if (resolved != null) {
                return resolved;
            }
        }
        if (botEntityUuid != null) {
            Entity entity = Bukkit.getEntity(botEntityUuid);
            if (entity instanceof Player botPlayer) {
                return botPlayer;
            }
        }
        return null;
    }

    private void showStartBanner() {
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || !online.isOnline()) {
            return;
        }
        online.showTitle(Title.title(
                TextUtil.parse("<gradient:#00FFAA:#00AAFF><bold>" + definition.displayName() + "</bold></gradient>"),
                TextUtil.parse("<gray>" + definition.describeSequence() + "</gray>"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(200))));
        online.sendMessage(TextUtil.parse("<dark_gray>┏━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┓</dark_gray>"));
        online.sendMessage(TextUtil.parse("<dark_gray>┃</dark_gray> <gradient:#00FFAA:#00AAFF><bold>" + definition.displayName() + "</bold></gradient> <gray>•</gray> <yellow>" + totalReps + " reps</yellow>" + (hardMode ? " <red>[HARD]</red>" : "")));
        online.sendMessage(TextUtil.parse("<dark_gray>┃</dark_gray> <gray>" + definition.description() + "</gray>"));
        online.sendMessage(TextUtil.parse("<dark_gray>┃</dark_gray> <gray>Sequence: <white>" + definition.describeSequence() + "</white></gray>"));
        online.sendMessage(TextUtil.parse("<dark_gray>┃</dark_gray> <gray>Progress: <yellow>Right-click the Clock</yellow> in your hotbar (or <yellow>/practice progress</yellow>)"));
        online.sendMessage(TextUtil.parse("<dark_gray>┃</dark_gray> <gray>Leave: <red>Drop the Clock (Q)</red>, press <yellow>/practice stop</yellow>, or use the Leave button."));
        online.sendMessage(TextUtil.parse("<dark_gray>┗━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┛</dark_gray>"));
    }

    /**
     * Places the single drill control item in the last hotbar slot. Any kit item
     * already in that slot is moved to a free inventory slot so nothing is lost
     * for the rep (the full inventory is restored from the snapshot on exit).
     */
    private void giveDrillControls(Player online) {
        Inventory inv = online.getInventory();
        ItemStack existing = inv.getItem(CONTROL_SLOT);
        if (existing != null && !existing.getType().isAir() && readControlTag(existing) == null) {
            int free = findFreeSlot(inv);
            if (free < 0) {
                // Inventory is completely full (not expected for drill kits); skip
                // the control item rather than deleting a kit item. Commands still work.
                return;
            }
            inv.setItem(free, existing);
        }
        inv.setItem(CONTROL_SLOT, createControlItem());
        online.updateInventory();
    }

    private static int findFreeSlot(Inventory inv) {
        // Prefer the main inventory (9-35), then the rest of the hotbar.
        for (int i = 35; i >= 9; i--) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) {
                return i;
            }
        }
        for (int i = 0; i < CONTROL_SLOT; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) {
                return i;
            }
        }
        return -1;
    }

    private ItemStack createControlItem() {
        ItemStack stack = new ItemStack(Material.CLOCK);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>Drill Menu</bold></gold>"));
            meta.lore(List.of(
                    TextUtil.parse("<green>Right-click</green> <gray>» view live progress & options</gray>"),
                    TextUtil.parse("<red>Drop (Q)</red> <gray>» leave the drill & restore inventory</gray>"),
                    TextUtil.parse("<gray>Or type <yellow>/practice stop</yellow></gray>")
            ));
            meta.getPersistentDataContainer().set(controlKey(plugin), PersistentDataType.STRING, CONTROL_VALUE_MENU);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public static NamespacedKey controlKey(@NotNull AxolotlPvPPlugin plugin) {
        return new NamespacedKey(plugin, CONTROL_KEY_NAME);
    }

    /**
     * Returns the control tag stored on a drill menu item, or {@code null} for
     * every normal item.
     */
    @Nullable
    public static String readControlTag(@NotNull AxolotlPvPPlugin plugin, @Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        return meta.getPersistentDataContainer().get(controlKey(plugin), PersistentDataType.STRING);
    }

    @Nullable
    private String readControlTag(@Nullable ItemStack stack) {
        return readControlTag(plugin, stack);
    }

    /** True if the given item stack is the hotbar Drill Menu control item. */
    public boolean isDrillControl(@Nullable ItemStack stack) {
        return CONTROL_VALUE_MENU.equals(readControlTag(stack));
    }

    private void beginRep() {
        if (!active) {
            return;
        }
        awaitingNextRep = false;
        finalRepPending = false;
        pauseStartedAt = 0L;
        ticksInRep = 0;
        grader.reset();

        // Clear anything the previous attempt left behind.
        clearTrackedBlocks();
        purgeLooseEntities();

        // Fresh kit + vitals + spawn for the player.
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || !online.isOnline()) {
            finish("You disconnected.", false);
            return;
        }
        online.setGameMode(GameMode.SURVIVAL);
        online.setAllowFlight(false);
        online.setFlying(false);
        online.setGravity(true);
        DrillLoadout.applyPlayer(online, definition, kit);
        giveDrillControls(online);
        online.teleport(playerStartLocation());
        online.setFireTicks(0);
        online.setFallDistance(isFallingStart() ? 1.5f : 0.0f);
        online.setVelocity(new Vector(0, 0, 0));
        stunFallActive = false;
        if (definition.id().equals("STUN_SLAM")) {
            // The taller drop plus the descent-speed clamp below gives the
            // player time to break the shield with the axe and swap to the
            // mace while still falling. Slow Falling is deliberately not used:
            // it caps descent at 0.2 blocks/s, which made the rep crawl for
            // half a minute.
            stunFallActive = true;
        }
        // Restore full attack charge after our inventory write / item switch so
        // the very first click of the rep is never dropped by vanilla's gate.
        AttackCharge.refill(online);
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player current = Bukkit.getPlayer(playerUuid);
            if (current != null && current.isOnline() && active) {
                AttackCharge.refill(current);
            }
        });

        resetBot();
        resetRepContext();
        repStart = System.currentTimeMillis();
        lastActionbarAt = 0L;
        updateActionbar(true);
    }

    private void resetBot() {
        if (botName == null || botEntityUuid == null) {
            return;
        }
        Player botPlayer = resolveBotPlayer();
        if (botPlayer == null) {
            return;
        }
        botPlayer.teleport(arena.getSpawnB());
        botPlayer.setFireTicks(0);
        botPlayer.setFallDistance(0.0f);
        botPlayer.setVelocity(new Vector(0, 0, 0));
        DrillLoadout.clearVitals(botPlayer);
        DrillLoadout.applyBot(botPlayer, definition, kit);
        botPlayer.setHealth(botPlayer.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                ? botPlayer.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()
                : 20.0);
        botShieldRaised = definition.behavior() == DrillBotBehavior.HOLD_SHIELD_STRAFE;
        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge != null) {
            if (botShieldRaised) {
                bridge.setUsingItem(botName, true);
            } else {
                bridge.stopUsingItem(botName);
            }
        }
    }

    private boolean isFallingStart() {
        return definition.id().equals("STUN_SLAM");
    }

    /** Where the player starts each rep, relative to the bot's pad. */
    private Location playerStartLocation() {
        Location bot = arena.getSpawnB().clone();
        Location reference = arena.getSpawnA();
        Vector dir = reference != null
                ? reference.toVector().subtract(bot.toVector()).setY(0.0)
                : new Vector(0, 0, 1);
        if (dir.lengthSquared() < 1.0e-6) {
            dir = new Vector(0, 0, 1);
        } else {
            dir.normalize();
        }
        double distance;
        double height;
        switch (definition.id()) {
            // Slightly offset above the bot instead of directly on top of it,
            // with enough height for a comfortable axe -> mace swap mid-fall.
            case "STUN_SLAM" -> { distance = 1.4; height = 5.5; }
            case "ELYTRA_MACE" -> { distance = 5.0; height = 11.0; }
            case "LUNGE_SWAP" -> { distance = 7.0; height = 0.0; }
            case "PEARL_CATCH" -> { distance = 6.0; height = 0.0; }
            case "PEARL_MACE", "PEARL_FLASH_COMBO" -> { distance = 5.0; height = 0.0; }
            case "WIND_LAUNCH_SMASH", "WIND_BURST_CHAIN" -> { distance = 2.4; height = 0.0; }
            case "INSTA_CART" -> { distance = 8.0; height = 0.0; }
            case "CROSSBOW_CART" -> { distance = 8.5; height = 0.0; }
            case "WEB_TRAP_LAVA" -> { distance = 4.0; height = 0.0; }
            case "ANTI_STUN_DROP", "SAFE_PEARL_ESCAPE" -> { distance = 2.6; height = 0.0; }
            case "HIT_SELECT_SPACING" -> { distance = 2.4; height = 0.0; }
            case "HIT_CRYSTAL", "DTAP_CRYSTAL", "ANCHOR_COMBO" -> { distance = 3.0; height = 0.0; }
            default -> { distance = 2.4; height = 0.0; }
        }
        Location start = bot.clone().add(dir.multiply(distance)).add(0.0, height, 0.0);
        Vector look = bot.clone().add(0.0, 1.0, 0.0).toVector().subtract(start.toVector());
        if (look.lengthSquared() > 1.0e-6) {
            start.setDirection(look);
        }
        return start;
    }

    private void resetRepContext() {
        spacedSignalSent = false;
        pearlThrown = false;
        windChargeThrown = false;
        crystalTouched = false;
        anchorCharged = false;
        cartPlaced = false;
        nextAxeSwingAt = System.currentTimeMillis() + (hardMode ? 800L : 1_300L);
        nextPearlAt = System.currentTimeMillis() + (hardMode ? 600L : 1_000L);
        lastWindHitAt = 0L;
        pearlThrowCount = 0;
        botShieldRaised = definition.behavior() == DrillBotBehavior.HOLD_SHIELD_STRAFE;
    }

    public void stop() {
        if (active) {
            finish("Practice stopped.", false);
        } else if (arenaAcquired) {
            finish("Practice stopped.", false);
        }
    }

    /**
     * Resets every rep, streak and timer while keeping the player in the drill.
     * Available from the progress menu, {@code /practice restart}, and the API.
     */
    public void restart() {
        if (!active) {
            return;
        }
        repHistory.clear();
        repTimes.clear();
        streak = 0;
        bestStreak = 0;
        awaitingNextRep = false;
        finalRepPending = false;
        pauseStartedAt = 0L;
        sessionStart = System.currentTimeMillis();
        beginRep();
        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            online.showTitle(Title.title(
                    TextUtil.parse("<yellow><bold>DRILL RESTARTED</bold></yellow>"),
                    TextUtil.parse("<gray>" + definition.displayName() + " <dark_gray>•</dark_gray> <yellow>" + totalReps + " reps</yellow>"),
                    Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(700), Duration.ofMillis(150))));
            online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
        }
    }

    private void finish(String message, boolean completed) {
        if (!active && task == null && snapshot == null) {
            return;
        }
        boolean wasActive = active;
        active = false;
        awaitingNextRep = false;

        if (task != null) {
            task.cancel();
            task = null;
        }
        cancelSpawnTask();

        if (botEntityUuid != null) {
            manager.unbindBot(botEntityUuid);
        }
        destroyBot();
        clearTrackedBlocks();
        purgeLooseEntities();

        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            if (DrillProgressGui.isProgressHolder(online.getOpenInventory().getTopInventory().getHolder())) {
                online.closeInventory();
            }
            if (completed) {
                int passed = repsPassed();
                int failed = repsFailed();
                long totalMillis = Math.max(1L, System.currentTimeMillis() - sessionStart);
                online.showTitle(Title.title(
                        TextUtil.parse("<gradient:#FFAA00:#FFFF55><bold>DRILL COMPLETE!</bold></gradient>"),
                        TextUtil.parse("<gray>" + definition.displayName() + " <dark_gray>•</dark_gray> <green>" + passed + " passed</green>"
                                + (failed > 0 ? " <dark_gray>•</dark_gray> <red>" + failed + " failed</red>" : "")
                                + " <dark_gray>•</dark_gray> <aqua>" + formatTime(totalMillis) + "</aqua>"),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(250))));
                online.sendActionBar(TextUtil.parse("<green><bold>COMPLETE</bold></green> <gray>" + definition.displayName() + "</gray> <dark_gray>•</dark_gray> <yellow>best streak " + bestStreak + "</yellow>"));
                online.sendMessage(TextUtil.parse("<green><bold>Drill complete!</bold></green> <gray>" + definition.displayName() + "</gray> <dark_gray>•</dark_gray> <green>" + passed + "</green><gray>/</gray><yellow>" + totalReps + " passed</yellow>"
                        + (failed > 0 ? " <dark_gray>•</dark_gray> <red>" + failed + " failed</red>" : "")
                        + " <dark_gray>•</dark_gray> <gray>best streak <yellow>" + bestStreak + "</yellow></gray> <dark_gray>•</dark_gray> <gray>time <aqua>" + formatTime(totalMillis) + "</aqua></gray>"));
                online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            } else if (wasActive) {
                online.sendActionBar(TextUtil.parse("<yellow>Practice stopped.</yellow>"));
            }
        }

        if (snapshot != null) {
            Player restoreTarget = Bukkit.getPlayer(playerUuid);
            if (restoreTarget != null && restoreTarget.isOnline()) {
                snapshot.restore(restoreTarget);
            } else if (plugin.getMatchManager() != null) {
                plugin.getMatchManager().savePendingRestore(playerUuid, snapshot);
            }
            snapshot = null;
        }

        if (arenaAcquired) {
            arenaAcquired = false;
            manager.onSessionFinished(this);
            arena.startRollback(plugin, manager.getRollbackBlocksPerTick(), () -> { });
        }
    }

    private void destroyBot() {
        if (botName != null) {
            try {
                VexBotBridge bridge = plugin.getVexBotBridge();
                if (bridge != null) {
                    bridge.despawnBot(botName);
                }
            } catch (Throwable ignored) {
            }
            botName = null;
        }
        botEntityUuid = null;
    }

    // ------------------------------------------------------------------
    // Tick / deterministic bot behaviors
    // ------------------------------------------------------------------

    private void tick() {
        if (!active) {
            return;
        }
        tickCounter++;
        long now = System.currentTimeMillis();
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || !online.isOnline()) {
            finish("You disconnected.", false);
            return;
        }

        // While the progress menu (or any drill progress view) is open, freeze the
        // rep timer and bot so checking progress never costs a failed attempt.
        boolean paused = DrillProgressGui.isProgressHolder(
                online.getOpenInventory().getTopInventory().getHolder());
        if (paused) {
            if (pauseStartedAt == 0L) {
                pauseStartedAt = now;
            }
            return;
        }
        if (pauseStartedAt != 0L) {
            long pausedFor = Math.max(0L, now - pauseStartedAt);
            pauseStartedAt = 0L;
            repStart += pausedFor;
            sessionStart += pausedFor;
            if (awaitingNextRep) {
                nextRepAt += pausedFor;
            }
        }

        if (awaitingNextRep) {
            if (now >= nextRepAt) {
                if (finalRepPending) {
                    finish("", true);
                } else {
                    beginRep();
                }
            }
            return;
        }

        if (now - repStart > definition.timeoutMillis()) {
            failRep("Time expired");
            return;
        }

        // Allow kits to build/grief only through our tracked path; keep player alive.
        if (online.getHealth() <= 0.0) {
            online.setHealth(20.0);
            failRep("You died");
            return;
        }

        if (botName == null || botEntityUuid == null) {
            return;
        }
        Player botPlayer = resolveBotPlayer();
        if (botPlayer == null || !botPlayer.isValid()) {
            return;
        }
        if (botPlayer.getHealth() <= 0.0) {
            resetBot();
        }

        ticksInRep++;
        applyFallControl(online, botPlayer);
        applyBehavior(botPlayer, online, now);

        // HIT_SELECT_SPACING: leaving four blocks of space after a hit advances the sequence.
        if (definition.id().equals("HIT_SELECT_SPACING") && !spacedSignalSent
                && grader.expected() == DrillSignal.PLAYER_SPACED_OUT) {
            double dist = botPlayer.getLocation().distance(online.getLocation());
            if (dist > 4.0) {
                spacedSignalSent = true;
                accept(DrillSignal.PLAYER_SPACED_OUT);
            }
        }

        if (now - lastActionbarAt >= 250L) {
            updateActionbar(false);
        }
    }

    /**
     * STUN_SLAM: keeps the starting drop slow and steady until the player
     * touches down, so the axe shield-break and the mace swap both fit inside
     * the fall. Once they land the slow-fall is removed and normal jumping
     * works again.
     */
    private void applyFallControl(Player online, Player botPlayer) {
        if (!stunFallActive || !definition.id().equals("STUN_SLAM")) {
            return;
        }
        if (online.isOnGround()) {
            stunFallActive = false;
            return;
        }
        double botY = botPlayer.getLocation().getY();
        Vector velocity = online.getVelocity();
        if (online.getLocation().getY() > botY + 0.05 && velocity.getY() < -STUN_SLAM_MAX_FALL_SPEED) {
            online.setVelocity(new Vector(velocity.getX(), -STUN_SLAM_MAX_FALL_SPEED, velocity.getZ()));
        }
    }

    private void applyBehavior(Player botPlayer, Player online, long now) {
        Location botLoc = botPlayer.getLocation();
        Location playerLoc = online.getLocation();
        if (botLoc.getWorld() == null || playerLoc.getWorld() == null
                || !botLoc.getWorld().equals(playerLoc.getWorld())) {
            return;
        }

        Vector toPlayer = playerLoc.toVector().subtract(botLoc.toVector());
        double distance = toPlayer.length();
        Vector flat = toPlayer.clone().setY(0.0);
        if (flat.lengthSquared() < 1.0e-6) {
            flat = new Vector(1, 0, 0);
        } else {
            flat.normalize();
        }
        Vector perpendicular = new Vector(-flat.getZ(), 0.0, flat.getX());
        double speedBoost = hardMode ? 1.35 : 1.0;

        // Face the player (drill bots are under VexBot manual control).
        try {
            Location look = botLoc.clone();
            look.setDirection(toPlayer);
            botPlayer.setRotation(look.getYaw(), look.getPitch());
        } catch (Throwable ignored) {
        }

        Vector move = new Vector();
        switch (definition.behavior()) {
            case HOLD_SHIELD_STRAFE -> {
                // Stand on the pad and genuinely block with the offhand shield
                // until the player's axe breaks it.
                VexBotBridge bridge = plugin.getVexBotBridge();
                if (botShieldRaised && bridge != null && !botPlayer.isBlocking()) {
                    bridge.setUsingItem(botName, true);
                }
            }
            case PASSIVE_STRAFE -> {
                // Stable target: no movement, only facing.
            }
            case RETREAT_RUNNER -> move = flat.clone().multiply(-0.13 * speedBoost);
            case ESCAPE_PEARL_THROWER -> {
                // Stay put; the bot throws exactly one pearl per rep and then
                // waits at the landing spot so the player can pearl-catch and hit it.
                if (pearlThrowCount == 0 && now >= nextPearlAt) {
                    pearlThrowCount++;
                    double sign = hardMode ? 1.0 : 1.0;
                    double sidewaysSpeed = hardMode ? 0.38 : 0.34;
                    Vector sideways = perpendicular.clone().multiply(sign * sidewaysSpeed).setY(0.26);
                    try {
                        botPlayer.launchProjectile(EnderPearl.class, sideways);
                    } catch (Throwable ignored) {
                    }
                    accept(DrillSignal.BOT_PEARL_THROWN);
                }
            }
            case AXE_PRESSURE -> {
                if (distance > 2.5) {
                    move = flat.clone().multiply(0.17 * speedBoost);
                }
                if (distance <= 3.6 && now >= nextAxeSwingAt) {
                    nextAxeSwingAt = now + (hardMode ? 750L : 1_250L);
                    try {
                        botPlayer.swingMainHand();
                    } catch (Throwable ignored) {
                    }
                    accept(DrillSignal.BOT_AXE_SWING);
                }
            }
            case ADVANCE -> {
                if (distance > 2.0 && !isTrapped(botLoc)) {
                    move = flat.clone().multiply(0.16 * speedBoost);
                }
            }
            case CART_PUSHER -> {
                // Keep walking into the minecart so it stays in motion (the game
                // only primes a destroyed cart that is moving or struck by fire).
                // The cart keeps rolling while the bot holds position, so the
                // player always gets a chance to hit a moving cart.
                if (!isTrapped(botLoc)) {
                    if (hasPrimedCart()) {
                        holdPrimedCarts();
                    } else {
                        if (distance > 2.6) {
                            move = flat.clone().multiply(0.11 * speedBoost);
                        }
                        pushCart(botLoc, playerLoc);
                    }
                }
            }
            default -> move = new Vector();
        }

        // Keep bots inside the arena bounds by steering back toward spawn if needed.
        if (move.lengthSquared() > 1.0e-6) {
            Location next = botLoc.clone().add(move);
            if (!arena.getBounds().contains(next)) {
                Location spawn = arena.getSpawnB();
                Vector home = spawn.toVector().subtract(botLoc.toVector()).setY(0.0);
                if (home.lengthSquared() > 0.01) {
                    move = home.normalize().multiply(0.18 * speedBoost);
                } else {
                    move = new Vector();
                }
            }
        }
        Vector currentVelocity = botPlayer.getVelocity();
        botPlayer.setVelocity(new Vector(move.getX(), currentVelocity.getY(), move.getZ()));
    }

    /**
     * True once the player has primed a TNT minecart: the bot stops dead so it
     * stays right beside the fuse instead of wandering through/past the cart.
     */
    private boolean hasPrimedCart() {
        for (UUID uuid : trackedEntities) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity instanceof ExplosiveMinecart tnt && tnt.isValid() && tnt.isIgnited()) {
                return true;
            }
        }
        return false;
    }

    /** Stops a primed TNT minecart where it was struck so the blast stays put. */
    private void holdPrimedCarts() {
        for (UUID uuid : trackedEntities) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity instanceof ExplosiveMinecart tnt && tnt.isValid() && tnt.isIgnited()) {
                Vector velocity = tnt.getVelocity();
                if (velocity.getX() != 0.0 || velocity.getZ() != 0.0) {
                    tnt.setVelocity(new Vector(0.0, velocity.getY(), 0.0));
                }
            }
        }
    }

    /**
     * CART_PUSHER: the manual VexBot fake player does not push minecarts through
     * vanilla entity collisions (it either walks through the cart or nudges it
     * backwards), so when the bot walks into a TNT minecart placed in its path we
     * move the cart along at the same speed a real walking player would. A cart
     * destroyed while moving is what primes the short fuse.
     */
    private void pushCart(Location botLoc, Location playerLoc) {
        if (trackedEntities.isEmpty() || botLoc.getWorld() == null) {
            return;
        }
        Vector toPlayer = playerLoc.toVector().subtract(botLoc.toVector()).setY(0.0);
        double playerDist = toPlayer.length();
        if (playerDist < 1.0e-3) {
            return;
        }
        Vector dir = toPlayer.clone().multiply(1.0 / playerDist);
        for (UUID uuid : trackedEntities) {
            Entity entity = Bukkit.getEntity(uuid);
            if (!(entity instanceof Minecart cart) || cart.isDead() || !cart.isValid()) {
                continue;
            }
            // Once the cart is primed it rolls on its own momentum; keep pushing
            // it and it would detonate right on top of the player.
            if (cart instanceof ExplosiveMinecart tnt && tnt.isIgnited()) {
                continue;
            }
            Location cartLoc = cart.getLocation();
            if (cartLoc.getWorld() == null || !cartLoc.getWorld().equals(botLoc.getWorld())) {
                continue;
            }
            Vector toCart = cartLoc.toVector().subtract(botLoc.toVector()).setY(0.0);
            double cartDist = toCart.length();
            if (cartDist < 1.0e-3 || cartDist > 1.6) {
                continue;
            }
            // Only push a cart that sits between the bot and the player.
            if (toCart.dot(dir) / cartDist < 0.4) {
                continue;
            }
            Vector cartFlat = cartLoc.toVector().setY(0.0);
            double cartToPlayer = cartFlat.distance(playerLoc.toVector().setY(0.0));
            if (cartToPlayer < 0.8 || cartToPlayer > playerDist) {
                continue;
            }
            // Roll the cart along just ahead of the walking bot (same pace, so
            // the player has time to line up a hit or crossbow shot).
            Vector velocity = cart.getVelocity();
            cart.setVelocity(new Vector(dir.getX() * 0.14, velocity.getY(), dir.getZ() * 0.14));
        }
    }

    private static boolean isTrapped(Location location) {
        if (location.getWorld() == null) {
            return false;
        }
        Material feet = location.getBlock().getType();
        Material body = location.clone().add(0.0, 1.0, 0.0).getBlock().getType();
        return feet == Material.COBWEB || body == Material.COBWEB
                || feet == Material.LAVA || body == Material.LAVA;
    }

    private void updateActionbar(boolean force) {
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || !online.isOnline()) {
            return;
        }
        lastActionbarAt = System.currentTimeMillis();
        int currentRep = Math.min(totalReps, repHistory.size() + 1);
        DrillSignal expected = grader.expected();
        String next = expected != null
                ? "<white>" + DrillProgressGui.pretty(expected) + "</white> <gray><yellow>" + grader.progress() + "/" + grader.total() + "</yellow></gray>"
                : "<green>ready</green>";
        long elapsed = Math.max(0L, System.currentTimeMillis() - repStart);
        online.sendActionBar(TextUtil.parse(
                "<gradient:#00FFAA:#00AAFF><bold>" + definition.displayName() + "</bold></gradient> "
                        + "<dark_gray>•</dark_gray> <gray>Rep <yellow>" + currentRep + "/" + totalReps + "</yellow></gray>"
                        + " <dark_gray>•</dark_gray> <gray>Next: " + next
                        + " <dark_gray>•</dark_gray> <gray>Streak <green>" + streak + "</green></gray>"
                        + " <dark_gray>•</dark_gray> <gray>" + formatTime(elapsed) + "</gray>"
                        + (hardMode ? " <red>[HARD]</red>" : "")));
    }

    // ------------------------------------------------------------------
    // Event-driven grading
    // ------------------------------------------------------------------

    /**
     * Records an external gameplay signal for this drill.
     */
    public void accept(@NotNull DrillSignal signal) {
        if (!active || awaitingNextRep) {
            return;
        }
        if (signal == DrillSignal.PLAYER_WIND_CHARGE_HIT) {
            long now = System.currentTimeMillis();
            if (now - lastWindHitAt < 150L) {
                return;
            }
            lastWindHitAt = now;
        }
        if (definition.id().equals("ANTI_STUN_DROP") && signal == DrillSignal.BOT_AXE_SWING) {
            if (isPlayerBlocking()) {
                failRep("You blocked into the axe");
                return;
            }
        }
        DrillGrader.Result result = grader.record(signal);
        switch (result.status()) {
            case ADVANCED -> {
                if (signal == DrillSignal.PLAYER_AXE_HIT_SHIELD) {
                    dropBotShield();
                }
                Player online = Bukkit.getPlayer(playerUuid);
                if (online != null && online.isOnline()) {
                    online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, 1.6f);
                }
                updateActionbar(false);
            }
            case COMPLETED -> passRep();
            case FAILED -> failRep("Wrong order: expected " + pretty(result.expected()));
            case IGNORED -> {
                // No state change.
            }
        }
    }

    private void dropBotShield() {
        botShieldRaised = false;
        if (botEntityUuid == null) {
            return;
        }
        VexBotBridge bridge = plugin.getVexBotBridge();
        if (bridge != null) {
            bridge.stopUsingItem(botName);
        }
        Player botPlayer = resolveBotPlayer();
        if (botPlayer != null) {
            botPlayer.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
            botPlayer.updateInventory();
        }
    }

    private boolean isPlayerBlocking() {
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null) {
            return false;
        }
        try {
            return online.isBlocking();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void passRep() {
        long elapsed = Math.max(1L, System.currentTimeMillis() - repStart);
        repHistory.add(true);
        repTimes.add(elapsed);
        streak++;
        if (streak > bestStreak) {
            bestStreak = streak;
        }
        awaitingNextRep = true;
        finalRepPending = repHistory.size() >= totalReps;
        nextRepAt = System.currentTimeMillis() + PASS_FEEDBACK_MILLIS;

        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            online.showTitle(Title.title(
                    TextUtil.parse("<green><bold>PASS</bold></green>"),
                    TextUtil.parse("<gray>" + definition.displayName() + " <dark_gray>•</dark_gray> <yellow>" + formatTime(elapsed) + "</yellow> <dark_gray>•</dark_gray> <green>" + repsPassed() + "/" + totalReps + " passed</green>"),
                    Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(700), Duration.ofMillis(150))));
            online.sendActionBar(TextUtil.parse("<green><bold>PASS (" + formatTime(elapsed) + ")</bold></green> <dark_gray>•</dark_gray> <gray>Passed <green>" + repsPassed() + "/" + totalReps + "</green></gray> <dark_gray>•</dark_gray> <gray>Streak <green>" + streak + "</green></gray>"
                    + (finalRepPending ? " <dark_gray>•</dark_gray> <gold>Finishing…</gold>" : "")));
            online.playSound(online.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.4f);
        }
    }

    private void failRep(String reason) {
        if (awaitingNextRep) {
            return;
        }
        long elapsed = Math.max(1L, System.currentTimeMillis() - repStart);
        repHistory.add(false);
        repTimes.add(elapsed);
        streak = 0;
        awaitingNextRep = true;
        finalRepPending = repHistory.size() >= totalReps;
        nextRepAt = System.currentTimeMillis() + FAIL_FEEDBACK_MILLIS;

        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            String repLabel = "Rep " + repHistory.size() + "/" + totalReps;
            online.showTitle(Title.title(
                    TextUtil.parse("<red><bold>FAIL</bold></red>"),
                    TextUtil.parse("<gray>" + reason + "</gray>"),
                    Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(500), Duration.ofMillis(120))));
            online.sendActionBar(TextUtil.parse("<red><bold>FAIL: " + reason + "</bold></red> <dark_gray>•</dark_gray> <gray>" + repLabel + "</gray> <dark_gray>•</dark_gray> <gray>Next: <yellow>" + nextRepHint() + "</yellow></gray>"
                    + (finalRepPending ? " <dark_gray>•</dark_gray> <gold>Finishing…</gold>" : "")));
            online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
        }
    }

    private String nextRepHint() {
        return finalRepPending ? "summary" : "rep " + (repHistory.size() + 1);
    }

    // ------------------------------------------------------------------
    // Listener helpers / cleanup tracking
    // ------------------------------------------------------------------

    /** Called by the event listener when an external condition fails the rep. */
    public void failExternal(@NotNull String reason) {
        failRep(reason);
    }

    @NotNull public UUID playerUuid() { return playerUuid; }
    @Nullable public UUID botEntityUuid() { return botEntityUuid; }
    @NotNull public DrillDefinition definition() { return definition; }
    @NotNull public ArenaInstance arena() { return arena; }
    @NotNull public Player player() { return player; }
    public boolean hardMode() { return hardMode; }
    public boolean isActive() { return active; }
    public boolean isAwaitingNextRep() { return awaitingNextRep; }
    public boolean isBotShieldRaised() { return botShieldRaised; }
    public int totalReps() { return totalReps; }
    public int attemptsDone() { return repHistory.size(); }
    public int repsPassed() {
        int passed = 0;
        for (Boolean result : repHistory) {
            if (Boolean.TRUE.equals(result)) {
                passed++;
            }
        }
        return passed;
    }
    public int repsFailed() { return repHistory.size() - repsPassed(); }
    public List<Boolean> repHistory() { return List.copyOf(repHistory); }
    public List<Long> repTimes() { return List.copyOf(repTimes); }
    public int stepIndex() { return grader.progress(); }
    @Nullable public DrillSignal currentExpectedSignal() { return grader.expected(); }
    public long sessionElapsedMillis() {
        long now = System.currentTimeMillis();
        long reference = pauseStartedAt != 0L ? pauseStartedAt : now;
        return Math.max(0L, reference - sessionStart);
    }
    public long repElapsedMillis() {
        long now = System.currentTimeMillis();
        long reference = pauseStartedAt != 0L ? pauseStartedAt : now;
        return Math.max(0L, reference - repStart);
    }
    public int streak() { return streak; }
    public int bestStreak() { return bestStreak; }

    public boolean knowsBot(@Nullable UUID uuid) {
        return uuid != null && uuid.equals(botEntityUuid);
    }

    public boolean isBot(@Nullable Entity entity) {
        return entity != null && botEntityUuid != null && botEntityUuid.equals(entity.getUniqueId());
    }

    public void trackBlock(@NotNull org.bukkit.block.Block block) {
        placedBlocks.add(block.getLocation().clone());
    }

    public void trackEntity(@Nullable Entity entity) {
        if (entity != null && botEntityUuid != null && !botEntityUuid.equals(entity.getUniqueId())) {
            trackedEntities.add(entity.getUniqueId());
        }
    }

    private void clearTrackedBlocks() {
        if (!placedBlocks.isEmpty()) {
            for (Location loc : new ArrayList<>(placedBlocks)) {
                try {
                    if (loc.getWorld() != null) {
                        loc.getBlock().setType(Material.AIR, false);
                    }
                } catch (Throwable ignored) {
                }
            }
            placedBlocks.clear();
        }
    }

    private void purgeLooseEntities() {
        for (UUID uuid : new ArrayList<>(trackedEntities)) {
            try {
                Entity e = Bukkit.getEntity(uuid);
                if (e != null) {
                    e.remove();
                }
            } catch (Throwable ignored) {
            }
        }
        trackedEntities.clear();

        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || online.getWorld() == null) {
            return;
        }
        try {
            World world = online.getWorld();
            for (Entity entity : world.getNearbyEntities(online.getLocation(), 28, 20, 28)) {
                if (entity.getUniqueId().equals(playerUuid) || entity.getUniqueId().equals(botEntityUuid)) {
                    continue;
                }
                if (entity instanceof EnderCrystal || entity instanceof Minecart
                        || entity instanceof TNTPrimed || entity instanceof EnderPearl
                        || entity instanceof WindCharge || entity instanceof Arrow
                        || entity instanceof Item || entity instanceof AreaEffectCloud) {
                    entity.remove();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String pretty(@Nullable DrillSignal signal) {
        return signal == null ? "?" : signal.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
    }

    private static String formatTime(long millis) {
        return String.format(java.util.Locale.ROOT, "%.1fs", millis / 1000.0);
    }
}
