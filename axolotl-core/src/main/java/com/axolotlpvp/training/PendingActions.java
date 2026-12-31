package com.axolotlpvp.training;

/**
 * Action flags and placement target accumulated for one player during one server tick.
 */
final class PendingActions {

    long tick = Long.MIN_VALUE;
    boolean activity;
    long activityNanos;

    boolean jump;
    boolean attack;
    boolean useItemOrPlace;
    boolean hit;
    boolean crit;
    double damageDealt;
    double damageTaken;

    boolean hasUseTarget;
    double useTargetX;
    double useTargetY;
    double useTargetZ;
    int useTargetFace;
    int useTargetBlockType;
    int useActionType;

    void reset() {
        activity = false;
        activityNanos = 0;
        jump = false;
        attack = false;
        useItemOrPlace = false;
        hit = false;
        crit = false;
        damageDealt = 0;
        damageTaken = 0;
        hasUseTarget = false;
        useTargetX = 0;
        useTargetY = 0;
        useTargetZ = 0;
        useTargetFace = 0;
        useTargetBlockType = 0;
        useActionType = 0;
    }
}
