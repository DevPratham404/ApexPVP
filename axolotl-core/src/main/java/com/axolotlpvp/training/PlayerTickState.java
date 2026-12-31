package com.axolotlpvp.training;

/**
 * Reusable primitive observation snapshot for one player at one tick.
 *
 * <p>Instances are rotated between ticks and are never retained in unbounded
 * collections, so this does not grow with match length.</p>
 */
final class PlayerTickState {

    // Absolute self position (used to derive relative use-target coordinates).
    double selfX;
    double selfY;
    double selfZ;

    // Opponent kinematics
    double dx;
    double dy;
    double dz;
    double dvx;
    double dvy;
    double dvz;
    double targetYawDelta;
    double targetPitchDelta;
    double selfFallDist;
    double enemyFallDist;
    double selfVx;
    double selfVy;
    double selfVz;
    double selfYaw;
    double selfPitch;

    // Vitals and flags
    double selfHp;
    double enemyHp;
    boolean selfGround;
    boolean enemyGround;
    boolean selfRiptiding;
    boolean enemyRiptiding;
    boolean selfGliding;
    boolean enemyGliding;
    double attackCooldown;
    boolean selfUsingItem;
    boolean enemyUsingItem;
    int selfNoDamageTicks;
    int enemyNoDamageTicks;
    int selfFood;
    double selfSaturation;
    double selfArmorPoints;
    double selfToughness;
    boolean selfBlocking;
    boolean enemyBlocking;
    int selfActiveItemUsedTime;
    int selfActiveItemRemainingTime;
    int selfPearlCooldown;
    int selfGappleCooldown;
    int selfMainItemCooldown;
    int selfEffectMask;
    int enemyEffectMask;
    boolean selfSprinting;
    boolean enemySprinting;
    boolean selfOnFire;
    boolean enemyOnFire;
    boolean selfSneaking;
    int inputForward;
    int inputStrafe;

    // Equipment
    int selfMainItem;
    int enemyMainItem;
    int selfOffhandItem;
    int enemyOffhandItem;

    // Radar
    int nearHazardType;
    double nearHazardDx;
    double nearHazardDy;
    double nearHazardDz;
    boolean lookingAtAnchorOrObsidian;
    boolean selfInCobwebOrLiquid;
    boolean enemyVisible;
    int selfFeetBlock;
    int enemyFeetBlock;

    // Actual rotation change over the tick (label)
    double outDeltaYaw;
    double outDeltaPitch;

    void reset() {
        selfX = 0;
        selfY = 0;
        selfZ = 0;
        dx = 0;
        dy = 0;
        dz = 0;
        dvx = 0;
        dvy = 0;
        dvz = 0;
        targetYawDelta = 0;
        targetPitchDelta = 0;
        selfFallDist = 0;
        enemyFallDist = 0;
        selfVx = 0;
        selfVy = 0;
        selfVz = 0;
        selfYaw = 0;
        selfPitch = 0;
        selfHp = 0;
        enemyHp = 0;
        selfGround = false;
        enemyGround = false;
        selfRiptiding = false;
        enemyRiptiding = false;
        selfGliding = false;
        enemyGliding = false;
        attackCooldown = 0;
        selfUsingItem = false;
        enemyUsingItem = false;
        selfNoDamageTicks = 0;
        enemyNoDamageTicks = 0;
        selfFood = 0;
        selfSaturation = 0;
        selfArmorPoints = 0;
        selfToughness = 0;
        selfBlocking = false;
        enemyBlocking = false;
        selfActiveItemUsedTime = 0;
        selfActiveItemRemainingTime = 0;
        selfPearlCooldown = 0;
        selfGappleCooldown = 0;
        selfMainItemCooldown = 0;
        selfEffectMask = 0;
        enemyEffectMask = 0;
        selfSprinting = false;
        enemySprinting = false;
        selfOnFire = false;
        enemyOnFire = false;
        selfSneaking = false;
        inputForward = 0;
        inputStrafe = 0;
        selfMainItem = 0;
        enemyMainItem = 0;
        selfOffhandItem = 0;
        enemyOffhandItem = 0;
        nearHazardType = 0;
        nearHazardDx = 0;
        nearHazardDy = 0;
        nearHazardDz = 0;
        lookingAtAnchorOrObsidian = false;
        selfInCobwebOrLiquid = false;
        enemyVisible = false;
        selfFeetBlock = 0;
        enemyFeetBlock = 0;
        outDeltaYaw = 0;
        outDeltaPitch = 0;
    }
}
