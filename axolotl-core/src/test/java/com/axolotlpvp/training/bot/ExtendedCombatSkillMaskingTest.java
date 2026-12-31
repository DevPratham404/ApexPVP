package com.axolotlpvp.training.bot;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.RecorderSchema;
import com.axolotlpvp.training.bot.skills.*;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Locks canExecute masking for the 18 new macro skills. */
class ExtendedCombatSkillMaskingTest {

    private static final KitCapabilities MACE_CRYSTAL_CART =
            new KitCapabilities(true, true, true, true, true, true, true, true);

    private static final class Ctx {
        final HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        final Player bot = mock(Player.class);
        final Player target = mock(Player.class);
        final World world = mock(World.class);
        final Block baseBlock = mock(Block.class);
        final Block airBlock = mock(Block.class);
        final PlayerInventory inv = mock(PlayerInventory.class);
        final Set<Material> mats = EnumSet.noneOf(Material.class);
        final Map<Material, Integer> counts = new EnumMap<>(Material.class);
        double dist = 3.0;
        double hp = 20.0;
        double targetHp = 20.0;
        int food = 20;
        boolean botBlocking;
        boolean targetBlocking;
        boolean targetGrounded = true;
        boolean botGrounded = true;
        Material targetMain = Material.AIR;

        Ctx() {
            try {
                when(runtime.capabilities()).thenReturn(MACE_CRYSTAL_CART);
                when(runtime.bot()).thenReturn(bot);
                when(runtime.target()).thenReturn(target);
                when(runtime.tier()).thenReturn(BotTierProfile.HT1);
                when(runtime.random()).thenReturn(new Random(1));
                when(runtime.tick()).thenReturn(5L);
                when(runtime.distanceToTarget()).thenAnswer(inv -> dist);
                when(runtime.currentObservation()).thenReturn(new float[RecorderSchema.OBSERVATION_COUNT]);
                when(runtime.canThrowDefensivePearl()).thenReturn(true);
                when(runtime.canThrowAggressivePearl()).thenReturn(true);
                when(runtime.isWindChargeOnCooldown()).thenReturn(false);
                when(runtime.hasOffhandTotem()).thenReturn(false);
                when(runtime.isRetreatingOrHealing()).thenReturn(false);
                when(runtime.hasLineOfSightToTarget()).thenReturn(true);
                when(runtime.isTargetGrounded()).thenAnswer(inv -> targetGrounded);
                when(runtime.targetBlocking()).thenAnswer(inv -> targetBlocking);
                when(runtime.targetMainHandType()).thenAnswer(inv -> targetMain);
                when(bot.getHealth()).thenAnswer(inv -> hp);
                when(bot.getFoodLevel()).thenAnswer(inv -> food);
                when(bot.isOnGround()).thenAnswer(inv -> botGrounded);
                when(bot.isBlocking()).thenAnswer(inv -> botBlocking);
                when(bot.getLocation()).thenReturn(new Location(world, 0, 64, 0));
                when(bot.getEyeLocation()).thenReturn(new Location(world, 0, 65, 0));
                when(bot.getWorld()).thenReturn(world);
                when(bot.getInventory()).thenReturn(inv);
                when(bot.getFallDistance()).thenReturn(0f);
                when(bot.getVelocity()).thenReturn(new Vector(0.0, 0.2, 0.0));
                when(target.getHealth()).thenAnswer(inv -> targetHp);
                when(target.isBlocking()).thenAnswer(inv -> targetBlocking);
                when(target.getLocation()).thenReturn(new Location(world, 1, 64, 1));
                when(target.getHeight()).thenReturn(1.8);
                when(target.getVelocity()).thenReturn(new Vector(0.2, 0.0, 0.1));
                when(target.getWorld()).thenReturn(world);
                when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(baseBlock);
                when(baseBlock.getType()).thenReturn(Material.OBSIDIAN);
                when(baseBlock.getRelative(0, 1, 0)).thenReturn(airBlock);
                when(baseBlock.getLocation()).thenReturn(new Location(world, 1, 64, 1));
                when(airBlock.isEmpty()).thenReturn(true);
                when(runtime.hasMaterial(any())).thenAnswer(inv -> mats.contains((Material) inv.getArgument(0)));
                when(runtime.hasMaterialMatching(any())).thenAnswer(inv -> {
                    @SuppressWarnings("unchecked")
                    java.util.function.Predicate<Material> p = inv.getArgument(0);
                    for (Material m : mats) {
                        if (p.test(m)) return true;
                    }
                    return false;
                });
                when(runtime.countMaterial(any())).thenAnswer(inv -> {
                    Material m = inv.getArgument(0);
                    Integer explicit = counts.get(m);
                    if (explicit != null) return explicit;
                    return mats.contains(m) ? 1 : 0;
                });
            } catch (Throwable t) {
                throw new RuntimeException(t);
            }
        }

