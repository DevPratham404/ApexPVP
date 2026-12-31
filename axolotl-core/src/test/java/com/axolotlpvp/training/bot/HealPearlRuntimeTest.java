package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.match.Match;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Locks runtime heal cancel/threshold/cooldown logic with real HybridCombatRuntime. */
class HealPearlRuntimeTest {

    private static HybridCombatRuntime newRuntime() throws Exception {
        return newRuntime(Files.createTempDirectory("axolotl-runtime-heal"));
    }

    private static HybridCombatRuntime newRuntime(Path tmp) throws Exception {
        AxolotlPvPPlugin plugin = mock(AxolotlPvPPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tmp.toFile());
        Match match = mock(Match.class);
        Kit kit = mock(Kit.class);
        when(kit.getId()).thenReturn("mace");
        when(kit.getCapabilities()).thenReturn(new KitCapabilities(
                true, true, true, true, true, true, true, true));
        when(match.getKit()).thenReturn(kit);
        return new HybridCombatRuntime(plugin, match, BotTierProfile.HT1,
                new Random(1), null, null, 0f);
    }

    private static void set(HybridCombatRuntime runtime, String name, Object value) throws Exception {
        Field f = HybridCombatRuntime.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(runtime, value);
    }

    @Test
    void shouldStopHealingAtSixteenHpOrCloseThreatWithoutCoverOrPearl() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            World world = mock(World.class);
            Player bot = mock(Player.class);
            Player target = mock(Player.class);
            PlayerInventory inv = mock(PlayerInventory.class);
            when(bot.hasActiveItem()).thenReturn(true);
            when(bot.getActiveItem()).thenReturn(new ItemStack(Material.GOLDEN_APPLE));
            when(bot.getActiveItemHand()).thenReturn(EquipmentSlot.HAND);
            when(bot.getInventory()).thenReturn(inv);
            when(inv.getItem(anyInt())).thenReturn(null);
            when(bot.getWorld()).thenReturn(world);
            when(target.getWorld()).thenReturn(world);
            when(target.isValid()).thenReturn(true);
            when(target.isDead()).thenReturn(false);
            when(bot.getLocation()).thenReturn(new Location(world, 0, 64, 0));
            when(target.getLocation()).thenReturn(new Location(world, 2.5, 64, 0));
            when(bot.hasLineOfSight(target)).thenReturn(true);

            set(runtime, "bot", bot);
            when(bot.getHealth()).thenReturn(16.0);
            assertTrue(runtime.shouldStopHealingConsume(bot));

            when(bot.getHealth()).thenReturn(14.0);
            set(runtime, "target", target);
            assertTrue(runtime.shouldStopHealingConsume(bot));

            // Cover (no LOS) or a pearl to escape keeps the heal running.
            when(bot.hasLineOfSight(target)).thenReturn(false);
            assertFalse(runtime.shouldStopHealingConsume(bot));
            when(bot.hasLineOfSight(target)).thenReturn(true);
            when(inv.getItem(2)).thenReturn(new ItemStack(Material.ENDER_PEARL));
            assertFalse(runtime.shouldStopHealingConsume(bot));
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void cancelHealConsumeStopsUseAndEnforcesGappleReentryCooldown() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            Player bot = mock(Player.class);
            PlayerInventory inv = mock(PlayerInventory.class);
            when(bot.hasActiveItem()).thenReturn(true);
            when(bot.getActiveItem()).thenReturn(new ItemStack(Material.GOLDEN_APPLE));
            when(bot.getActiveItemHand()).thenReturn(EquipmentSlot.HAND);
            when(bot.getInventory()).thenReturn(inv);
            when(inv.getItem(anyInt())).thenReturn(null);
            when(inv.getItemInMainHand()).thenReturn(new ItemStack(Material.GOLDEN_APPLE));
            set(runtime, "tickCounter", 100L);

