package com.axolotlpvp.training;

import com.axolotlpvp.arena.BlockPos;
import org.bukkit.block.Block;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import io.papermc.paper.event.player.PlayerArmSwingEvent;

/**
 * Translates Bukkit events into per-tick action flags on the active recording
 * session. Every handler is a cheap map lookup when no match is being recorded.
 */
public final class TrainingDataListener implements Listener {

    private final DuelDataRecorder recorder;

    public TrainingDataListener(@NotNull DuelDataRecorder recorder) {
        this.recorder = recorder;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmSwing(@NotNull PlayerArmSwingEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session != null) {
            session.onAttack(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJump(@NotNull PlayerJumpEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session != null) {
            session.onJump(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(@NotNull PlayerInteractEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        Action action = event.getAction();
        if (action == Action.RIGHT_CLICK_BLOCK) {
            Block block = event.getClickedBlock();
            if (block == null) {
                return;
            }
            int actionType = isBlockItem(event.getItem())
                    ? RecorderSchema.USE_BLOCK_PLACE : RecorderSchema.USE_ITEM;
            BlockPos pos = BlockPos.of(block);
            session.onUseTarget(event.getPlayer(),
                    pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5,
                    RecorderSchema.faceId(event.getBlockFace()),
                    RecorderSchema.blockId(block.getType()),
                    actionType);
        } else if (action == Action.RIGHT_CLICK_AIR) {
            session.onUseItem(event.getPlayer(), RecorderSchema.USE_ITEM);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteractEntity(@NotNull PlayerInteractEntityEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session != null) {
            session.onUseEntity(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        Block block = event.getBlockPlaced();
        BlockPos pos = BlockPos.of(block);
        session.onUseTarget(event.getPlayer(),
                pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5,
                RecorderSchema.faceId(event.getBlockAgainst().getFace(block)),
                RecorderSchema.blockId(block.getType()),
                RecorderSchema.USE_BLOCK_PLACE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmpty(@NotNull PlayerBucketEmptyEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        Block block = event.getBlock();
        BlockPos pos = BlockPos.of(block);
        Material liquid = switch (event.getBucket()) {
            case WATER_BUCKET -> Material.WATER;
            case LAVA_BUCKET -> Material.LAVA;
            case POWDER_SNOW_BUCKET -> Material.POWDER_SNOW;
            default -> block.getType();
        };
        session.onUseTarget(event.getPlayer(),
                pos.x() + 0.5, pos.y() + 0.5, pos.z() + 0.5,
                RecorderSchema.faceId(event.getBlockFace()),
                RecorderSchema.blockId(liquid),
                RecorderSchema.USE_BLOCK_PLACE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(@NotNull PlayerItemConsumeEvent event) {
        MatchRecordingSession session = recorder.getSession(event.getPlayer());
        if (session != null) {
            session.onConsume(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileLaunch(@NotNull ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player) {
            MatchRecordingSession session = recorder.getSession(player);
            if (session != null) {
                session.onProjectile(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(@NotNull EntityDamageByEntityEvent event) {
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker != null) {
            MatchRecordingSession session = recorder.getSession(attacker);
            if (session != null) {
                session.onDamageDealt(attacker, event.getFinalDamage(), event.isCritical());
            }
        }
        if (event.getEntity() instanceof Player victim) {
            MatchRecordingSession session = recorder.getSession(victim);
            if (session != null) {
                session.onDamageTaken(victim, event.getFinalDamage());
            }
        }
    }

    @Nullable
    private static Player resolveAttacker(@NotNull Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile) {
            if (projectile.getShooter() instanceof Player player) {
                return player;
            }
        }
        return null;
    }

    private static boolean isBlockItem(@Nullable ItemStack item) {
        return item != null && !item.getType().isAir() && item.getType().isBlock();
    }
}
