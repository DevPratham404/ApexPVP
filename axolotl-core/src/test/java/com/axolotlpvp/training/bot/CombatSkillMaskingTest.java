package com.axolotlpvp.training.bot;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.skills.BotContext;
import com.axolotlpvp.training.bot.skills.CombatSkillId;
import com.axolotlpvp.training.bot.skills.CreateSpaceSkill;
import com.axolotlpvp.training.bot.skills.MeleeNeutralSkill;
import com.axolotlpvp.training.bot.skills.SkillConditions;
import com.axolotlpvp.training.bot.skills.WindLaunchSmashSkill;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Locks the macro-action canExecute masking and the immediate Mace fix. */
class CombatSkillMaskingTest {

    private static final KitCapabilities MACE_KIT =
            new KitCapabilities(false, false, true, false, true, false, false, true);

    private static BotContext maceContext(boolean grounded, double dist,
                                          int windCharges, boolean swordOrAxe) {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = mock(Player.class);
        when(runtime.capabilities()).thenReturn(MACE_KIT);
        when(runtime.bot()).thenReturn(bot);
        when(runtime.distanceToTarget()).thenReturn(dist);
        when(runtime.countMaterial(Material.WIND_CHARGE)).thenReturn(windCharges);
        when(runtime.tick()).thenReturn(5L);
        when(bot.isOnGround()).thenReturn(grounded);
        when(runtime.hasMaterialMatching(any())).thenAnswer(invocation -> {
            Predicate<Material> predicate = invocation.getArgument(0);
            return swordOrAxe && (predicate.test(Material.IRON_SWORD)
                    || predicate.test(Material.NETHERITE_AXE));
        });
        return new BotContext(runtime);
    }

    @Test
    void windLaunchMaskedOutWhenNoWindCharge() {
        BotContext noCharge = maceContext(false, 6.0, 0, false);
        assertFalse(new WindLaunchSmashSkill().canExecute(noCharge));

        BotContext withCharge = maceContext(false, 6.0, 1, false);
        assertTrue(new WindLaunchSmashSkill().canExecute(withCharge));
    }

    @Test
    void groundedMaceMeleeSuppressedWhenWindChargeReady() {
        assertTrue(SkillConditions.maceMeleeSuppressed(true, true, 2.5, true, false));
        assertTrue(SkillConditions.maceMeleeSuppressed(true, true, 2.5, false, true));
        // No resource to escape with -> plain Mace swings are allowed again.
        assertFalse(SkillConditions.maceMeleeSuppressed(true, true, 2.5, false, false));
        // Airborne smashes and long range are not grounded Mace spam.
        assertFalse(SkillConditions.maceMeleeSuppressed(true, false, 2.5, true, true));
        assertFalse(SkillConditions.maceMeleeSuppressed(true, true, 4.0, true, true));
        assertFalse(SkillConditions.maceMeleeSuppressed(false, true, 2.5, true, true));

        BotContext ctx = maceContext(true, 2.5, 1, false);
        assertFalse(new MeleeNeutralSkill().canExecute(ctx));
        assertTrue(new CreateSpaceSkill().canExecute(ctx));
        assertTrue(new WindLaunchSmashSkill().canExecute(ctx));
    }

    @Test
    void maskedMaceMeleeAllowsNeutralWhenNoResources() {
        BotContext ctx = maceContext(true, 2.5, 0, false);
        assertTrue(new MeleeNeutralSkill().canExecute(ctx));
    }

    @Test
    void skillIdsCoverAllTwentySevenMacroActions() {
        assertEquals(27, CombatSkillId.ORDERED.length);
        // Original 9 indices preserved for existing ONNX selectors.
        assertEquals(CombatSkillId.WIND_LAUNCH_SMASH, CombatSkillId.ORDERED[0]);
        assertEquals(CombatSkillId.MELEE_NEUTRAL, CombatSkillId.ORDERED[8]);
        assertEquals(CombatSkillId.SPEAR_MACE, CombatSkillId.ORDERED[9]);
        assertEquals(CombatSkillId.RIPTIDE_DIVE, CombatSkillId.ORDERED[26]);
    }
}
