package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.training.bot.skills.BotContext;
import com.axolotlpvp.training.bot.skills.CombatSkillId;
import com.axolotlpvp.training.bot.skills.CreateSpaceSkill;
import com.axolotlpvp.training.bot.skills.ElytraMaceSkill;
import com.axolotlpvp.training.bot.skills.SkillConditions;
import com.axolotlpvp.training.bot.skills.WindBurstChainSkill;
import com.axolotlpvp.training.bot.skills.WindLaunchSmashSkill;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.WindCharge;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Locks Chestplate/Elytra protection and the shared Wind Charge gate. */
class ElytraWindChargeGuardTest {

    private static final class FakeArmorInventory {
        final Map<Integer, ItemStack> slots = new HashMap<>();
        ItemStack chest = null;
        int held = 0;
    }

    private static PlayerInventory mockInventory(FakeArmorInventory state) {
        PlayerInventory inv = mock(PlayerInventory.class);
        when(inv.getItem(anyInt())).thenAnswer(call -> {
            int slot = call.getArgument(0, Integer.class);
            return slot < 0 || slot >= 36 ? null : state.slots.get(slot);
        });
        doAnswer(call -> {
            int slot = call.getArgument(0, Integer.class);
            ItemStack stack = call.getArgument(1, ItemStack.class);
            if (slot >= 0 && slot < 36) {
                state.slots.put(slot, stack);
            }
            return null;
        }).when(inv).setItem(anyInt(), any());
        when(inv.getChestplate()).thenAnswer(call -> state.chest);
        doAnswer(call -> {
            state.chest = call.getArgument(0, ItemStack.class);
            return null;
        }).when(inv).setChestplate(any());
        when(inv.getHeldItemSlot()).thenAnswer(call -> state.held);
        doAnswer(call -> {
            state.held = call.getArgument(0, Integer.class);
            return null;
        }).when(inv).setHeldItemSlot(anyInt());
        when(inv.getItemInMainHand()).thenAnswer(call -> state.slots.get(state.held));
        doAnswer(call -> {
            state.slots.put(state.held, call.getArgument(0, ItemStack.class));
            return null;
        }).when(inv).setItemInMainHand(any());
        when(inv.getItemInOffHand()).thenReturn(null);
        doAnswer(call -> null).when(inv).setItemInOffHand(any());
        return inv;
    }

    private static HybridCombatRuntime newRuntime() throws Exception {
        AxolotlPvPPlugin plugin = mock(AxolotlPvPPlugin.class);
        when(plugin.getDataFolder()).thenReturn(Files.createTempDirectory("axolotl-runtime-elytra").toFile());
        Match match = mock(Match.class);
        Kit kit = mock(Kit.class);
        when(kit.getId()).thenReturn("mace");
        when(kit.getCapabilities()).thenReturn(new KitCapabilities(
                true, true, true, true, true, true, true, true));
        when(match.getKit()).thenReturn(kit);
        return new HybridCombatRuntime(plugin, match, BotTierProfile.HT1,
                new Random(1), null, null, 0f);
    }

    private static void setField(HybridCombatRuntime runtime, String name, Object value) throws Exception {
        Field field = HybridCombatRuntime.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(runtime, value);
    }

