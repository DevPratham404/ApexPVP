package com.axolotlpvp.practice;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchState;
import com.axolotlpvp.match.types.BotMatch;
import com.axolotlpvp.match.types.TeamBotMatch;
import com.axolotlpvp.practice.drills.DrillDefinition;
import com.axolotlpvp.practice.drills.DrillSession;
import com.axolotlpvp.practice.gui.DrillProgressGui;
import com.axolotlpvp.practice.gui.PracticeGui;
import com.axolotlpvp.training.bot.BotTierProfile;
import com.axolotlpvp.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates the standalone practice hub: hub/drill GUI navigation,
 * bot-fight launches, active drill sessions, and shutdown cleanup.
 */
public class PracticeManager {

    private final AxolotlPvPPlugin plugin;
    private final PracticeGui gui;
    private final DrillProgressGui progressGui;
    private final Map<UUID, DrillSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, DrillSession> botBindings = new ConcurrentHashMap<>();

    public PracticeManager(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.gui = new PracticeGui(plugin);
        this.progressGui = new DrillProgressGui(plugin);
    }

    @NotNull
    public PracticeGui getGui() {
        return gui;
    }

    @NotNull
    public DrillProgressGui getProgressGui() {
        return progressGui;
    }

    /** Opens the live progress & options menu for the player's active drill. */
    public boolean openProgress(@NotNull Player player) {
        DrillSession session = getSession(player);
        if (session == null) {
            TextUtil.sendPrefixed(player, "<gray>You are not in a practice drill.");
            return false;
        }
        progressGui.open(player, session);
        return true;
    }

    /** Restarts the player's active drill from rep 1. */
    public boolean restartDrill(@NotNull Player player) {
        DrillSession session = getSession(player);
        if (session == null) {
            TextUtil.sendPrefixed(player, "<gray>You are not in a practice drill.");
            return false;
        }
        session.restart();
        return true;
    }

    // ------------------------------------------------------------------
    // GUI navigation
    // ------------------------------------------------------------------

    public void openHub(@NotNull Player player) {
        gui.openMain(player);
    }

    public void openBotFights(@NotNull Player player) {
        gui.openBotFights(player);
    }

    public void openKitSelect(@NotNull Player player, @NotNull BotFightMode mode) {
        gui.openKitSelect(player, mode);
    }

    public void openKitSelect(@NotNull Player player, @NotNull BotFightMode mode,
                              @Nullable com.axolotlpvp.ui.gui.KitMenuLayout.Category category, int page) {
        gui.openKitSelect(player, mode, category, page);
    }

    public void openTierSelect(@NotNull Player player, @NotNull BotFightMode mode, @NotNull String kitId) {
        gui.openTierSelect(player, mode, kitId);
    }

    public void openDrills(@NotNull Player player, int categoryIndex, boolean hardMode) {
        gui.openDrills(player, categoryIndex, hardMode);
    }

    // ------------------------------------------------------------------
    // Bot fights
    // ------------------------------------------------------------------

