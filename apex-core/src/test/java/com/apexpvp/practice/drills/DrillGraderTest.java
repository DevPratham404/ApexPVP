package com.apexpvp.practice.drills;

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
    @DisplayName("Duplicate required steps work for WIND_BURST_CHAIN")
    void testWindBurstChainDuplicates() {
        DrillGrader grader = new DrillGrader(DrillRegistry.byId("WIND_BURST_CHAIN"));

        // Mace smash before the two wind hits is out of order.
        assertEquals(DrillGrader.Status.FAILED, grader.record(DrillSignal.PLAYER_MACE_SMASH).status());

        grader.reset();
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_WIND_CHARGE_HIT).status());
        assertEquals(DrillGrader.Status.ADVANCED, grader.record(DrillSignal.PLAYER_WIND_CHARGE_HIT).status());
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
    @DisplayName("Any mace strike satisfies a generic melee hit step")
    void testMaceSatisfiesGenericHit() {
        DrillGrader anchor = new DrillGrader(DrillRegistry.byId("ANCHOR_COMBO"));
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_PLACED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_CHARGED).status());
        assertEquals(DrillGrader.Status.ADVANCED, anchor.record(DrillSignal.PLAYER_ANCHOR_DETONATED).status());
        assertEquals(DrillGrader.Status.COMPLETED, anchor.record(DrillSignal.PLAYER_MACE_SMASH).status());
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