    private static Player mockBot(PlayerInventory inv, World world, boolean grounded,
                                  boolean gliding, float fallDistance) {
        Player bot = mock(Player.class);
        when(bot.getInventory()).thenReturn(inv);
        when(bot.getWorld()).thenReturn(world);
        when(bot.getLocation()).thenReturn(new Location(world, 0, 64, 0, 0f, 0f));
        when(bot.getEyeLocation()).thenReturn(new Location(world, 0, 65.6, 0, 0f, 0f));
        when(bot.getUniqueId()).thenReturn(UUID.randomUUID());
        when(bot.isOnGround()).thenReturn(grounded);
        when(bot.isGliding()).thenReturn(gliding);
        when(bot.getFallDistance()).thenReturn(fallDistance);
        when(bot.getVelocity()).thenReturn(new Vector(0, -0.2, 0));
        when(bot.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(bot.getCooldown(Material.WIND_CHARGE)).thenReturn(0);
        return bot;
    }

    private static Player mockTarget(World world) {
        Player target = mock(Player.class);
        when(target.getWorld()).thenReturn(world);
        when(target.getLocation()).thenReturn(new Location(world, 5, 64, 0));
        when(target.getHeight()).thenReturn(1.8);
        when(target.getVelocity()).thenReturn(new Vector(0, 0, 0));
        when(target.isValid()).thenReturn(true);
        when(target.isDead()).thenReturn(false);
        return target;
    }

    private static World mockWorld() {
        World world = mock(World.class);
        when(world.getPlayers()).thenReturn(List.of());
        return world;
    }

    private static void equipInitialElytra(FakeArmorInventory state) {
        state.chest = new ItemStack(Material.ELYTRA);
        state.slots.put(4, new ItemStack(Material.DIAMOND_CHESTPLATE));
    }

    @Test
    void elytraMaceExitAndInterruptRestoreChestplate() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            World world = mockWorld();
            FakeArmorInventory state = new FakeArmorInventory();
            equipInitialElytra(state);
            PlayerInventory inv = mockInventory(state);
            Player bot = mockBot(inv, world, true, false, 0f);
            Player target = mockTarget(world);
            setField(runtime, "bot", bot);
            setField(runtime, "target", target);
            setField(runtime, "tickCounter", 50L);
            setField(runtime, "activeSkill", new ElytraMaceSkill());

            Method finish = HybridCombatRuntime.class.getDeclaredMethod(
                    "finishActiveSkill", Player.class, Player.class);
            finish.setAccessible(true);
            finish.invoke(runtime, bot, target);

            assertEquals(Material.DIAMOND_CHESTPLATE, state.chest.getType());
            assertEquals(Material.ELYTRA, state.slots.get(4).getType());
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void globalGuardRestoresChestplateOutsideElytraMaceAndWhileGrounded() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            World world = mockWorld();
            FakeArmorInventory state = new FakeArmorInventory();
            PlayerInventory inv = mockInventory(state);
            Player bot = mockBot(inv, world, true, false, 0f);
            setField(runtime, "bot", bot);
            setField(runtime, "tickCounter", 50L);

            // No active ELYTRA_MACE: guard force-swaps back immediately.
            equipInitialElytra(state);
            setField(runtime, "activeSkill", null);
            assertTrue(runtime.enforceChestplateGuard(bot));
            assertEquals(Material.DIAMOND_CHESTPLATE, state.chest.getType());

            // Switching/handing off into other skills while still in Elytra.
            for (Object nextSkill : List.of(new WindLaunchSmashSkill(),
                    new WindBurstChainSkill(), new CreateSpaceSkill())) {
                equipInitialElytra(state);
                setField(runtime, "activeSkill", nextSkill);
                setField(runtime, "moduleState", "DIVE_TRACK");
                assertTrue(runtime.enforceChestplateGuard(bot));
                assertEquals(Material.DIAMOND_CHESTPLATE, state.chest.getType());
            }

            // Active ELYTRA_MACE but grounded (landed/failed takeoff) strips it.
            equipInitialElytra(state);
            setField(runtime, "activeSkill", new ElytraMaceSkill());
            setField(runtime, "moduleState", "TAKEOFF_BOOST");
            assertTrue(runtime.enforceChestplateGuard(bot));
            assertEquals(Material.DIAMOND_CHESTPLATE, state.chest.getType());

            // A committed rising glide keeps the Elytra; descent restores armor.
            equipInitialElytra(state);
            Player glidingBot = mockBot(inv, world, false, true, 0.5f);
            when(glidingBot.getVelocity()).thenReturn(new Vector(0, 0.2, 0));
            setField(runtime, "bot", glidingBot);
            setField(runtime, "moduleState", "DIVE_TRACK");
            assertFalse(runtime.enforceChestplateGuard(glidingBot));
            assertEquals(Material.ELYTRA, state.chest.getType());

            // Descending in DIVE_TRACK restores the Chestplate immediately.
            when(glidingBot.getVelocity()).thenReturn(new Vector(0, -0.2, 0));
            assertTrue(runtime.enforceChestplateGuard(glidingBot));
            assertEquals(Material.DIAMOND_CHESTPLATE, state.chest.getType());
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void abortedElytraTakeoffLeavesChestplateEquipped() throws Exception {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = mock(Player.class);
        Player target = mock(Player.class);
        World world = mockWorld();
        when(bot.getWorld()).thenReturn(world);
        when(bot.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(bot.getEyeLocation()).thenReturn(new Location(world, 0, 65.6, 0));
        when(bot.isOnGround()).thenReturn(true);
        when(target.getWorld()).thenReturn(world);
        when(target.getLocation()).thenReturn(new Location(world, 8, 64, 0));
        when(target.getHeight()).thenReturn(1.8);
        when(target.getVelocity()).thenReturn(new Vector(0, 0, 0));
        when(runtime.bot()).thenReturn(bot);
        when(runtime.target()).thenReturn(target);
        when(runtime.tick()).thenReturn(5L);
        when(runtime.distanceToTarget()).thenReturn(8.0);
        when(runtime.tier()).thenReturn(BotTierProfile.HT5);
        when(runtime.random()).thenReturn(new Random(1));
        when(runtime.isNearArenaCeiling()).thenReturn(true);
        when(runtime.hasMaterial(any())).thenAnswer(call -> {
            Material m = call.getArgument(0, Material.class);
            return m == Material.MACE || m == Material.WIND_CHARGE || m == Material.ELYTRA;
        });
        when(runtime.countMaterial(Material.WIND_CHARGE)).thenReturn(1);
        when(runtime.isSkillOnCooldown(CombatSkillId.ELYTRA_MACE)).thenReturn(false);

        ElytraMaceSkill skill = new ElytraMaceSkill();
        BotContext ctx = new BotContext(runtime);
        skill.start(ctx);
        skill.tick(ctx);

        verify(runtime, never()).equipElytra();
        verify(runtime).restoreBestChestplate(bot);
        assertTrue(skill.isFinished(ctx));
    }

    @Test
    void windChargeBlockedOnCooldownAirborneRecentLaunchAndPerAttempt() throws Exception {
        // Pure gate: airborne/gliding/recent launch/one-per-attempt/other cooldown.
        assertFalse(SkillConditions.canThrowWindCharge(false, false, 0f,
                100, 20, 0, false, false, false));
        assertFalse(SkillConditions.canThrowWindCharge(true, true, 0f,
                100, 20, 0, false, false, false));
        assertFalse(SkillConditions.canThrowWindCharge(true, false, 0.4f,
                100, 20, 0, false, false, false));
        assertFalse(SkillConditions.canThrowWindCharge(true, false, 0f,
                100, 20, 0, true, false, false));
        assertFalse(SkillConditions.canThrowWindCharge(true, false, 0f,
                100, 20, 0, false, true, false));
        assertFalse(SkillConditions.canThrowWindCharge(true, false, 0f,
                100, 20, 0, false, false, true));
        assertFalse(SkillConditions.canThrowWindCharge(true, false, 0f,
                10, 20, 0, false, false, false));
        assertFalse(SkillConditions.canThrowWindCharge(true, false, 0f,
                100, 20, 3, false, false, false));
        assertTrue(SkillConditions.canThrowWindCharge(true, false, 0f,
                100, 20, 0, false, false, false));

        HybridCombatRuntime runtime = newRuntime();
        try {
            World world = mockWorld();
            FakeArmorInventory state = new FakeArmorInventory();
            state.slots.put(0, new ItemStack(Material.WIND_CHARGE, 3));
            PlayerInventory inv = mockInventory(state);
            Player bot = mockBot(inv, world, true, false, 0f);
            when(bot.launchProjectile(WindCharge.class)).thenReturn(mock(WindCharge.class));
            setField(runtime, "bot", bot);
            setField(runtime, "tickCounter", 100L);

            assertTrue(runtime.throwWindCharge(0f, 80f, "launch_smash"));
            String afterFirst = runtime.debugActions();
            assertTrue(afterFirst.contains("wind=1"));
            assertTrue(afterFirst.contains("reason=launch_smash"));
            assertEquals(2, state.slots.get(0).getAmount());

            // Immediate re-throw and tier cooldown are blocked.
            assertFalse(runtime.throwWindCharge(0f, 80f, "launch_smash"));
            setField(runtime, "tickCounter", 120L);
            assertFalse(runtime.throwWindCharge(0f, 80f, "launch_smash"));
            verify(bot, times(1)).launchProjectile(WindCharge.class);
            assertTrue(runtime.debugActions().contains("wind=1"));

            // Airborne / gliding is blocked even after cooldown elapsed.
            setField(runtime, "tickCounter", 200L);
            when(bot.isGliding()).thenReturn(true);
            assertFalse(runtime.throwWindCharge(0f, 80f, "launch_smash"));
            when(bot.isGliding()).thenReturn(false);
            when(bot.isOnGround()).thenReturn(false);
            assertFalse(runtime.throwWindCharge(0f, 80f, "launch_smash"));
            when(bot.isOnGround()).thenReturn(true);

            // Another wind skill's active cooldown blocks the throw.
            runtime.markSkillCooldown(CombatSkillId.WIND_LAUNCH_SMASH, 20);
            assertFalse(runtime.throwWindCharge(0f, 80f, "launch_smash"));
            assertFalse(runtime.canThrowWindCharge(true));
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void rawModelWindChargeFallbackCannotBypassSharedGate() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            World world = mockWorld();
            FakeArmorInventory state = new FakeArmorInventory();
            state.held = 0;
            state.slots.put(0, new ItemStack(Material.WIND_CHARGE, 2));
            PlayerInventory inv = mockInventory(state);
            Player bot = mockBot(inv, world, false, false, 0f);
            Player target = mockTarget(world);
            when(bot.launchProjectile(WindCharge.class)).thenReturn(mock(WindCharge.class));
            setField(runtime, "bot", bot);
            setField(runtime, "target", target);
            setField(runtime, "tickCounter", 100L);
            BotAction useAction = new BotAction(0, 0, 0, 0, 0, 0, 0,
                    false, false, false, false, true, false, false,
                    0, 0, 0, 0, 0, 0);
            Method apply = HybridCombatRuntime.class.getDeclaredMethod(
                    "applyModelItemUse", Player.class, Player.class, BotAction.class);
            apply.setAccessible(true);

            // Airborne raw model use must be blocked and not consume/log a throw.
            apply.invoke(runtime, bot, target, useAction);
            assertTrue(runtime.debugActions().contains("wind=0"));
            verify(bot, never()).launchProjectile(WindCharge.class);

            // Grounded raw use is allowed once and logged with reason=model.
            when(bot.isOnGround()).thenReturn(true);
            apply.invoke(runtime, bot, target, useAction);
            assertTrue(runtime.debugActions().contains("wind=1"));
            assertTrue(runtime.debugActions().contains("reason=model"));
            verify(bot, times(1)).launchProjectile(WindCharge.class);

            // Second raw model use on the same tick is blocked by shared cooldown.
            apply.invoke(runtime, bot, target, useAction);
            verify(bot, times(1)).launchProjectile(WindCharge.class);
            assertTrue(runtime.debugActions().contains("wind=1"));
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void failedWindLaunchAttemptDoesNotRetrySpam() throws Exception {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = mock(Player.class);
        Player target = mock(Player.class);
        World world = mockWorld();
        when(bot.getWorld()).thenReturn(world);
        when(bot.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(bot.getEyeLocation()).thenReturn(new Location(world, 0, 65.6, 0));
        when(bot.isOnGround()).thenReturn(true);
        when(bot.getFallDistance()).thenReturn(0f);
        when(target.getWorld()).thenReturn(world);
        when(target.getLocation()).thenReturn(new Location(world, 4, 64, 0));
        when(target.getHeight()).thenReturn(1.8);
        when(runtime.bot()).thenReturn(bot);
        when(runtime.target()).thenReturn(target);
        when(runtime.tick()).thenReturn(5L);
        when(runtime.distanceToTarget()).thenReturn(4.0);
        when(runtime.tier()).thenReturn(BotTierProfile.HT1);
        when(runtime.random()).thenReturn(new Random(1));
        when(runtime.countMaterial(Material.WIND_CHARGE)).thenReturn(1);
        when(runtime.hasMaterial(Material.WIND_CHARGE)).thenReturn(true);
        when(runtime.swapToMaterial(Material.WIND_CHARGE)).thenReturn(true);
        when(runtime.throwWindCharge(anyFloat(), anyFloat(), anyString())).thenReturn(false);

        WindLaunchSmashSkill skill = new WindLaunchSmashSkill();
        BotContext ctx = new BotContext(runtime);
        skill.start(ctx);
        skill.tick(ctx);
        skill.tick(ctx);
        skill.tick(ctx);
        verify(runtime, times(1)).throwWindCharge(anyFloat(), anyFloat(), anyString());
        assertTrue(skill.isFinished(ctx));
    }

    @Test
    void createSpaceThrowsAtMostOneWindChargePerAttempt() throws Exception {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = mock(Player.class);
        Player target = mock(Player.class);
        World world = mockWorld();
        Random random = mock(Random.class);
        when(random.nextFloat()).thenReturn(0f);
        when(bot.getWorld()).thenReturn(world);
        when(bot.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(bot.getEyeLocation()).thenReturn(new Location(world, 0, 65.6, 0));
        when(bot.isOnGround()).thenReturn(true);
        when(bot.getFallDistance()).thenReturn(0f);
        when(target.getWorld()).thenReturn(world);
        when(target.getLocation()).thenReturn(new Location(world, 4, 64, 0));
        when(target.getHeight()).thenReturn(1.8);
        when(runtime.bot()).thenReturn(bot);
        when(runtime.target()).thenReturn(target);
        when(runtime.tick()).thenReturn(5L);
        when(runtime.distanceToTarget()).thenReturn(3.5);
        when(runtime.tier()).thenReturn(BotTierProfile.HT1);
        when(runtime.random()).thenReturn(random);
        when(runtime.countMaterial(Material.WIND_CHARGE)).thenReturn(1);
        when(runtime.hasMaterial(Material.WIND_CHARGE)).thenReturn(true);
        when(runtime.swapToMaterial(Material.WIND_CHARGE)).thenReturn(true);
        when(runtime.throwWindCharge(anyFloat(), anyFloat(), anyString())).thenReturn(false);

        CreateSpaceSkill skill = new CreateSpaceSkill();
        BotContext ctx = new BotContext(runtime);
        skill.start(ctx);
        skill.tick(ctx);
        when(runtime.tick()).thenReturn(6L);
        skill.tick(ctx);
        when(runtime.tick()).thenReturn(7L);
        skill.tick(ctx);
        verify(runtime, times(1)).throwWindCharge(anyFloat(), anyFloat(), anyString());
    }
}