        void dist(double d) {
            dist = d;
        }

        BotContext build() {
            return new BotContext(runtime);
        }
    }

    private static Ctx mace() {
        Ctx c = new Ctx();
        c.mats.add(Material.MACE);
        c.mats.add(Material.NETHERITE_SPEAR);
        c.mats.add(Material.DIAMOND_SWORD);
        c.mats.add(Material.DIAMOND_AXE);
        return c;
    }

    @Test
    void spearMaceRequiresSpearMaceDistAndFood() {
        Ctx c = mace();
        c.dist(4.0);
        assertTrue(new SpearMaceSkill().canExecute(c.build()));
        c.food = 6;
        assertFalse(new SpearMaceSkill().canExecute(c.build()));
        c.food = 20;
        c.dist(9.5);
        assertFalse(new SpearMaceSkill().canExecute(c.build()));
    }

    @Test
    void elytraMaceRequiresElytraMaceAndBoost() {
        Ctx c = mace();
        c.mats.add(Material.ELYTRA);
        c.mats.add(Material.WIND_CHARGE);
        c.dist(8.0);
        assertTrue(new ElytraMaceSkill().canExecute(c.build()));
        c.mats.remove(Material.WIND_CHARGE);
        assertFalse(new ElytraMaceSkill().canExecute(c.build()));
        c.mats.add(Material.FIREWORK_ROCKET);
        assertTrue(new ElytraMaceSkill().canExecute(c.build()));
        c.mats.remove(Material.ELYTRA);
        assertFalse(new ElytraMaceSkill().canExecute(c.build()));
    }

    @Test
    void pearlMaceNeedsPearlMaceAndNoWindCharge() {
        Ctx c = mace();
        c.mats.add(Material.ENDER_PEARL);
        c.dist(6.0);
        assertTrue(new PearlMaceSkill().canExecute(c.build()));
        c.mats.add(Material.WIND_CHARGE);
        assertFalse(new PearlMaceSkill().canExecute(c.build()));
    }

    @Test
    void safePearlEscapeNeedsCriticalHpCloseEnemyAndPearl() {
        Ctx c = new Ctx();
        c.mats.add(Material.ENDER_PEARL);
        c.dist(3.0);
        c.hp = 5.0;
        when(c.bot.getHealth()).thenReturn(5.0);
        assertTrue(new SafePearlEscapeSkill().canExecute(c.build()));
        c.hp = 12.0;
        when(c.bot.getHealth()).thenReturn(12.0);
        assertFalse(new SafePearlEscapeSkill().canExecute(c.build()));
    }

    @Test
    void shieldBreakerRequiresGroundedBlockingTargetAndAxe() {
        Ctx c = new Ctx();
        c.mats.add(Material.DIAMOND_AXE);
        c.targetBlocking = true;
        c.dist(3.0);
        assertTrue(new ShieldBreakerSkill().canExecute(c.build()));
        c.botGrounded = false;
        assertFalse(new ShieldBreakerSkill().canExecute(c.build()));
        c.botGrounded = true;
        c.targetBlocking = false;
        assertFalse(new ShieldBreakerSkill().canExecute(c.build()));
    }

    @Test
    void antiStunDropNeedsOwnShieldEnemyAxeAndMeleeRange() {
        Ctx c = new Ctx();
        c.mats.add(Material.DIAMOND_AXE);
        c.botBlocking = true;
        c.targetMain = Material.NETHERITE_AXE;
        c.dist(3.0);
        assertTrue(new AntiStunDropSkill().canExecute(c.build()));
        c.botBlocking = false;
        assertFalse(new AntiStunDropSkill().canExecute(c.build()));
        c.botBlocking = true;
        c.targetMain = Material.DIAMOND_SWORD;
        assertFalse(new AntiStunDropSkill().canExecute(c.build()));
        c.targetMain = Material.NETHERITE_AXE;
        c.dist(4.5);
        assertFalse(new AntiStunDropSkill().canExecute(c.build()));
    }