    public boolean startBotFight(@NotNull Player player,
                                 @NotNull BotFightMode mode,
                                 @NotNull String kitId,
                                 @NotNull BotTierProfile tier) {
        if (!plugin.isVexBotAvailable()) {
            TextUtil.sendPrefixed(player, "<red>Practice Bot combat is currently unavailable (VexBot is required).");
            return false;
        }
        if (isInDrill(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a practice drill. Use /practice stop first.");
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

        Kit kit = plugin.getKitManager().getKit(kitId);
        if (kit == null || !kit.isEnabled()) {
            TextUtil.sendPrefixed(player, "<red>Kit '<gold>" + kitId + "</gold>' is unavailable.");
            return false;
        }

        ArenaInstance arena = plugin.getArenaManager().findAvailableInstanceForKit(kit.getId());
        if (arena == null) {
            TextUtil.sendPrefixed(player, "<yellow>No arenas are currently available for this kit. Please try again in a moment...");
            return false;
        }

        Match match;
        if (mode == BotFightMode.SOLO) {
            match = new BotMatch(plugin, arena, kit, player, tier);
        } else {
            match = new TeamBotMatch(plugin, arena, kit, player, mode, tier);
        }
        plugin.getMatchManager().registerMatch(match);
        match.start();
        if (match.getState() != MatchState.COUNTDOWN) {
            return false;
        }

        TextUtil.sendPrefixed(player, "<green>" + mode.displayName() + " practice started with kit <gold>"
                + kit.getId() + "</gold> against <gold>" + tier.id() + "</gold> bots! Use <yellow>/practice stop</yellow> to leave.");
        return true;
    }

    // ------------------------------------------------------------------
    // Drills
    // ------------------------------------------------------------------

    public boolean startDrill(@NotNull Player player,
                              @NotNull DrillDefinition definition,
                              boolean hardMode) {
        if (isInDrill(player)) {
            TextUtil.sendPrefixed(player, "<red>You are already in a practice drill. Use <yellow>/practice stop</yellow> to finish it.");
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
        if (!plugin.isVexBotAvailable()) {
            TextUtil.sendPrefixed(player, "<red>Practice drills are currently unavailable (VexBot is required).");
            return false;
        }

        Kit kit = plugin.getKitManager().getKit(definition.kitId());
        if (kit == null || !kit.isEnabled()) {
            TextUtil.sendPrefixed(player, "<red>Drill kit '<gold>" + definition.kitId() + "</gold>' is unavailable.");
            return false;
        }

        ArenaInstance arena = plugin.getArenaManager().findAvailableDrillArena();
        if (arena == null) {
            TextUtil.sendPrefixed(player, "<yellow>No drill arenas are currently available. Please try again in a moment...");
            return false;
        }

        int reps = definition.defaultReps();
        if (plugin.getConfig() != null) {
            reps = plugin.getConfig().getInt("practice.drills.reps", reps);
        }
        reps = Math.max(1, reps);

        DrillSession session = new DrillSession(plugin, this, player, definition, arena, kit, reps, hardMode);
        sessions.put(player.getUniqueId(), session);
        if (!session.start()) {
            sessions.remove(player.getUniqueId(), session);
            return false;
        }

        TextUtil.sendPrefixed(player, "<green>Started drill <gold>" + definition.displayName() + "</gold> <gray>("
                + reps + " reps" + (hardMode ? ", HARD" : "") + ")</gray> in the private practice arena. "
                + "<gray>Use the <yellow>Clock</yellow> in your hotbar for progress, or drop it / <yellow>/practice stop</yellow> to leave.</gray>");
        return true;
    }

    @Nullable
    public DrillSession getSession(@NotNull Player player) {
        return getSession(player.getUniqueId());
    }

    @Nullable
    public DrillSession getSession(@NotNull UUID playerUuid) {
        return sessions.get(playerUuid);
    }

    @Nullable
    public DrillSession getSessionByBot(@Nullable UUID botUuid) {
        return botUuid == null ? null : botBindings.get(botUuid);
    }

    public boolean isInDrill(@NotNull Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    public boolean isInDrillArena(@Nullable ArenaInstance arena) {
        if (arena == null) {
            return false;
        }
        return getSessionInArena(arena) != null;
    }

    @Nullable
    public DrillSession getSessionInArena(@Nullable ArenaInstance arena) {
        if (arena == null) {
            return null;
        }
        for (DrillSession session : sessions.values()) {
            if (session.isActive() && session.arena() == arena) {
                return session;
            }
        }
        return null;
    }

    public void bindBot(@NotNull UUID botUuid, @NotNull DrillSession session) {
        botBindings.put(botUuid, session);
    }

    public void unbindBot(@Nullable UUID botUuid) {
        if (botUuid != null) {
            botBindings.remove(botUuid);
        }
    }

    public void onSessionFinished(@NotNull DrillSession session) {
        sessions.remove(session.playerUuid(), session);
        if (session.botEntityUuid() != null) {
            botBindings.remove(session.botEntityUuid(), session);
        }
    }

    public int getRollbackBlocksPerTick() {
        return plugin.getConfig() != null
                ? plugin.getConfig().getInt("arenas.rollback.blocks-per-tick", 250)
                : 250;
    }

    // ------------------------------------------------------------------
    // Stop / shutdown
    // ------------------------------------------------------------------

    public boolean stop(@NotNull Player player) {
        DrillSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            session.stop();
            TextUtil.sendPrefixed(player, "<green>Practice stopped.");
            return true;
        }

        Match match = plugin.getMatchManager().getMatch(player);
        if (match != null && (match instanceof BotMatch || match instanceof TeamBotMatch)) {
            // Practice matches end immediately and cleanly; no celebration wait.
            match.cleanup();
            TextUtil.sendPrefixed(player, "<green>Practice stopped.");
            return true;
        }
        if (match != null) {
            if (match.forfeit(player)) {
                TextUtil.sendPrefixed(player, "<green>Practice stopped.");
                return true;
            }
        }
        TextUtil.sendPrefixed(player, "<gray>You are not in a practice session.");
        return false;
    }

    /**
     * Called from {@code onDisable()} and reload shutdown paths. Cancels every
     * active drill, removes its NPC/blocks/entities, restores the player, and
     * releases the arena.
     */
    public void shutdown() {
        for (UUID uuid : new ArrayList<>(sessions.keySet())) {
            DrillSession session = sessions.get(uuid);
            if (session == null) {
                continue;
            }
            try {
                session.stop();
            } catch (Throwable t) {
                plugin.getLogger().warning("Error stopping practice drill for " + uuid + ": " + t.getMessage());
            }
        }
        sessions.clear();
        botBindings.clear();
    }
}
