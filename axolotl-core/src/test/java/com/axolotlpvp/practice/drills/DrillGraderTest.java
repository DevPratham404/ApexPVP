package com.axolotlpvp.practice.drills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Drill pass/fail sequence state machine")
class DrillGraderTest {

    @Test
    @DisplayName("STUN_SLAM fails if a mace smash is recorded before the axe stun")
    void testStunSlamRejectsMaceFirst() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("STUN_SLAM"));

        DrillGrader.Result earlySmash = grader.record(DrillSignal.PLAYER_MACE_SMASH);
        assertEquals(DrillGrader.Status.FAILED, earlySmash.status());
        assertEquals(DrillSignal.PLAYER_AXE_HIT_SHIELD, earlySmash.expected());
        assertTrue(grader.isFailed());
    }

    @Test
    @DisplayName("STUN_SLAM passes only after axe stun then falling mace smash")
    void testStunSlamPassSequence() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("STUN_SLAM"));

        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_AXE_HIT_SHIELD).status());
        assertEquals(DrillSignal.PLAYER_MACE_SMASH, grader.expected());
        DrillGrader.Result done = grader.record(DrillSignal.PLAYER_MACE_SMASH);
        assertEquals(DrillGrader.Status.COMPLETED, done.status());
        assertTrue(grader.isComplete());
    }

    @Test
    @DisplayName("Unrelated signals are ignored without breaking the rep")
    void testUnrelatedSignalsIgnored() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("STUN_SLAM"));

        DrillGrader.Result result = grader.record(DrillSignal.PLAYER_PEARL_THROWN);
        assertEquals(DrillGrader.Status.IGNORED, result.status());
        assertFalse(grader.isFailed());
        assertEquals(0, grader.progress());
        assertEquals(DrillSignal.PLAYER_AXE_HIT_SHIELD, grader.expected());
    }

    @Test
    @DisplayName("Repeating an already-consumed action does not fail the drill")
    void testRepeatedConsumedSignalIgnored() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("PEARL_MACE"));

        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_PEARL_THROWN).status());
        // A second pearl while waiting for the mace hit is harmless.
        assertEquals(DrillGrader.Status.IGNORED, grader.record(DrillSignal.PLAYER_PEARL_THROWN).status());
        assertFalse(grader.isFailed());
        assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.PLAYER_MACE_HIT).status());
    }

    @Test
    @DisplayName("Duplicate required steps work for WIND_BURST_CHAIN (smash, bounce, smash)")
    void testWindBurstChainDuplicates() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("WIND_BURST_CHAIN"));

        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_MACE_SMASH).status());
        assertEquals(DrillSignal.PLAYER_MACE_SMASH, grader.expected());
        assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.PLAYER_MACE_SMASH).status());

        // A non-falling mace hit is not a smash and must not complete the chain.
        grader.reset();
        assertEquals(DrillGrader.Status.IGNORED, grader.record(DrillSignal.PLAYER_MACE_HIT).status());
        assertFalse(grader.isComplete());
    }

    @Test
    @DisplayName("WIND_LAUNCH_SMASH requires the self wind launch before the smash")
    void testWindLaunchSmashOrder() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("WIND_LAUNCH_SMASH"));
        assertEquals(DrillGrader.Status.FAILED, grader.record(DrillSignal.PLAYER_MACE_SMASH).status());

        grader.reset();
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_WIND_LAUNCHED).status());
        // A wind charge hit on the bot is not a replacement for launching yourself.
        assertEquals(DrillGrader.Status.IGNORED, grader.record(DrillSignal.PLAYER_WIND_CHARGE_HIT).status());
        assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.PLAYER_MACE_SMASH).status());
    }

    @Test
    @DisplayName("HIT_SELECT_SPACING rejects spacing before the first hit")
    void testHitSelectSpacingOrder() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("HIT_SELECT_SPACING"));
        assertEquals(DrillGrader.Status.FAILED, grader.record(DrillSignal.PLAYER_SPACED_OUT).status());

        grader.reset();
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_HIT).status());
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_SPACED_OUT).status());
        assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.PLAYER_HIT).status());
    }

    @Test
    @DisplayName("DTAP_CRYSTAL grades place-hit-place-hit")
    void testDtapCrystal() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("DTAP_CRYSTAL"));
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_CRYSTAL_PLACED).status());
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_CRYSTAL_HIT).status());
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_CRYSTAL_PLACED).status());
        assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.PLAYER_CRYSTAL_HIT).status());
    }

    @Test
    @DisplayName("A falling mace smash satisfies a generic mace hit step")
    void testFallingSmashCountsAsMaceHit() {
        DrillGrader pearlMace = new DrillGrader(DrillRegistry.byId("PEARL_MACE"));
        assertEquals(DrillGrader.Status.ADVANCED, pearlMace.record(DrillSignal.PLAYER_PEARL_THROWN).status());
        assertEquals(DrillGrader.Status.COMPLETED, pearlMace.record(DrillSignal.PLAYER_MACE_SMASH).status());

        // A non-falling mace hit still must not satisfy a drill that requires a smash.
        DrillGrader stunSlam = new DrillGrader(DrillRegistry.byId("STUN_SLAM"));
        assertEquals(DrillGrader.Status.ADVANCED, stunSlam.record(DrillSignal.PLAYER_AXE_HIT_SHIELD).status());
        assertEquals(DrillGrader.Status.IGNORED, stunSlam.record(DrillSignal.PLAYER_MACE_HIT).status());
        assertFalse(stunSlam.isComplete());
    }

    @Test
    @DisplayName("ANCHOR_COMBO needs the blast to damage the bot before the follow-up hit")
    void testAnchorComboNeedsBlastDamage() {
        DrillGrader anchor = new DrillGrader(DrillRegistry.byId("ANCHOR_COMBO"));
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_PLACED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_CHARGED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_DETONATED).status());
        // Swinging too early, before the explosion connects, is out of order.
        assertEquals(DrillGrader.Status.FAILED, anchor.record(DrillSignal.PLAYER_HIT).status());

        anchor.reset();
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_PLACED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_CHARGED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_DETONATED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.BOT_CRYSTAL_DAMAGE).status());
        assertEquals(DrillGrader.Status.COMPLETED, anchor.record(DrillSignal.PLAYER_HIT).status());

        // Any mace strike still satisfies the generic melee hit step.
        DrillGrader direct = new DrillGrader(List.of(DrillSignal.PLAYER_HIT));
        assertEquals(DrillGrader.Status.COMPLETED, direct.record(DrillSignal.PLAYER_MACE_SMASH).status());
    }

    @Test
    @DisplayName("Cart drills need the blast to connect with the bot")
    void testCartDrillsNeedBlastDamage() {
        for (String id : List.of("INSTA_CART", "CROSSBOW_CART")) {
            DrillGrader grader = new DrillGrader(DrillRegistry.byId(id));
            assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_CART_PLACED).status());
            if (id.equals("INSTA_CART")) {
                assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_CART_DETONATED).status());
            } else {
                assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_CART_SHOT).status());
            }
            assertFalse(grader.isComplete(), id + " cannot pass without damaging the bot");
            assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.BOT_CRYSTAL_DAMAGE).status());
        }
    }

    @Test
    @DisplayName("Grader reset clears progress and failure state")
    void testReset() {
        DrillGrader grader = new DrillGrader(List.of(DrillSignal.PLAYER_HIT, DrillSignal.PLAYER_MACE_SMASH));
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_HIT).status());
        // MACE_SMASH is expected next; a second HIT is a consumed signal.
        assertEquals(DrillGrader.Status.IGNORED, grader.record(DrillSignal.PLAYER_HIT).status());
        grader.reset();
        assertFalse(grader.isFailed());
        assertEquals(0, grader.progress());
        assertEquals(DrillSignal.PLAYER_HIT, grader.expected());
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_HIT).status());
        assertEquals(DrillGrader.Status.COMPLETED, grader.record(DrillSignal.PLAYER_MACE_SMASH).status());
    }
}
