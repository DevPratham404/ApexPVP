package com.axolotlpvp.arena.listener;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.arena.ArenaManager;
import com.axolotlpvp.arena.ArenaState;
import com.axolotlpvp.arena.BlockPos;
import com.axolotlpvp.kit.KitRules;
import com.axolotlpvp.match.Match;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * High-performance event listener that intercepts world modifications within active arenas
 * and captures pristine block snapshots for zero-lag rollback.
 */
public class BlockTrackerListener implements Listener {

    private final ArenaManager arenaManager;

    public BlockTrackerListener(@NotNull ArenaManager arenaManager) {
        this.arenaManager = Objects.requireNonNull(arenaManager, "arenaManager cannot be null");
    }

    private boolean isDrillEditor(@NotNull Player player, @NotNull ArenaInstance instance) {
        AxolotlPvPPlugin plugin = AxolotlPvPPlugin.getInstance();
        if (plugin == null || plugin.getPracticeManager() == null) {
            return false;
        }
        var session = plugin.getPracticeManager().getSession(player);
        return session != null && session.isActive() && session.arena() == instance;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance == null) return;

        // Block modifications outside of active matches are strictly prohibited
        if (instance.getState() != ArenaState.IN_USE
                || (!isDrillEditor(event.getPlayer(), instance)
                    && (!instance.getTemplate().isAllowBlockBreak()
                        || !kitAllows(event.getPlayer(), instance, false)))) {
            event.setCancelled(true);
            return;
        }

        instance.getRollbackSnapshot().recordOriginal(block);
        instance.getHazardIndex().remove(BlockPos.of(block));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Block block = event.getBlock();
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance == null) return;

        // Verify state and build permission
        boolean drillEditor = isDrillEditor(event.getPlayer(), instance);
        if (instance.getState() != ArenaState.IN_USE
                || (!drillEditor
                    && (!instance.getTemplate().isAllowBuild()
                        || !kitAllows(event.getPlayer(), instance, true)))) {
            event.setCancelled(true);
            return;
        }

        // Enforce arena vertical boundary height limits
        int y = block.getY();
        if (y < instance.getTemplate().getMinBuildY() || y > instance.getTemplate().getMaxBuildY()) {
            event.setCancelled(true);
            return;
        }

        // Record the pristine state before the placed block replaced it (e.g., Air, TallGrass)
        instance.getRollbackSnapshot().recordOriginal(event.getBlockReplacedState());
        instance.getHazardIndex().addIfHazard(block);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        Block block = event.getBlockClicked().getRelative(event.getBlockFace());
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance == null) return;

        if (instance.getState() != ArenaState.IN_USE
                || (!isDrillEditor(event.getPlayer(), instance)
                    && (!instance.getTemplate().isAllowBuild()
                        || !kitAllows(event.getPlayer(), instance, true)))) {
            event.setCancelled(true);
            return;
        }

        int y = block.getY();
        if (y < instance.getTemplate().getMinBuildY() || y > instance.getTemplate().getMaxBuildY()) {
            event.setCancelled(true);
            return;
        }

        instance.getRollbackSnapshot().recordOriginal(block);
        instance.getHazardIndex().addIfHazard(block);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        Block block = event.getBlockClicked();
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance == null) return;

        if (instance.getState() != ArenaState.IN_USE
                || (!isDrillEditor(event.getPlayer(), instance)
                    && (!instance.getTemplate().isAllowBlockBreak()
                        || !kitAllows(event.getPlayer(), instance, false)))) {
            event.setCancelled(true);
            return;
        }

        instance.getRollbackSnapshot().recordOriginal(block);
        instance.getHazardIndex().remove(BlockPos.of(block));
    }

    /**
     * When an arena is occupied by a match, the active kit rules also gate building and
     * breaking. Outside a match (e.g. editing), only the arena template matters.
     */
    private boolean kitAllows(@NotNull Player player, @NotNull ArenaInstance instance, boolean build) {
        AxolotlPvPPlugin plugin = AxolotlPvPPlugin.getInstance();
        if (plugin == null || plugin.getMatchManager() == null) {
            return true;
        }
        Match match = plugin.getMatchManager().getMatch(player);
        if (match == null || match.getArena() != instance) {
            return true;
        }
        KitRules rules = match.getKit().getRules();
        return build ? rules.allowBuild() : rules.allowBlockBreak();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
            if (instance != null && instance.getState() == ArenaState.IN_USE) {
                instance.getRollbackSnapshot().recordOriginal(block);
                instance.getHazardIndex().remove(BlockPos.of(block));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
            if (instance != null && instance.getState() == ArenaState.IN_USE) {
                instance.getRollbackSnapshot().recordOriginal(block);
                instance.getHazardIndex().remove(BlockPos.of(block));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLiquidSpread(BlockFromToEvent event) {
        Block toBlock = event.getToBlock();
        ArenaInstance instance = arenaManager.findInstanceAt(toBlock.getLocation());
        if (instance != null && instance.getState() == ArenaState.IN_USE) {
            instance.getRollbackSnapshot().recordOriginal(toBlock);
            instance.getHazardIndex().addIfHazard(toBlock);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        Block block = event.getBlock();
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance != null && instance.getState() == ArenaState.IN_USE) {
            instance.getRollbackSnapshot().recordOriginal(block);
            instance.getHazardIndex().remove(BlockPos.of(block));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        Block block = event.getBlock();
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance != null && instance.getState() == ArenaState.IN_USE) {
            instance.getRollbackSnapshot().recordOriginal(block);
            instance.getHazardIndex().remove(BlockPos.of(block));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        Block block = event.getBlock();
        ArenaInstance instance = arenaManager.findInstanceAt(block.getLocation());
        if (instance != null && instance.getState() == ArenaState.IN_USE) {
            instance.getRollbackSnapshot().recordOriginal(block);
            instance.getHazardIndex().addIfHazard(block);
        }
    }
}