    @Test
    void pearlFlashComboRequiresPearlWeaponExplosiveAndRange() {
        Ctx c = mace();
        c.mats.add(Material.ENDER_PEARL);
        c.mats.add(Material.OBSIDIAN);
        c.mats.add(Material.END_CRYSTAL);
        c.dist(9.0);
        assertTrue(new PearlFlashComboSkill().canExecute(c.build()));
        c.dist(4.5);
        assertTrue(new PearlFlashComboSkill().canExecute(c.build()));
        c.dist(4.0);
        assertTrue(new PearlFlashComboSkill().canExecute(c.build()));
        c.dist(3.0);
        assertFalse(new PearlFlashComboSkill().canExecute(c.build()));
        c.dist(9.0);
        c.mats.remove(Material.END_CRYSTAL);
        assertFalse(new PearlFlashComboSkill().canExecute(c.build()));
    }

    @Test
    void hitCrystalRequiresMeleeMaterialsAndRangeBand() {
        Ctx c = mace();
        c.mats.add(Material.OBSIDIAN);
        c.mats.add(Material.END_CRYSTAL);
        c.dist(2.5);
        assertTrue(new HitCrystalSkill().canExecute(c.build()));
        c.dist(1.0);
        assertFalse(new HitCrystalSkill().canExecute(c.build()));
        c.dist(4.5);
        assertFalse(new HitCrystalSkill().canExecute(c.build()));
    }

    @Test
    void dtapCrystalRequiresExistingBaseTwoCrystalsAndSafeHp() {
        Ctx c = new Ctx();
        c.mats.add(Material.OBSIDIAN);
        c.counts.put(Material.END_CRYSTAL, 2);
        c.dist(3.0);
        assertTrue(new DtapCrystalSkill().canExecute(c.build()));
        c.counts.put(Material.END_CRYSTAL, 1);
        assertFalse(new DtapCrystalSkill().canExecute(c.build()));
        c.counts.put(Material.END_CRYSTAL, 2);
        c.hp = 6.0;
        when(c.bot.getHealth()).thenReturn(6.0);
        assertFalse(new DtapCrystalSkill().canExecute(c.build()));
    }

    @Test
    void elytraMaceMaskedOnGroundedCloseRangeAndDuringPostAttemptCooldown() {
        Ctx c = mace();
        c.mats.add(Material.ELYTRA);
        c.mats.add(Material.WIND_CHARGE);
        c.botGrounded = true;
        c.dist(3.0);
        assertFalse(new ElytraMaceSkill().canExecute(c.build()));
        c.dist(6.0);
        assertTrue(new ElytraMaceSkill().canExecute(c.build()));
        // Airborne/gliding trigger works even inside the grounded distance band.
        c.dist(3.0);
        when(c.bot.isGliding()).thenReturn(true);
        assertTrue(new ElytraMaceSkill().canExecute(c.build()));
        when(c.bot.isGliding()).thenReturn(false);
        c.botGrounded = false;
        assertTrue(new ElytraMaceSkill().canExecute(c.build()));
        c.botGrounded = true;
        c.dist(8.0);
        when(c.runtime.isSkillOnCooldown(CombatSkillId.ELYTRA_MACE)).thenReturn(true);
        assertFalse(new ElytraMaceSkill().canExecute(c.build()));
    }

    @Test
    void elytraMaceEnteringCooldownMasksNextSelection() {
        Ctx c = mace();
        c.mats.add(Material.ELYTRA);
        c.mats.add(Material.WIND_CHARGE);
        when(c.runtime.tick()).thenReturn(5L);
        ElytraMaceSkill skill = new ElytraMaceSkill();
        BotContext ctx = c.build();
        skill.start(ctx);
        when(c.runtime.tick()).thenReturn(200L);
        assertTrue(skill.isFinished(ctx));
        org.mockito.Mockito.verify(c.runtime).markSkillCooldown(
                CombatSkillId.ELYTRA_MACE, ElytraMaceSkill.POST_ATTEMPT_COOLDOWN_TICKS);
        when(c.runtime.isSkillOnCooldown(CombatSkillId.ELYTRA_MACE)).thenReturn(true);
        c.dist(8.0);
        assertFalse(new ElytraMaceSkill().canExecute(c.build()));
    }

