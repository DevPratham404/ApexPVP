package com.apexpvp.practice.drills;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.arena.ArenaInstance;
import com.apexpvp.kit.Kit;
import com.apexpvp.match.PlayerRestoreSnapshot;
import com.apexpvp.practice.PracticeManager;
import com.apexpvp.util.TextUtil;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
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
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.WindCharge;
import org.bukkit.inventory.ItemStack;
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

    private final ApexPvPPlugin plugin;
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

    private NPC bot;
    private UUID botEntityUuid;
    private PlayerRestoreSnapshot snapshot;
    private DrillGrader grader;
    private BukkitTask task;

    private boolean active;
    private boolean arenaAcquired;
    private boolean awaitingNextRep;
    private boolean finalRepPending;
    private long nextRepAt;
    private int repNumber = 1;
    private int repsCompleted;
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

    public DrillSession(@NotNull ApexPvPPlugin plugin,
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

        if (!plugin.isCitizensAvailable()) {
            finish("Practice bots are unavailable (Citizens required).", false);
            return false;
        }

        spawnBot();
        if (bot == null || botEntityUuid == null) {
            finish("Failed to spawn the drill bot.", false);
            return false;
        }

        active = true;
        manager.bindBot(botEntityUuid, this);
        beginRep();
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        return true;
    }

    private void spawnBot() {
        bot = CitizensAPI.getNPCRegistry().createNPC(org.bukkit.entity.EntityType.PLAYER,
                "DrillBot_" + definition.id());
        bot.setProtected(false);
        bot.spawn(arena.getSpawnB());
        if (bot.getEntity() instanceof Player botPlayer) {
            botEntityUuid = botPlayer.getUniqueId();
            botPlayer.setGameMode(GameMode.SURVIVAL);
            kit.apply(botPlayer, null);
            equipBotForBehavior(botPlayer);
        }
    }

    private void equipBotForBehavior(Player botPlayer) {
        DrillBotBehavior behavior = definition.behavior();
        botShieldRaised = false;
        if (behavior == DrillBotBehavior.HOLD_SHIELD_STRAFE) {
            botPlayer.getInventory().setItemInOffHand(new ItemStack(Material.SHIELD));
            botShieldRaised = true;
        } else if (behavior == DrillBotBehavior.AXE_PRESSURE) {
            botPlayer.getInventory().setItemInMainHand(new ItemStack(Material.NETHERITE_AXE));
        } else if (behavior == DrillBotBehavior.ESCAPE_PEARL_THROWER) {
            botPlayer.getInventory().setItemInMainHand(new ItemStack(Material.ENDER_PEARL, 16));
        }
        botPlayer.updateInventory();
    }

    private void beginRep() {
        if (!active) {
            return;
        }
        awaitingNextRep = false;
        finalRepPending = false;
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
        kit.apply(online, null);
        online.setFireTicks(0);
        online.setFallDistance(0.0f);
        online.setVelocity(new Vector(0, 0, 0));
        online.teleport(arena.getSpawnA());

        resetBot();
        resetRepContext();
        repStart = System.currentTimeMillis();
        lastActionbarAt = 0L;
        updateActionbar(true);
    }

    private void resetBot() {
        if (bot == null || botEntityUuid == null) {
            return;
        }
        Entity entity = Bukkit.getEntity(botEntityUuid);
        if (!(entity instanceof Player botPlayer)) {
            return;
        }
        botPlayer.teleport(arena.getSpawnB());
        botPlayer.setFireTicks(0);
        botPlayer.setFallDistance(0.0f);
        botPlayer.setVelocity(new Vector(0, 0, 0));
        kit.apply(botPlayer, null);
        equipBotForBehavior(botPlayer);
        botPlayer.setHealth(botPlayer.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                ? botPlayer.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()
                : 20.0);
    }

    private void resetRepContext() {
        spacedSignalSent = false;
        pearlThrown = false;
        windChargeThrown = false;
        crystalTouched = false;
        anchorCharged = false;
        cartPlaced = false;
        nextAxeSwingAt = System.currentTimeMillis() + 1_500L;
        nextPearlAt = System.currentTimeMillis() + 1_500L;
        if (definition.behavior() != DrillBotBehavior.HOLD_SHIELD_STRAFE) {
            botShieldRaised = false;
        } else {
            botShieldRaised = true;
        }
    }

    public void stop() {
        if (active) {
            finish("Practice stopped.", false);
        } else if (arenaAcquired) {
            finish("Practice stopped.", false);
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

        if (botEntityUuid != null) {
            manager.unbindBot(botEntityUuid);
        }
        destroyBot();
        clearTrackedBlocks();
        purgeLooseEntities();

        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            if (completed) {
                online.showTitle(Title.title(
                        TextUtil.parse("<gradient:#00FFAA:#FFFF55><bold>DRILL COMPLETE!</bold></gradient>"),
                        TextUtil.parse("<gray>" + definition.displayName() + " <dark_gray>•</dark_gray> <yellow>" + totalReps + " reps</yellow> <dark_gray>•</dark_gray> <aqua>" + formatTime(System.currentTimeMillis() - sessionStart) + "</aqua>"),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1300), Duration.ofMillis(250))));
                online.sendActionBar(TextUtil.parse("<green><bold>COMPLETE</bold></green> <gray>" + definition.displayName() + "</gray> <dark_gray>•</dark_gray> <yellow>best streak " + bestStreak + "</yellow>"));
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
        if (bot != null) {
            try {
                bot.destroy();
            } catch (Throwable ignored) {
            }
            bot = null;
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

        if (bot == null || botEntityUuid == null) {
            return;
        }
        Entity botEntity = Bukkit.getEntity(botEntityUuid);
        if (!(botEntity instanceof Player botPlayer) || !botPlayer.isValid()) {
            return;
        }
        if (botPlayer.getHealth() <= 0.0) {
            resetBot();
        }

        ticksInRep++;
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
        double speedBoost = hardMode ? 1.45 : 1.0;

        // Face the player.
        try {
            Location look = botLoc.clone();
            look.setDirection(toPlayer);
            botPlayer.setRotation(look.getYaw(), look.getPitch());
        } catch (Throwable ignored) {
        }

        Vector move;
        switch (definition.behavior()) {
            case HOLD_SHIELD_STRAFE -> {
                if (distance > 3.2) {
                    move = flat.clone().multiply(0.16 * speedBoost);
                } else {
                    double sign = ((ticksInRep / 35) % 2 == 0) ? 1.0 : -1.0;
                    move = perpendicular.clone().multiply(sign * 0.14 * speedBoost);
                }
            }
            case PASSIVE_STRAFE -> {
                double sign = ((ticksInRep / 40) % 2 == 0) ? 1.0 : -1.0;
                move = perpendicular.clone().multiply(sign * 0.14 * speedBoost);
                if (distance > 4.5) {
                    move.add(flat.clone().multiply(0.12 * speedBoost));
                } else if (distance < 2.2) {
                    move.subtract(flat.clone().multiply(0.10 * speedBoost));
                }
            }
            case RETREAT_RUNNER -> {
                move = flat.clone().multiply(-0.22 * speedBoost);
            }
            case ESCAPE_PEARL_THROWER -> {
                move = flat.clone().multiply(-0.18 * speedBoost);
                if (now >= nextPearlAt) {
                    nextPearlAt = now + (hardMode ? 1_600L : 2_600L);
                    Vector away = flat.clone().multiply(-1.0).setY(0.18);
                    try {
                        botPlayer.launchProjectile(EnderPearl.class, away.multiply(0.9));
                    } catch (Throwable ignored) {
                    }
                    accept(DrillSignal.BOT_PEARL_THROWN);
                }
            }
            case AXE_PRESSURE -> {
                if (distance > 2.4) {
                    move = flat.clone().multiply(0.19 * speedBoost);
                } else {
                    move = perpendicular.clone().multiply(0.05 * speedBoost);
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
            default -> move = new Vector();
        }

        // Keep bots inside the arena bounds by steering back toward spawn if needed.
        Location next = botLoc.clone().add(move);
        if (!arena.getBounds().contains(next)) {
            Location spawn = arena.getSpawnB();
            Vector home = spawn.toVector().subtract(botLoc.toVector()).setY(0.0);
            if (home.lengthSquared() > 0.01) {
                move = home.normalize().multiply(0.2 * speedBoost);
            }
        }
        Vector currentVelocity = botPlayer.getVelocity();
        botPlayer.setVelocity(new Vector(move.getX(), currentVelocity.getY(), move.getZ()));
    }

    private void updateActionbar(boolean force) {
        Player online = Bukkit.getPlayer(playerUuid);
        if (online == null || !online.isOnline()) {
            return;
        }
        lastActionbarAt = System.currentTimeMillis();
        String state = grader.isFailed() ? "<red>FAILED</red>"
                : "<yellow>" + grader.progress() + "/" + grader.total() + "</yellow>";
        long elapsed = Math.max(0L, System.currentTimeMillis() - repStart);
        online.sendActionBar(TextUtil.parse(
                "<gradient:#00FFAA:#00AAFF><bold>" + definition.displayName() + "</bold></gradient> "
                        + "<dark_gray>•</dark_gray> <gray>Rep <yellow>" + repNumber + "/" + totalReps + "</yellow></gray> "
                        + "<dark_gray>•</dark_gray> " + state
                        + " <dark_gray>•</dark_gray> <gray>Streak <green>" + streak + "</green></gray> "
                        + "<dark_gray>•</dark_gray> <gray>" + formatTime(elapsed) + "</gray>"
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
        Entity entity = Bukkit.getEntity(botEntityUuid);
        if (entity instanceof Player botPlayer) {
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
        repsCompleted++;
        streak++;
        if (streak > bestStreak) {
            bestStreak = streak;
        }
        awaitingNextRep = true;
        finalRepPending = repsCompleted >= totalReps;
        nextRepAt = System.currentTimeMillis() + PASS_FEEDBACK_MILLIS;

        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            online.showTitle(Title.title(
                    TextUtil.parse("<green><bold>PASS</bold></green>"),
                    TextUtil.parse("<gray>" + definition.displayName() + " <dark_gray>•</dark_gray> <yellow>" + formatTime(elapsed) + "</yellow></gray>"),
                    Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(700), Duration.ofMillis(150))));
            online.sendActionBar(TextUtil.parse("<green><bold>PASS (" + formatTime(elapsed) + ")</bold></green> <dark_gray>•</dark_gray> <gray>Rep <yellow>" + repsCompleted + "/" + totalReps + "</yellow></gray> <dark_gray>•</dark_gray> <gray>Streak <green>" + streak + "</green></gray>"));
            online.playSound(online.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.4f);
        }
        repNumber = Math.min(totalReps, repsCompleted + 1);
    }

    private void failRep(String reason) {
        if (awaitingNextRep) {
            return;
        }
        streak = 0;
        awaitingNextRep = true;
        finalRepPending = false;
        nextRepAt = System.currentTimeMillis() + FAIL_FEEDBACK_MILLIS;

        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null && online.isOnline()) {
            online.showTitle(Title.title(
                    TextUtil.parse("<red><bold>FAIL</bold></red>"),
                    TextUtil.parse("<gray>" + reason + "</gray>"),
                    Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(500), Duration.ofMillis(120))));
            online.sendActionBar(TextUtil.parse("<red><bold>FAIL: " + reason + "</bold></red> <dark_gray>•</dark_gray> <gray>Rep <yellow>" + repNumber + "/" + totalReps + "</yellow></gray>"));
            online.playSound(online.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
        }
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
    public int repsCompleted() { return repsCompleted; }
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
