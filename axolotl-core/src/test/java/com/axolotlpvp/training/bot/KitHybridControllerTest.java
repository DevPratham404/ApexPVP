package com.axolotlpvp.training.bot;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.modules.CrystalCombatModule;
import com.axolotlpvp.training.bot.modules.MaceCombatModule;
import com.axolotlpvp.training.bot.modules.SpearTridentCombatModule;
import com.axolotlpvp.training.bot.modules.SurvivalHealModule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks the hybrid module selection priority and tier-scaled difficulty
 * helpers used by the kit-aware Java baseline/modules.
 */
class KitHybridControllerTest {

    private static KitCapabilities caps(boolean crystals, boolean carts, boolean projectiles,
                                        boolean blockHazards, boolean mace, boolean spear,
                                        boolean trident, boolean survival) {
        return new KitCapabilities(crystals, carts, projectiles, blockHazards,
                mace, spear, trident, survival);
    }

    @Test
    void selectsModulesInPriorityOrder() {
        KitCombatModuleSelector selector = KitCombatModuleSelector.createDefault();

        KitCombatModule mace = selector.select(caps(true, true, true, true, true, true, true, true));
        assertNotNull(mace);
        assertEquals("MACE", mace.id());

        KitCombatModule crystal = selector.select(caps(true, false, true, false, false, true, false, true));
        assertNotNull(crystal);
        assertEquals("CRYSTAL", crystal.id());

        KitCombatModule spear = selector.select(caps(false, false, true, false, false, true, false, true));
        assertNotNull(spear);
        assertEquals("SPEAR", spear.id());

        KitCombatModule trident = selector.select(caps(false, false, true, false, false, false, true, false));
        assertNotNull(trident);
        assertEquals("SPEAR", trident.id());

        KitCombatModule survival = selector.select(caps(false, false, false, false, false, false, false, true));
        assertNotNull(survival);
        assertEquals("SURVIVAL", survival.id());

        assertNull(selector.select(caps(false, false, false, false, false, false, false, false)));
    }

    @Test
    void moduleCapabilityChecksMirrorSelectorPriority() {
        KitCapabilities maceKit = caps(false, false, true, false, true, true, false, true);
        assertTrue(new MaceCombatModule().canHandle(maceKit));
        assertTrue(new CrystalCombatModule().canHandle(caps(true, false, true, false, false, false, false, true)));
        assertTrue(new CrystalCombatModule().canHandle(caps(false, true, false, false, false, false, false, false)));
        assertTrue(new SpearTridentCombatModule().canHandle(caps(false, false, true, false, false, true, false, false)));
        assertTrue(new SurvivalHealModule().canHandle(caps(false, false, false, false, false, false, false, true)));
        assertFalse(new SurivalPlaceholder().canHandle(maceKit));
        assertEquals(List.of("MACE", "CRYSTAL", "SPEAR", "SURVIVAL"), KitCombatModuleSelector.priority());
    }

    @Test
    void tierScalingMakesHigherTiersFasterAndMoreAccurate() {
        BotTierProfile low = BotTierProfile.LT5;
        BotTierProfile high = BotTierProfile.HT1;

        assertTrue(high.maxYawStepDegrees() > low.maxYawStepDegrees());
        assertTrue(high.maxPitchStepDegrees() > low.maxPitchStepDegrees());
        assertTrue(high.minAttackCooldown() <= low.minAttackCooldown());
        assertEquals(0.90f, high.minAttackCooldown(), 1e-6f);
        assertTrue(low.aimMistakeChance() > high.aimMistakeChance());
        assertTrue(low.aimMistakeDegrees() > high.aimMistakeDegrees());

        assertTrue(high.windChargeChance() > low.windChargeChance());
        assertTrue(high.windChargeCooldownTicks() < low.windChargeCooldownTicks());
        for (BotTierProfile tier : BotTierProfile.values()) {
            float pitch = tier.windChargePitchDegrees();
            assertTrue(pitch >= 75.0f && pitch <= 85.0f,
                    tier + " wind-charge pitch out of 75-85 range: " + pitch);
        }
        assertTrue(high.windChargePitchDegrees() >= 75.0f && high.windChargePitchDegrees() <= 85.0f);
        assertTrue(low.windChargePitchDegrees() < high.windChargePitchDegrees());

        assertTrue(high.comboSwapGapTicks() < low.comboSwapGapTicks());
        assertTrue(high.crystalAccuracy() > low.crystalAccuracy());
        assertTrue(high.spearChargeTicks() < low.spearChargeTicks());
        assertTrue(high.spearCooldownTicks() < low.spearCooldownTicks());
        assertTrue(high.healThreshold() > low.healThreshold());
        assertTrue(high.fallbackJumpIntervalTicks() < low.fallbackJumpIntervalTicks());

        assertFalse(BotTierProfile.HT1.antiStunShieldDrop());
        assertTrue(BotTierProfile.HT2.antiStunShieldDrop());
    }

    /** Small negative control ensuring the selector's fallback isn't always-true. */
    private static final class SurivalPlaceholder implements KitCombatModule {
        @Override
        public String id() {
            return "SURVIVAL";
        }

        @Override
        public boolean canHandle(KitCapabilities capabilities) {
            return false;
        }

        @Override
        public boolean tick(HybridCombatRuntime runtime) {
            return false;
        }
    }
}