    @Test
    void anchorComboRequiresAnchorGlowstoneAndRange() {
        Ctx c = new Ctx();
        c.mats.add(Material.RESPAWN_ANCHOR);
        c.mats.add(Material.GLOWSTONE);
        c.dist(4.0);
        assertTrue(new AnchorComboSkill().canExecute(c.build()));
        c.mats.remove(Material.GLOWSTONE);
        assertFalse(new AnchorComboSkill().canExecute(c.build()));
        c.mats.add(Material.GLOWSTONE);
        c.dist(7.0);
        assertFalse(new AnchorComboSkill().canExecute(c.build()));
        c.dist(4.6);
        assertFalse(new AnchorComboSkill().canExecute(c.build()));
    }

    @Test
    void anchorComboFailedExitEntersCooldownAndCannotSpam() {
        Ctx c = new Ctx();
        c.mats.add(Material.RESPAWN_ANCHOR);
        c.mats.add(Material.GLOWSTONE);
        c.dist(3.0);
        when(c.runtime.tick()).thenReturn(5L);
        AnchorComboSkill skill = new AnchorComboSkill();
        BotContext ctx = c.build();
        skill.start(ctx);
        // No replaceable placement cell (mock blocks are obsidian): phase fails.
        skill.tick(ctx);
        when(c.runtime.tick()).thenReturn(6L);
        assertTrue(skill.isFinished(ctx));
        org.mockito.Mockito.verify(c.runtime).markSkillCooldown(
                CombatSkillId.ANCHOR_COMBO, AnchorComboSkill.FAILURE_COOLDOWN_TICKS);
        when(c.runtime.isSkillOnCooldown(CombatSkillId.ANCHOR_COMBO)).thenReturn(true);
        assertFalse(new AnchorComboSkill().canExecute(c.build()));
    }

