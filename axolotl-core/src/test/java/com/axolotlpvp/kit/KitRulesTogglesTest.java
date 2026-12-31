package com.axolotlpvp.kit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Kit rule toggles")
class KitRulesTogglesTest {

    @Test
    @DisplayName("defaults disable building/mobs and keep hunger, regen and fall damage on")
    void testDefaults() {
        KitRules rules = KitRules.defaults();
        assertFalse(rules.allowBuild());
        assertFalse(rules.allowBlockBreak());
        assertFalse(rules.allowMobs());
        assertTrue(rules.allowHunger());
        assertTrue(rules.naturalRegeneration());
        assertTrue(rules.fallDamage());
    }

    @Test
    @DisplayName("with* methods preserve unrelated rules")
    void testWithMethods() {
        KitRules rules = KitRules.defaults()
                .withAllowBuild(true)
                .withAllowBlockBreak(true)
                .withAllowHunger(false)
                .withAllowMobs(true)
                .withNaturalRegeneration(false)
                .withFallDamage(false)
                .withEnderPearlCooldown(15)
                .withGoldenAppleCooldown(10);

        assertTrue(rules.allowBuild());
        assertTrue(rules.allowBlockBreak());
        assertFalse(rules.allowHunger());
        assertTrue(rules.allowMobs());
        assertFalse(rules.naturalRegeneration());
        assertFalse(rules.fallDamage());
        assertEquals(15, rules.enderPearlCooldown());
        assertEquals(10, rules.goldenAppleCooldown());
    }
}