            assertTrue(runtime.cancelHealConsume(bot));
            verify(bot).clearActiveItem();
            assertFalse(runtime.canReenterGapple());
            set(runtime, "tickCounter", 139L);
            assertFalse(runtime.canReenterGapple());
            set(runtime, "tickCounter", 140L);
            assertTrue(runtime.canReenterGapple());
        } finally {
            runtime.shutdown();
        }
    }

    @Test
    void retreatHealGetsPositiveRewardFromHpGainAndPassiveMeleeNeutralIsSkipped() throws Exception {
        Path tmp = Files.createTempDirectory("axolotl-runtime-reward");
        HybridCombatRuntime runtime = newRuntime(tmp);
        try {
            Player bot = mock(Player.class);
            Player target = mock(Player.class);
            when(bot.getHealth()).thenReturn(14.0);
            when(target.getHealth()).thenReturn(20.0);
            when(target.isBlocking()).thenReturn(false);
            when(bot.isOnGround()).thenReturn(true);
            set(runtime, "bot", bot);
            set(runtime, "target", target);
            set(runtime, "tickCounter", 10L);
            set(runtime, "snapValid", true);
            set(runtime, "prevBotHp", 10.0);
            set(runtime, "prevTargetHp", 20.0);
            set(runtime, "activeSkill",
                    new com.axolotlpvp.training.bot.skills.RetreatHealSkill());
            set(runtime, "activeSkillStartTick", 0L);
            set(runtime, "activeSkillBucket", "close_grounded_clear");
            set(runtime, "activeSkillFeatures", "dx:2.00;dy:0.00;dz:0.00");
            set(runtime, "activeValidMask", new boolean[28]);
            Method update = HybridCombatRuntime.class.getDeclaredMethod(
                    "updateEpisodeFromPreviousTick", Player.class, Player.class);
            update.setAccessible(true);
            update.invoke(runtime, bot, target);
            Method record = HybridCombatRuntime.class.getDeclaredMethod("recordActiveEpisode");
            record.setAccessible(true);
            record.invoke(runtime);

            // Passive 1-tick MELEE_NEUTRAL episodes are not logged.
            set(runtime, "tickCounter", 12L);
            set(runtime, "episodeDamageDealt", 0.0);
            set(runtime, "episodeDamageTaken", 0.0);
            set(runtime, "episodeShieldBreakBonus", 0.0);
            set(runtime, "episodeMaceSmashBonus", 0.0);
            set(runtime, "episodeHealBonus", 0.0);
            set(runtime, "episodeWastePenalty", 0.0);
            set(runtime, "activeSkill",
                    new com.axolotlpvp.training.bot.skills.MeleeNeutralSkill());
            set(runtime, "activeSkillStartTick", 8L);
            record.invoke(runtime);
        } finally {
            runtime.shutdown();
        }
        Path csv = tmp.resolve("training_data").resolve("skill_episodes.csv");
        String content = Files.readString(csv, StandardCharsets.UTF_8);
        assertTrue(content.contains("RETREAT_HEAL"));
        assertTrue(content.contains("MELEE_NEUTRAL") == false, content);
        // heal bonus 2.0 (4 hp gained) produces a positive reward with no damage.
        String row = content.lines().filter(l -> l.contains("RETREAT_HEAL")).findFirst().orElseThrow();
        String[] cols = row.split(",", -1);
        double reward = Double.parseDouble(cols[6]);
        double healBonus = Double.parseDouble(cols[11]);
        assertTrue(reward > 0.0);
        assertTrue(healBonus > 0.0);
    }

    @Test
    void successfulElytraMaceSmashClearsMaxedWastePenalty() throws Exception {
        Path tmp = Files.createTempDirectory("axolotl-runtime-waste");
        HybridCombatRuntime runtime = newRuntime(tmp);
        try {
            Player bot = mock(Player.class);
            Player target = mock(Player.class);
            when(bot.getHealth()).thenReturn(20.0);
            when(bot.isOnGround()).thenReturn(false);
            when(target.getHealth()).thenReturn(2.0);
            when(target.isBlocking()).thenReturn(false);
            set(runtime, "bot", bot);
            set(runtime, "target", target);
            set(runtime, "tickCounter", 12L);
            set(runtime, "snapValid", true);
            set(runtime, "prevBotHp", 20.0);
            set(runtime, "prevTargetHp", 20.0);
            set(runtime, "prevHoldingAxe", false);
            set(runtime, "prevHoldingMace", true);
            set(runtime, "prevTargetBlocking", false);
            set(runtime, "prevFallDistance", 2.5f);
            set(runtime, "prevBotGround", false);
            set(runtime, "episodeDamageDealt", 0.0);
            set(runtime, "episodeDamageTaken", 0.0);
            set(runtime, "episodeShieldBreakBonus", 0.0);
            set(runtime, "episodeMaceSmashBonus", 0.0);
            set(runtime, "episodeHealBonus", 0.0);
            set(runtime, "episodeWastePenalty", 4.0);
            set(runtime, "episodeLandedSuccess", false);
            set(runtime, "activeSkill",
                    new com.axolotlpvp.training.bot.skills.ElytraMaceSkill());
            set(runtime, "activeSkillStartTick", 0L);
            set(runtime, "activeSkillBucket", "mid_airborne_clear");
            set(runtime, "activeSkillFeatures", "dx:2.00;dy:0.00;dz:0.00");
            set(runtime, "activeValidMask",
                    new boolean[com.axolotlpvp.training.bot.skills.CombatSkillId.ORDERED.length]);
            Method update = HybridCombatRuntime.class.getDeclaredMethod(
                    "updateEpisodeFromPreviousTick", Player.class, Player.class);
            update.setAccessible(true);
            update.invoke(runtime, bot, target);
            // Later setup/whiff ticks must not re-accumulate waste after the hit.
            Method noteWaste = HybridCombatRuntime.class.getDeclaredMethod("noteWaste");
            noteWaste.setAccessible(true);
            noteWaste.invoke(runtime);
            noteWaste.invoke(runtime);
            Method record = HybridCombatRuntime.class.getDeclaredMethod("recordActiveEpisode");
            record.setAccessible(true);
            record.invoke(runtime);
            set(runtime, "activeSkill", null);
        } finally {
            runtime.shutdown();
        }
        Path csv = tmp.resolve("training_data").resolve("skill_episodes.csv");
        String content = Files.readString(csv, StandardCharsets.UTF_8);
        String row = content.lines().filter(l -> l.contains("ELYTRA_MACE"))
                .findFirst().orElseThrow();
        String[] cols = row.split(",", -1);
        assertEquals(0.0, Double.parseDouble(cols[12]), 1e-6); // waste_penalty
        assertEquals(2.0, Double.parseDouble(cols[10]), 1e-6); // mace_smash_bonus
        assertEquals(18.0, Double.parseDouble(cols[7]), 1e-6); // damage_dealt
    }

    @Test
    void aggressivePearlCooldownAndSpamGuardBlockConsecutiveDumps() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            Player bot = mock(Player.class);
            Player target = mock(Player.class);
            PlayerInventory inv = mock(PlayerInventory.class);
            when(bot.getInventory()).thenReturn(inv);
            when(inv.getItemInMainHand()).thenReturn(new ItemStack(Material.ENDER_PEARL, 4));
            when(bot.getLocation()).thenReturn(new Location(null, 0, 64, 0));
            when(bot.getEyeLocation()).thenReturn(new Location(null, 0, 65, 0));
            when(bot.getWorld()).thenReturn(null);
            when(target.isValid()).thenReturn(true);
            set(runtime, "bot", bot);
            set(runtime, "target", target);
            set(runtime, "tickCounter", 100L);

            assertTrue(runtime.throwPearlAt(new Location(null, 2, 64, 0),
                    HybridCombatRuntime.PearlIntent.FLASH_CRYSTAL));
            assertFalse(runtime.canThrowAggressivePearl());
            set(runtime, "tickCounter", 149L);
            assertFalse(runtime.canThrowAggressivePearl());
            // Cooldown elapsed but no damage dealt yet: spam guard needs 100 ticks.
            set(runtime, "tickCounter", 150L);
            assertFalse(runtime.canThrowAggressivePearl());
            set(runtime, "tickCounter", 200L);
            assertTrue(runtime.canThrowAggressivePearl());
        } finally {
            runtime.shutdown();
        }
    }
}
