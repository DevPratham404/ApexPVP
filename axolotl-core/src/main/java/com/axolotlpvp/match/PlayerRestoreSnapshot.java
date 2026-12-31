package com.axolotlpvp.match;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaManager;
import com.axolotlpvp.arena.SafeSpawnFinder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of a player's exact inventory, health, effects, and location
 * taken before entering a match, guaranteeing zero inventory loss or duplication.
 */
public class PlayerRestoreSnapshot {

    private final ItemStack[] contents;
    private final ItemStack[] armor;
    private final ItemStack offHand;

    private final double health;
    private final int foodLevel;
    private final float saturation;
    private final List<PotionEffect> activeEffects;
    private final int level;
    private final float exp;
    private final GameMode gameMode;
    private final boolean allowFlight;
    private final boolean isFlying;
    private final Location returnLocation;

    public PlayerRestoreSnapshot(@NotNull Player player) {
        Objects.requireNonNull(player, "player cannot be null");

        ItemStack[] invContents = player.getInventory().getContents();
        this.contents = new ItemStack[invContents.length];
        for (int i = 0; i < invContents.length; i++) {
            if (invContents[i] != null) {
                this.contents[i] = invContents[i].clone();
            }
        }

        ItemStack[] invArmor = player.getInventory().getArmorContents();
        this.armor = new ItemStack[invArmor.length];
        for (int i = 0; i < invArmor.length; i++) {
            if (invArmor[i] != null) {
                this.armor[i] = invArmor[i].clone();
            }
        }

        ItemStack off = player.getInventory().getItemInOffHand();
        this.offHand = off != null ? off.clone() : null;

        this.health = player.getHealth();
        this.foodLevel = player.getFoodLevel();
        this.saturation = player.getSaturation();
        this.activeEffects = new ArrayList<>(player.getActivePotionEffects());
        this.level = player.getLevel();
        this.exp = player.getExp();
        this.gameMode = player.getGameMode();
        this.allowFlight = player.getAllowFlight();
        this.isFlying = player.isFlying();
        this.returnLocation = player.getLocation().clone();
    }

    /**
     * Safely restores the player's pristine inventory, vitals, and position.
     */
    public void restore(@NotNull Player player) {
        restore(player, false);
    }

    /**
     * Restores the pre-match state and teleports the player back.
     *
     * @param teleportToLobby when true, ignore the saved return location and use the default
     *                        world spawn (the server lobby); when false, use the saved location
     *                        unless it points into an arena world/bounds.
     */
    public void restore(@NotNull Player player, boolean teleportToLobby) {
        applyState(player);
        teleportHome(player, teleportToLobby);
        player.updateInventory();
    }

    /**
     * Applies inventory, vitals, effects, game mode, and flight state without moving the player.
     */
    public void applyState(@NotNull Player player) {
        player.getInventory().clear();

        // Restore inventory items
        ItemStack[] restoredContents = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null) {
                restoredContents[i] = contents[i].clone();
            }
        }
        player.getInventory().setContents(restoredContents);

        // Restore armor
        ItemStack[] restoredArmor = new ItemStack[armor.length];
        for (int i = 0; i < armor.length; i++) {
            if (armor[i] != null) {
                restoredArmor[i] = armor[i].clone();
            }
        }
        player.getInventory().setArmorContents(restoredArmor);

        // Restore offhand
        player.getInventory().setItemInOffHand(offHand != null ? offHand.clone() : null);

        // Clear match potion effects and restore original ones
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        for (PotionEffect effect : activeEffects) {
            player.addPotionEffect(effect);
        }

        // Restore vitals
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHealth != null ? maxHealth.getValue() : 20.0;
        player.setHealth(Math.min(health, maxHp));
        player.setFoodLevel(foodLevel);
        player.setSaturation(saturation);
        player.setLevel(level);
        player.setExp(exp);
        player.setFireTicks(0);

        // Reset attack speed to standard (in case kit had combo mode)
        AttributeInstance attackSpeed = player.getAttribute(Attribute.ATTACK_SPEED);
        if (attackSpeed != null) {
            attackSpeed.setBaseValue(4.0);
        }

        player.setGameMode(gameMode);
        player.setAllowFlight(allowFlight);
        player.setFlying(isFlying);
        player.setInvulnerable(false);
        try {
            player.setWorldBorder(null);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Teleports the player to the resolved lobby/return location, loading the target chunk
     * first and falling back to async teleport if the synchronous call is refused.
     *
     * @return true when the synchronous teleport was accepted
     */
    public boolean teleportHome(@NotNull Player player, boolean teleportToLobby) {
        Location targetLoc = resolveTargetLocation(teleportToLobby);
        if (targetLoc == null) {
            return false;
        }
        World targetWorld = targetLoc.getWorld();
        if (targetWorld != null) {
            try {
                targetWorld.getChunkAt(targetLoc.getBlockX() >> 4, targetLoc.getBlockZ() >> 4);
            } catch (Throwable ignored) {
            }
        }
        try {
            if (player.teleport(targetLoc)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            player.teleportAsync(targetLoc);
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * Resolves a safe destination for this snapshot. Saved locations inside an arena
     * world (the source of the "stuck in arena after rejoin" bug) are always replaced
     * with the default world lobby spawn.
     */
    @Nullable
    public Location resolveTargetLocation(boolean teleportToLobby) {
        Location target = returnLocation == null ? null : returnLocation.clone();
        if (teleportToLobby || target == null || target.getWorld() == null || isArenaLocation(target)) {
            Location lobby = resolveLobbySpawn();
            if (lobby != null) {
                return lobby;
            }
            target = returnLocation == null ? null : returnLocation.clone();
        }
        return target;
    }

    /**
     * Returns true when the location is inside the configured arena world or any arena bounds.
     */
    public static boolean isArenaLocation(@Nullable Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        World world = location.getWorld();
        try {
            AxolotlPvPPlugin plugin = AxolotlPvPPlugin.getInstance();
            if (plugin != null) {
                ArenaManager arenaManager = plugin.getArenaManager();
                if (arenaManager != null) {
                    World arenaWorld = arenaManager.getArenaWorld();
                    if (arenaWorld != null && arenaWorld.equals(world)) {
                        return true;
                    }
                    if (arenaManager.findInstanceAt(location) != null) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return world.getName() != null && world.getName().equalsIgnoreCase("axolotl_arenas");
    }

    /**
     * Resolves the server lobby spawn: the first (default) world's spawn, safely snapped
     * to solid ground when possible.
     */
    @Nullable
    public static Location resolveLobbySpawn() {
        try {
            List<World> worlds = Bukkit.getWorlds();
            if (worlds == null || worlds.isEmpty()) {
                return null;
            }
            World defaultWorld = worlds.get(0);
            if (defaultWorld == null) {
                return null;
            }
            Location spawn = defaultWorld.getSpawnLocation().clone();
            try {
                Location safe = SafeSpawnFinder.resolveSafeSpawn(spawn);
                if (safe != null && SafeSpawnFinder.isSafeStanding(safe)) {
                    return safe;
                }
            } catch (Throwable ignored) {
            }
            return spawn;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @NotNull
    public Location getReturnLocation() {
        return returnLocation.clone();
    }
}
