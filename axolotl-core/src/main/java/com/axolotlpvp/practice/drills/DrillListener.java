package com.axolotlpvp.practice.drills;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.practice.PracticeManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.WindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.UUID;

/**
 * Translates real Bukkit combat/build/movement events into drill signals.
 * Only events belonging to an active drill session are inspected.
 */
public class DrillListener implements Listener {

    private final AxolotlPvPPlugin plugin;

    public DrillListener(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    private PracticeManager manager() {
        return plugin.getPracticeManager();
    }

    /**
     * Melee hits are graded straight off the attack packet. The event fires
     * for every attack the server accepts (in range, not spectator) even while
     * a freshly spawned VexBot reports {@code hasClientLoaded() == false} and
     * swallows the damage, or while a raised shield absorbs the hit. Grading
     * the input here keeps melee drills reliable from the very first rep.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPreAttack(io.papermc.paper.event.player.PrePlayerAttackEntityEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !event.willAttack()) {
            return;
        }
        Player attacker = event.getPlayer();
        Entity victim = event.getAttacked();
        if (attacker == victim) {
            return;
        }
        DrillSession session = manager.getSession(attacker);
        if (session != null && session.knowsBot(victim.getUniqueId()) && !session.isAwaitingNextRep()) {
            handleBotHit(session, attacker);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        Entity victim = event.getEntity();
        Entity damager = event.getDamager();

        // Wind charge hit launched by the drill player.
        if (damager instanceof Projectile windProj && windProj instanceof WindCharge
                && windProj.getShooter() instanceof Player shooter) {
            DrillSession session = manager.getSession(shooter);
            if (session != null && session.knowsBot(victim.getUniqueId()) && !session.isAwaitingNextRep()) {
                session.accept(DrillSignal.PLAYER_WIND_CHARGE_HIT);
                return;
            }
        }

        // Projectile damaging the drill bot. Direct melee swings are graded in
        // onPreAttack, which fires even if the damage itself is refused.
        Player directAttacker = damager instanceof Player p ? p : null;
        Player projectileAttacker = damager instanceof Projectile projectile
                && projectile.getShooter() instanceof Player p ? p : null;
        if (projectileAttacker != null && victim != projectileAttacker) {
            DrillSession session = manager.getSession(projectileAttacker);
            if (session != null && session.knowsBot(victim.getUniqueId()) && !session.isAwaitingNextRep()) {
                // Grade every landed hit, even when another plugin cancels the
                // damage (a raised shield nullifies it, and teleport-protection
                // plugins like EssentialsX cancel PvP damage to freshly
                // teleported defenders). The drill is graded on player input.
                handleBotHit(session, projectileAttacker);
                return;
            }
        }
        Player attacker = directAttacker != null ? directAttacker : projectileAttacker;

        // End crystal damaged by the player.
        if (victim instanceof EnderCrystal && attacker != null) {
            DrillSession session = manager.getSession(attacker);
            if (session != null && !session.isAwaitingNextRep()) {
                session.trackEntity(victim);
                session.accept(DrillSignal.PLAYER_CRYSTAL_HIT);
                return;
            }
        }

        // TNT minecart struck/detonated by the player.
        if (victim instanceof Minecart && attacker != null) {
            DrillSession session = manager.getSession(attacker);
            if (session != null && !session.isAwaitingNextRep()) {
                session.trackEntity(victim);
                session.accept(DrillSignal.PLAYER_CART_DETONATED);
                return;
            }
        }

        // Bot hitting the player while the player is blocking.
        DrillSession botSession = manager.getSessionByBot(damager.getUniqueId());
        if (botSession != null && victim instanceof Player player && botSession.playerUuid().equals(player.getUniqueId())) {
            if (botSession.definition().behavior() == DrillBotBehavior.AXE_PRESSURE && isBlocking(player)) {
                botSession.failExternal("You blocked into the axe");
            }
        }
    }

    private boolean isAxe(Player attacker) {
        ItemStack main = attacker.getInventory().getItemInMainHand();
        Material hand = main != null ? main.getType() : Material.AIR;
        return hand.name().endsWith("_AXE") || hand == Material.WOODEN_AXE;
    }

    private void handleBotHit(DrillSession session, Player attacker) {
        ItemStack main = attacker.getInventory().getItemInMainHand();
        Material hand = main != null ? main.getType() : Material.AIR;
        boolean axe = isAxe(attacker);
        boolean mace = hand == Material.MACE;

        // In 26.3 the Lunge enchant fires on a spear attack, launching the
        // attacker forward. Grade the spear strike as the lunge input.
        if (hand.name().contains("SPEAR")) {
            session.accept(DrillSignal.PLAYER_RIPTIDE);
            return;
        }
        if (axe && session.isBotShieldRaised()) {
            session.accept(DrillSignal.PLAYER_AXE_HIT_SHIELD);
            return;
        }
        if (mace) {
            boolean falling = attacker.getFallDistance() > 0.5f || !attacker.isOnGround();
            session.accept(falling ? DrillSignal.PLAYER_MACE_SMASH : DrillSignal.PLAYER_MACE_HIT);
            return;
        }
        session.accept(DrillSignal.PLAYER_HIT);
    }

    private boolean holdingTotem(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        ItemStack off = player.getInventory().getItemInOffHand();
        return (main != null && main.getType() == Material.TOTEM_OF_UNDYING)
                || (off != null && off.getType() == Material.TOTEM_OF_UNDYING);
    }

    private boolean isBlocking(Player player) {
        try {
            return player.isBlocking();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        Entity entity = event.getEntity();
        double remaining = entity instanceof org.bukkit.entity.LivingEntity living
                ? living.getHealth() - event.getFinalDamage()
                : 1.0;

        if (entity instanceof Player player) {
            DrillSession playerSession = manager.getSession(player);
            if (playerSession != null) {
                if (event.getCause() == EntityDamageEvent.DamageCause.FALL
                        || event.getCause() == EntityDamageEvent.DamageCause.VOID) {
                    event.setCancelled(true);
                    return;
                }
                if (remaining <= 0.0) {
                    // Let a real totem save work like it does in a MCPvP/PvPHQ match.
                    if (!holdingTotem(player)) {
                        event.setCancelled(true);
                        player.setHealth(20.0);
                        playerSession.failExternal("You died");
                    }
                }
                return;
            }
        }

        DrillSession botSession = manager.getSessionByBot(entity.getUniqueId());
        if (botSession == null) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.FIRE || cause == EntityDamageEvent.DamageCause.FIRE_TICK
                || cause == EntityDamageEvent.DamageCause.LAVA || cause == EntityDamageEvent.DamageCause.HOT_FLOOR) {
            botSession.accept(DrillSignal.BOT_FIRE_DAMAGE);
        } else if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            botSession.accept(DrillSignal.BOT_CRYSTAL_DAMAGE);
        }
        if (remaining <= 0.0 && entity instanceof org.bukkit.entity.LivingEntity living) {
            event.setCancelled(true);
            living.setHealth(20.0);
        }
    }

    /**
     * Modern Paper routes damage to minecarts through {@link VehicleDamageEvent}
     * instead of {@link EntityDamageByEntityEvent}. A TNT minecart that is
     * destroyed while moving (or shot by a projectile) is primed by this hit.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onVehicleDamage(VehicleDamageEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !(event.getVehicle() instanceof Minecart cart)) {
            return;
        }
        Entity attacker = event.getAttacker();
        Player player = null;
        if (attacker instanceof Player p) {
            player = p;
        } else if (attacker instanceof Projectile projectile && projectile.getShooter() instanceof Player p) {
            player = p;
        }
        if (player == null) {
            return;
        }
        DrillSession session = manager.getSession(player);
        if (session == null || session.isAwaitingNextRep()) {
            return;
        }
        session.trackEntity(cart);
        session.accept(DrillSignal.PLAYER_CART_DETONATED);
        // Vanilla only primes a destroyed minecart that is moving at >= 0.1/tick
        // at the moment of the hit, and friction halves the velocity every tick
        // (plus packet order varies), which made the same hit randomly drop the
        // item instead of exploding. A cart that was actually rolling gets a
        // clean strike: mark it clearly in motion before the damage resolves.
        // A stationary cart is left alone and still just drops its item.
        if (cart instanceof org.bukkit.entity.minecart.ExplosiveMinecart tnt
                && tnt.getFuseTicks() < 0 && !event.isCancelled()) {
            org.bukkit.util.Vector velocity = cart.getVelocity();
            double speed = Math.hypot(velocity.getX(), velocity.getZ());
            if (speed > 0.005) {
                cart.setVelocity(new org.bukkit.util.Vector(
                        velocity.getX() / speed * 0.25, velocity.getY(), velocity.getZ() / speed * 0.25));
            }
        } else if (cart instanceof org.bukkit.entity.minecart.ExplosiveMinecart) {
            // A cart whose fuse is already burning must not be destroyed (and
            // silently defused by dropping its item) by extra hits. Let it blow.
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        Block block = event.getBlockPlaced();
        session.trackBlock(block);
        Material type = block.getType();
        if (type == Material.RESPAWN_ANCHOR) {
            session.accept(DrillSignal.PLAYER_ANCHOR_PLACED);
        } else if (type == Material.COBWEB) {
            session.accept(DrillSignal.PLAYER_WEB_PLACED);
        } else if (type == Material.LAVA) {
            session.accept(DrillSignal.PLAYER_LAVA_PLACED);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        PracticeManager manager = manager();
        if (manager == null || event.getPlayer() == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity instanceof EnderCrystal) {
            session.trackEntity(entity);
            session.accept(DrillSignal.PLAYER_CRYSTAL_PLACED);
        } else if (entity instanceof Minecart) {
            session.trackEntity(entity);
            session.accept(DrillSignal.PLAYER_CART_PLACED);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        ItemStack item = event.getItem();
        // Hotbar Drill Menu item: click opens the live progress & leave menu.
        if (session.isDrillControl(item)) {
            event.setCancelled(true);
            manager.openProgress(event.getPlayer());
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getClickedBlock() == null) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked.getType() != Material.RESPAWN_ANCHOR) {
            return;
        }
        if (item != null && item.getType() == Material.GLOWSTONE) {
            session.accept(DrillSignal.PLAYER_ANCHOR_CHARGED);
        } else if (event.getAction().isRightClick()) {
            session.accept(DrillSignal.PLAYER_ANCHOR_DETONATED);
        }
    }

    /**
     * Dropping the hotbar Drill Menu (Q) leaves the drill immediately and
     * restores the player's inventory, so there is always a one-key escape.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        ItemStack stack = event.getItemDrop().getItemStack();
        if (session.isDrillControl(stack)) {
            event.setCancelled(true);
            manager.stop(event.getPlayer());
        }
    }

    /** Prevents the hotbar Drill Menu from being moved into containers or swapped away. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        DrillSession session = manager.getSession(player);
        if (session == null) {
            return;
        }
        if (session.isDrillControl(event.getCurrentItem())
                || session.isDrillControl(event.getCursor())
                || session.isDrillControl(event.getHotbarButton() >= 0
                    ? player.getInventory().getItem(event.getHotbarButton()) : null)) {
            event.setCancelled(true);
            if (session.isDrillControl(event.getCurrentItem())) {
                Bukkit.getScheduler().runTask(plugin, () -> manager.openProgress(player));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        if (session.isDrillControl(event.getMainHandItem()) || session.isDrillControl(event.getOffHandItem())) {
            event.setCancelled(true);
            return;
        }
        // Swapping hands changes the main-hand item type, which resets vanilla's
        // attack-charge ticker. Top it back up so the next drill click counts.
        refillAttackChargeNextTick(event.getPlayer());
    }

    /**
     * Changing the selected hotbar slot resets vanilla's attack-charge ticker
     * when the item type changes. Drills grade the input the player performed
     * (for example axe -> mace mid-combo), so restore the charge immediately
     * and again on the next tick once the slot change has been applied.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(org.bukkit.event.player.PlayerItemHeldEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        refillAttackChargeNextTick(event.getPlayer());
    }

    private void refillAttackChargeNextTick(Player player) {
        AttackCharge.refill(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                AttackCharge.refill(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(org.bukkit.event.player.PlayerBucketEmptyEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        Block placed = event.getBlockClicked().getRelative(event.getBlockFace());
        session.trackBlock(placed);
        if (event.getBucket() == Material.LAVA_BUCKET) {
            session.accept(DrillSignal.PLAYER_LAVA_PLACED);
        }
    }

    /**
     * A TNT minecart's blast radius scales with how fast it is moving when the
     * fuse burns out. In the cart drills the cart is moving when struck and then
     * decelerates during the fuse, which makes the blast (and grading) random:
     * a long fuse can produce a tiny explosion that misses the bot entirely.
     * Pin the drill cart to the full-speed radius so every successful hit
     * detonates the same way.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplosionPrime(org.bukkit.event.entity.ExplosionPrimeEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !(event.getEntity() instanceof org.bukkit.entity.minecart.ExplosiveMinecart)) {
            return;
        }
        Location location = event.getEntity().getLocation();
        if (location.getWorld() == null) {
            return;
        }
        ArenaInstance arena = plugin.getArenaManager().findInstanceAt(location);
        DrillSession session = arena == null ? null : manager.getSessionInArena(arena);
        if (session == null) {
            return;
        }
        String id = session.definition().id();
        if (id.equals("INSTA_CART") || id.equals("CROSSBOW_CART")) {
            // Vanilla speed-scaled radius starts at 4.0; use a slightly tighter
            // fixed blast so a hit at sword/crossbow range always leaves the
            // player alive while still hurting the bot standing beside the cart.
            event.setRadius(3.2f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        Block block = event.getBlock();
        if (block.getLocation().getWorld() == null) {
            return;
        }
        ArenaInstance arena = plugin.getArenaManager().findInstanceAt(block.getLocation());
        DrillSession session = arena == null ? null : manager.getSessionInArena(arena);
        if (session == null) {
            return;
        }
        // Drills keep the arena pristine between reps; entities still take damage.
        // Paper gives us the exploded block's original state even when the anchor
        // has already turned to air by the time the event fires.
        event.blockList().clear();
        org.bukkit.block.BlockState exploded = event.getExplodedBlockState();
        if (block.getType() == Material.RESPAWN_ANCHOR
                || (exploded != null && exploded.getType() == Material.RESPAWN_ANCHOR)) {
            session.accept(DrillSignal.PLAYER_ANCHOR_DETONATED);
            // Grade the blast on proximity too: a freshly spawned VexBot can miss
            // the first EntityDamageEvent, which used to fail the first rep.
            if (session.definition().id().equals("ANCHOR_COMBO") && botWithin(session, block.getLocation(), 5.0)) {
                session.accept(DrillSignal.BOT_CRYSTAL_DAMAGE);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        Entity entity = event.getEntity();
        Location location = entity.getLocation();
        if (location.getWorld() == null) {
            return;
        }
        // Locate the active drill whose arena contains this explosion.
        ArenaInstance arena = plugin.getArenaManager().findInstanceAt(location);
        DrillSession session = manager.getSessionInArena(arena);
        if (session == null) {
            return;
        }
        // Keep the arena floor intact between reps; crystals/anchors/carts still
        // damage entities and the event listener still records the damage itself.
        event.blockList().clear();
        if (entity instanceof Minecart || entity instanceof TNTPrimed) {
            session.accept(DrillSignal.PLAYER_CART_DETONATED);
        }
        String drillId = session.definition().id();
        if (entity instanceof Minecart && (drillId.equals("INSTA_CART") || drillId.equals("CROSSBOW_CART"))
                && botWithin(session, location, 6.0)) {
            // Same idea as the anchor: the blast landing on the bot is graded by
            // distance so a spawn-protected first rep cannot flake the drill.
            session.accept(DrillSignal.BOT_CRYSTAL_DAMAGE);
        }
        if (entity instanceof EnderCrystal && botWithin(session, location, 6.0)
                && (drillId.equals("HIT_CRYSTAL") || drillId.equals("PEARL_FLASH_COMBO"))) {
            // Crystal blasts are graded on proximity for the same reason: a
            // freshly spawned VexBot can miss the very first EntityDamageEvent.
            session.accept(DrillSignal.BOT_CRYSTAL_DAMAGE);
        }
    }

    private boolean botWithin(DrillSession session, Location location, double radius) {
        UUID botId = session.botEntityUuid();
        Player bot = botId == null ? null : Bukkit.getPlayer(botId);
        if (bot == null || location.getWorld() == null || !bot.getWorld().equals(location.getWorld())) {
            return false;
        }
        return bot.getLocation().distanceSquared(location) <= radius * radius;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFlow(BlockFromToEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        ArenaInstance arena = plugin.getArenaManager().findInstanceAt(event.getToBlock().getLocation());
        DrillSession session = manager.getSessionInArena(arena);
        if (session != null) {
            session.trackBlock(event.getToBlock());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !(event.getEntity().getShooter() instanceof Player player)) {
            return;
        }
        DrillSession session = manager.getSession(player);
        if (session == null) {
            return;
        }
        Entity projectile = event.getEntity();
        if (projectile instanceof org.bukkit.entity.EnderPearl) {
            session.trackEntity(projectile);
            session.accept(DrillSignal.PLAYER_PEARL_THROWN);
        } else if (projectile instanceof WindCharge) {
            session.trackEntity(projectile);
        } else {
            session.trackEntity(projectile);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !(event.getEntity() instanceof Projectile projectile)) {
            return;
        }
        Entity hit = event.getHitEntity();
        if (!(projectile.getShooter() instanceof Player shooter)) {
            return;
        }
        DrillSession session = manager.getSession(shooter);
        if (session == null || session.isAwaitingNextRep()) {
            return;
        }
        if (projectile instanceof WindCharge) {
            // A wind charge that bursts right next to the shooter is a self
            // launch (the classic jump + look-down wind charge tech).
            Location burst = projectile.getLocation();
            if (burst.getWorld() != null && burst.getWorld().equals(shooter.getWorld())
                    && burst.distanceSquared(shooter.getLocation()) <= 2.5 * 2.5) {
                session.accept(DrillSignal.PLAYER_WIND_LAUNCHED);
            }
        }
        if (hit == null) {
            return;
        }
        if (hit instanceof Minecart) {
            session.accept(DrillSignal.PLAYER_CART_SHOT);
        } else if (projectile instanceof WindCharge && session.knowsBot(hit.getUniqueId())) {
            // Direct wind charge hits are counted here as well as from damage.
            session.accept(DrillSignal.PLAYER_WIND_CHARGE_HIT);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRiptide(PlayerRiptideEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session != null) {
            session.accept(DrillSignal.PLAYER_RIPTIDE);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onToggleGlide(EntityToggleGlideEvent event) {
        PracticeManager manager = manager();
        if (manager == null || !event.isGliding() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        DrillSession session = manager.getSession(player);
        if (session != null) {
            session.accept(DrillSignal.PLAYER_ELYTRA_GLIDE);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearlTeleport(PlayerTeleportEvent event) {
        PracticeManager manager = manager();
        if (manager == null || event.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null || session.isAwaitingNextRep()) {
            return;
        }
        if (!session.definition().id().equals("SAFE_PEARL_ESCAPE")) {
            return;
        }
        UUID botUuid = session.botEntityUuid();
        Entity bot = botUuid != null ? org.bukkit.Bukkit.getEntity(botUuid) : null;
        Location to = event.getTo();
        if (bot != null && to != null && to.getWorld() != null
                && to.getWorld().equals(bot.getWorld())
                && to.distance(bot.getLocation()) >= 8.0
                && event.getPlayer().getHealth() > 0.0) {
            session.accept(DrillSignal.PLAYER_SAFE_PEARL_LANDING);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session == null) {
            return;
        }
        String message = event.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (!event.getPlayer().hasPermission("axolotlpvp.admin")
                && !message.startsWith("/practice stop")
                && !message.startsWith("/practice")) {
            event.setCancelled(true);
            com.axolotlpvp.util.TextUtil.sendPrefixed(event.getPlayer(),
                    "<red>You cannot use commands during a drill! Use <yellow>/practice stop</yellow> to exit.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PracticeManager manager = manager();
        if (manager == null) {
            return;
        }
        DrillSession session = manager.getSession(event.getPlayer());
        if (session != null) {
            session.stop();
        }
    }
}