    @Test
    void pearlCatchIsMaskedDuringAttemptCooldown() {
        Ctx c = new Ctx();
        c.mats.add(Material.ENDER_PEARL);
        EnderPearl pearl = mock(EnderPearl.class);
        when(pearl.isValid()).thenReturn(true);
        when(pearl.isDead()).thenReturn(false);
        when(pearl.isOnGround()).thenReturn(false);
        when(pearl.getLocation()).thenReturn(new Location(c.world, 2, 65, 2));
        when(c.bot.getNearbyEntities(anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of(pearl));
        assertTrue(new PearlCatchSkill().canExecute(c.build()));
        when(c.runtime.isSkillOnCooldown(CombatSkillId.PEARL_CATCH)).thenReturn(true);
        assertFalse(new PearlCatchSkill().canExecute(c.build()));
    }

    @Test
    void cartSkillsRequireKitCartsMaterialsAndRangeBand() {
        Ctx c = new Ctx();
        c.mats.add(Material.RAIL);
        c.mats.add(Material.TNT_MINECART);
        c.mats.add(Material.FLINT_AND_STEEL);
        c.dist(4.5);
        assertTrue(new CartComboSkill().canExecute(c.build()));
        assertTrue(new InstaCartSkill().canExecute(c.build()));
        c.mats.add(Material.CROSSBOW);
        c.mats.add(Material.ARROW);
        c.dist(6.0);
        assertTrue(new CrossbowCartSkill().canExecute(c.build()));
        c.dist(3.0);
        assertFalse(new CrossbowCartSkill().canExecute(c.build()));
        c.dist(7.0);
        assertFalse(new InstaCartSkill().canExecute(c.build()));
        c.mats.remove(Material.TNT_MINECART);
        assertFalse(new CartComboSkill().canExecute(c.build()));
        assertFalse(new InstaCartSkill().canExecute(c.build()));
    }

    @Test
    void webExplosiveTrapRequiresCobwebExplosiveAndRange() {
        Ctx c = new Ctx();
        c.mats.add(Material.COBWEB);
        c.mats.add(Material.OBSIDIAN);
        c.mats.add(Material.END_CRYSTAL);
        c.dist(3.5);
        assertTrue(new WebExplosiveTrapSkill().canExecute(c.build()));
        c.dist(2.0);
        assertFalse(new WebExplosiveTrapSkill().canExecute(c.build()));
        c.dist(3.5);
        c.mats.remove(Material.COBWEB);
        assertFalse(new WebExplosiveTrapSkill().canExecute(c.build()));
    }

    @Test
    void bowCrossbowPressureAvoidsCloseRangeSpam() {
        Ctx c = new Ctx();
        c.mats.add(Material.BOW);
        c.mats.add(Material.ARROW);
        c.dist(10.0);
        assertTrue(new BowCrossbowPressureSkill().canExecute(c.build()));
        c.dist(4.0);
        assertFalse(new BowCrossbowPressureSkill().canExecute(c.build()));
        c.mats.remove(Material.ARROW);
        c.dist(10.0);
        assertFalse(new BowCrossbowPressureSkill().canExecute(c.build()));
    }

    @Test
    void riptideDiveRequiresTridentWaterOrRainAndRange() {
        Ctx c = new Ctx();
        c.mats.add(Material.TRIDENT);
        c.dist(8.0);
        when(c.bot.isInWater()).thenReturn(true);
        assertTrue(new RiptideDiveSkill().canExecute(c.build()));
        when(c.bot.isInWater()).thenReturn(false);
        when(c.world.hasStorm()).thenReturn(false);
        assertFalse(new RiptideDiveSkill().canExecute(c.build()));
        when(c.world.hasStorm()).thenReturn(true);
        assertTrue(new RiptideDiveSkill().canExecute(c.build()));
    }

    @Test
    void centralMeleeGuardBlocksEveryUtilityMaterial() {
        Material[] blocked = {
                Material.GOLDEN_APPLE, Material.ENCHANTED_GOLDEN_APPLE,
                Material.WIND_CHARGE, Material.ENDER_PEARL, Material.POTION,
                Material.SPLASH_POTION, Material.MUSHROOM_STEW, Material.OBSIDIAN,
                Material.END_CRYSTAL, Material.RESPAWN_ANCHOR, Material.GLOWSTONE,
                Material.TOTEM_OF_UNDYING, Material.FIREWORK_ROCKET, Material.RAIL,
                Material.POWERED_RAIL, Material.DETECTOR_RAIL, Material.ACTIVATOR_RAIL,
                Material.TNT_MINECART, Material.FLINT_AND_STEEL, Material.FIRE_CHARGE,
                Material.COBWEB, Material.CROSSBOW, Material.BOW
        };
        for (Material m : blocked) {
            assertTrue(SkillConditions.blocksMeleeSwing(m), "expected guard for " + m);
        }
        assertFalse(SkillConditions.blocksMeleeSwing(Material.DIAMOND_SWORD));
        assertFalse(SkillConditions.blocksMeleeSwing(Material.MACE));
        assertFalse(SkillConditions.blocksMeleeSwing(Material.NETHERITE_AXE));
        assertFalse(SkillConditions.blocksMeleeSwing(Material.NETHERITE_SPEAR));
    }

    @Test
    void weaponPriorityPrefersAirborneMaceThenSwordAxeSpear() {
        assertTrue(SkillConditions.weaponPriority(Material.MACE, true)
                > SkillConditions.weaponPriority(Material.DIAMOND_SWORD, true));
        assertTrue(SkillConditions.weaponPriority(Material.DIAMOND_SWORD, false)
                > SkillConditions.weaponPriority(Material.DIAMOND_AXE, false));
        assertTrue(SkillConditions.weaponPriority(Material.DIAMOND_AXE, false)
                > SkillConditions.weaponPriority(Material.TRIDENT, false));
        assertTrue(SkillConditions.weaponPriority(Material.TRIDENT, false)
                > SkillConditions.weaponPriority(Material.MACE, false));
        assertTrue(SkillConditions.weaponPriority(Material.MACE, false) > 0);
    }

    @Test
    void safePearlEscapeMasksAboveNineHpAndDuringHundredTickCooldown() {
        Ctx c = new Ctx();
        c.mats.add(Material.ENDER_PEARL);
        c.dist(3.0);
        c.hp = 9.0;
        assertTrue(new SafePearlEscapeSkill().canExecute(c.build()));
        c.hp = 9.5;
        assertFalse(new SafePearlEscapeSkill().canExecute(c.build()));
        c.hp = 5.0;
        c.dist(5.0);
        assertFalse(new SafePearlEscapeSkill().canExecute(c.build()));
        c.dist(4.9);
        assertTrue(new SafePearlEscapeSkill().canExecute(c.build()));
        when(c.runtime.canThrowDefensivePearl()).thenReturn(false);
        assertFalse(new SafePearlEscapeSkill().canExecute(c.build()));
    }

    @Test
    void pearlFlashComboAllowsHealthyOrTotemAnchorAtFourPointFive() {
        Ctx c = new Ctx();
        c.mats.add(Material.ENDER_PEARL);
        c.mats.add(Material.RESPAWN_ANCHOR);
        c.mats.add(Material.GLOWSTONE);
        c.dist(4.5);
        c.hp = 14.0;
        assertTrue(new PearlFlashComboSkill().canExecute(c.build()));
        c.hp = 8.0;
        assertFalse(new PearlFlashComboSkill().canExecute(c.build()));
        when(c.runtime.hasOffhandTotem()).thenReturn(true);
        assertTrue(new PearlFlashComboSkill().canExecute(c.build()));
        when(c.runtime.hasOffhandTotem()).thenReturn(false);
        c.hp = 14.0;
        c.dist(3.9);
        assertFalse(new PearlFlashComboSkill().canExecute(c.build()));
        when(c.runtime.isRetreatingOrHealing()).thenReturn(true);
        assertTrue(new PearlFlashComboSkill().canExecute(c.build()));
        when(c.runtime.isRetreatingOrHealing()).thenReturn(false);
    }

    @Test
    void pearlMaceHonorsFourPointFiveMinAndWindChargeCooldown() {
        Ctx c = mace();
        c.mats.add(Material.ENDER_PEARL);
        c.hp = 14.0;
        c.dist(4.5);
        assertTrue(new PearlMaceSkill().canExecute(c.build()));
        c.dist(4.4);
        assertFalse(new PearlMaceSkill().canExecute(c.build()));
        c.dist(6.0);
        c.mats.add(Material.WIND_CHARGE);
        assertFalse(new PearlMaceSkill().canExecute(c.build()));
        when(c.runtime.isWindChargeOnCooldown()).thenReturn(true);
        assertTrue(new PearlMaceSkill().canExecute(c.build()));
        c.hp = 7.0;
        when(c.runtime.isWindChargeOnCooldown()).thenReturn(false);
        c.mats.remove(Material.WIND_CHARGE);
        assertFalse(new PearlMaceSkill().canExecute(c.build()));
        when(c.runtime.hasOffhandTotem()).thenReturn(true);
        assertTrue(new PearlMaceSkill().canExecute(c.build()));
    }

    @Test
    void windLaunchSmashForcesForwardSprintAirSteering() {
        Ctx c = new Ctx();
        c.mats.add(Material.WIND_CHARGE);
        c.mats.add(Material.MACE);
        c.botGrounded = true;
        c.dist(4.0);
        when(c.runtime.throwWindCharge(org.mockito.ArgumentMatchers.anyFloat(),
                org.mockito.ArgumentMatchers.anyFloat(),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
        org.mockito.Mockito.doReturn(true).when(c.runtime).swapToMaterial(Material.WIND_CHARGE);
        WindLaunchSmashSkill skill = new WindLaunchSmashSkill();
        BotContext ctx = c.build();
        skill.start(ctx);
        skill.tick(ctx);
        c.botGrounded = false;
        skill.tick(ctx);
        org.mockito.Mockito.verify(c.runtime).setMovementOverride(1, 0, true, false, false);
        org.mockito.Mockito.verify(c.runtime, org.mockito.Mockito.atLeastOnce())
                .setAimPoint(any(Location.class));
    }

    @Test
    void windBurstChainForcesForwardSprintAirSteering() {
        Ctx c = new Ctx();
        c.mats.add(Material.MACE);
        c.botGrounded = false;
        c.dist(4.0);
        when(c.runtime.lastMaceSmashTick()).thenReturn(2L);
        when(c.runtime.tick()).thenReturn(5L);
        WindBurstChainSkill skill = new WindBurstChainSkill();
        BotContext ctx = c.build();
        skill.start(ctx);
        skill.tick(ctx);
        org.mockito.Mockito.verify(c.runtime).setMovementOverride(1, 0, true, false, false);
        org.mockito.Mockito.verify(c.runtime, org.mockito.Mockito.atLeastOnce())
                .setAimPoint(any(Location.class));
    }

    @Test
    void skillRegistryCreatesAllTwentySevenSkills() {
        boolean[] seen = new boolean[CombatSkillId.ORDERED.length];
        for (CombatSkillId id : CombatSkillId.ORDERED) {
            CombatSkill skill = SkillRegistry.create(id);
            assertTrue(skill.id() == id);
            seen[id.ordinal()] = true;
        }
        for (boolean b : seen) {
            assertTrue(b);
        }
    }
}
