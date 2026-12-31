package com.axolotlpvp.training.bot;

import com.axolotlpvp.training.bot.modules.SurvivalHealModule;
import com.axolotlpvp.training.bot.skills.RetreatHealSkill;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Locks RETREAT_HEAL movement/strafing while eating and immediate cancel rules. */
class RetreatHealBehaviorTest {

    private static Player botEating() {
        Player bot = mock(Player.class);
        when(bot.hasActiveItem()).thenReturn(true);
        when(bot.getActiveItem()).thenReturn(new ItemStack(Material.GOLDEN_APPLE));
        when(bot.getActiveItemHand()).thenReturn(EquipmentSlot.HAND);
        when(bot.getHealth()).thenReturn(10.0);
        when(bot.isOnGround()).thenReturn(true);
        return bot;
    }

    @Test
    void survivalModuleStrafesAndJumpResetsWhileEating() {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = botEating();
        Player target = mock(Player.class);
        when(runtime.bot()).thenReturn(bot);
        when(runtime.target()).thenReturn(target);
        when(runtime.tick()).thenReturn(12L);
        when(runtime.distanceToTarget()).thenReturn(5.0);
        when(runtime.shouldStopHealingConsume(bot)).thenReturn(false);

        SurvivalHealModule module = new SurvivalHealModule();
        assertTrue(module.tick(runtime));

        // tick 12: strafe right, periodic jump-reset, backing away while consuming.
        verify(runtime).setMovementOverride(-1, 1, true, true, false);
        verify(runtime).suppressAttack();
        verify(runtime).markRetreating(true, true);
        verify(runtime).lockHotbar();
    }

    @Test
    void survivalModuleCancelsAndSwapsWeaponWhenThreatCloses() {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = botEating();
        Player target = mock(Player.class);
        when(runtime.bot()).thenReturn(bot);
        when(runtime.target()).thenReturn(target);
        when(runtime.tick()).thenReturn(30L);
        when(runtime.distanceToTarget()).thenReturn(3.2);
        when(runtime.shouldStopHealingConsume(bot)).thenReturn(true);

        SurvivalHealModule module = new SurvivalHealModule();
        module.tick(runtime);

        verify(runtime).cancelHealConsume(bot);
        verify(runtime).setModuleState("HEAL_CANCEL");
        verify(runtime, never()).setMovementOverride(anyInt(), anyInt(), anyBoolean(),
                anyBoolean(), anyBoolean());
    }

    @Test
    void retreatHealSkillCancelsImmediatelyUnderMeleeThreat() {
        HybridCombatRuntime runtime = mock(HybridCombatRuntime.class);
        Player bot = botEating();
        Player target = mock(Player.class);
        when(runtime.bot()).thenReturn(bot);
        when(runtime.target()).thenReturn(target);
        when(runtime.tick()).thenReturn(20L);
        when(runtime.distanceToTarget()).thenReturn(3.0);
        when(runtime.shouldStopHealingConsume(bot)).thenReturn(true);
        when(runtime.cancelHealConsume(bot)).thenReturn(true);

        RetreatHealSkill skill = new RetreatHealSkill();
        var ctx = new com.axolotlpvp.training.bot.skills.BotContext(runtime);
        skill.start(ctx);
        skill.tick(ctx);

        verify(runtime).cancelHealConsume(bot);
        verify(runtime).setModuleState("HEAL_CANCEL");
        assertTrue(skill.isFinished(ctx));
        assertFalse(runtime.isConsuming());
    }
}
