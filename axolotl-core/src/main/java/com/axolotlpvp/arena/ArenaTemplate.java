package com.axolotlpvp.arena;

import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Immutable blueprint defining an arena's geometry, spawn positions, and interaction rules.
 *
 * <p>The arena supports up to four team spawn points (A/B/C/D), a spectator spawn, and an
 * FFA spawn. Team C and D default to the existing A/B positions for legacy templates so
 * older configuration files keep working without migration.</p>
 */
public class ArenaTemplate {

    public record SpawnPoint(double x, double y, double z, float yaw, float pitch) {
        @NotNull
        public Location toLocation(@NotNull World world, int originX, int originY, int originZ) {
            return new Location(world, originX + x, originY + y, originZ + z, yaw, pitch);
        }
    }

    private final int templateId;
    private final String id;
    private final String displayName;
    private final ArenaBounds relativeBounds;
    private final SpawnPoint relativeSpawnA;
    private final SpawnPoint relativeSpawnB;
    private final SpawnPoint relativeSpawnC;
    private final SpawnPoint relativeSpawnD;
    private final SpawnPoint relativeSpectatorSpawn;
    private final SpawnPoint relativeFfaSpawn;

    private final boolean allowBuild;
    private final boolean allowBlockBreak;
    private final boolean allowHunger;
    private final boolean allowMobs;
    private final boolean naturalRegeneration;
    private final boolean fallDamage;
    private final int minBuildY;
    private final int maxBuildY;
    private final String schematicFile;
    private final int schematicFloorY;

    private final boolean enabled;
    private final boolean regeneration;
    private final boolean teleportToLobby;
    private final List<String> allowedModes;
    private final boolean prebuilt;
    private final String iconMaterial;

    // Per-arena match and safe-zone overrides.
    private final boolean safeZoneEnabled;
    private final int matchDurationSeconds;
    private final int borderShrinkDelaySeconds;
    private final int borderShrinkDurationSeconds;
    private final double borderMinimumRadius;
    private final double borderDamagePerSecond;

    /**
     * Canonical constructor containing every field. All other constructors delegate here
     * so new features only need to be threaded through once.
     */
    public ArenaTemplate(int templateId,
                         @NotNull String id,
                         @NotNull String displayName,
                         @NotNull ArenaBounds relativeBounds,
                         @NotNull SpawnPoint relativeSpawnA,
                         @NotNull SpawnPoint relativeSpawnB,
                         @NotNull SpawnPoint relativeSpawnC,
                         @NotNull SpawnPoint relativeSpawnD,
                         @NotNull SpawnPoint relativeSpectatorSpawn,
                         @NotNull SpawnPoint relativeFfaSpawn,
                         boolean allowBuild,
                         boolean allowBlockBreak,
                         boolean allowHunger,
                         boolean allowMobs,
                         boolean naturalRegeneration,
                         boolean fallDamage,
                         int minBuildY,
                         int maxBuildY,
                         @Nullable String schematicFile,
                         int schematicFloorY,
                         boolean enabled,
                         boolean regeneration,
                         boolean teleportToLobby,
                         @NotNull List<String> allowedModes,
                         boolean prebuilt,
                         @Nullable String iconMaterial,
                         boolean safeZoneEnabled,
                         int matchDurationSeconds,
                         int borderShrinkDelaySeconds,
                         int borderShrinkDurationSeconds,
                         double borderMinimumRadius,
                         double borderDamagePerSecond) {
        this.templateId = templateId;
        this.id = Objects.requireNonNull(id, "id cannot be null").toLowerCase();
        this.displayName = Objects.requireNonNull(displayName, "displayName cannot be null");
        this.relativeBounds = Objects.requireNonNull(relativeBounds, "relativeBounds cannot be null");
        this.relativeSpawnA = Objects.requireNonNull(relativeSpawnA, "relativeSpawnA cannot be null");
        this.relativeSpawnB = Objects.requireNonNull(relativeSpawnB, "relativeSpawnB cannot be null");
        this.relativeSpawnC = Objects.requireNonNull(relativeSpawnC, "relativeSpawnC cannot be null");
        this.relativeSpawnD = Objects.requireNonNull(relativeSpawnD, "relativeSpawnD cannot be null");
        this.relativeSpectatorSpawn = Objects.requireNonNull(relativeSpectatorSpawn, "relativeSpectatorSpawn cannot be null");
        this.relativeFfaSpawn = Objects.requireNonNull(relativeFfaSpawn, "relativeFfaSpawn cannot be null");
        this.allowBuild = allowBuild;
        this.allowBlockBreak = allowBlockBreak;
        this.allowHunger = allowHunger;
        this.allowMobs = allowMobs;
        this.naturalRegeneration = naturalRegeneration;
        this.fallDamage = fallDamage;
        this.minBuildY = minBuildY;
        this.maxBuildY = maxBuildY;
        this.schematicFile = schematicFile;
        this.schematicFloorY = schematicFloorY;
        this.enabled = enabled;
        this.regeneration = regeneration;
        this.teleportToLobby = teleportToLobby;
        this.allowedModes = List.copyOf(allowedModes);
        this.prebuilt = prebuilt;
        this.iconMaterial = iconMaterial;
        this.safeZoneEnabled = safeZoneEnabled;
        this.matchDurationSeconds = matchDurationSeconds;
        this.borderShrinkDelaySeconds = borderShrinkDelaySeconds;
        this.borderShrinkDurationSeconds = borderShrinkDurationSeconds;
        this.borderMinimumRadius = borderMinimumRadius;
        this.borderDamagePerSecond = borderDamagePerSecond;
    }

    public ArenaTemplate(int templateId,
                         @NotNull String id,
                         @NotNull String displayName,
                         @NotNull ArenaBounds relativeBounds,
                         @NotNull SpawnPoint relativeSpawnA,
                         @NotNull SpawnPoint relativeSpawnB,
                         @NotNull SpawnPoint relativeSpectatorSpawn,
                         boolean allowBuild,
                         boolean allowBlockBreak,
                         int minBuildY,
                         int maxBuildY,
                         @Nullable String schematicFile) {
        this(templateId, id, displayName, relativeBounds, relativeSpawnA, relativeSpawnB,
                relativeSpawnA, relativeSpawnB, relativeSpectatorSpawn,
                new SpawnPoint(0, 1, 0, 0, 0),
                allowBuild, allowBlockBreak, true, false, true, true,
                minBuildY, maxBuildY, schematicFile,
                0, true, true, true, List.of(), false, null, true, 600, 180, 60, 6.0, 2.0);
    }

    public ArenaTemplate(int templateId,
                         @NotNull String id,
                         @NotNull String displayName,
                         @NotNull ArenaBounds relativeBounds,
                         @NotNull SpawnPoint relativeSpawnA,
                         @NotNull SpawnPoint relativeSpawnB,
                         @NotNull SpawnPoint relativeSpectatorSpawn,
                         @NotNull SpawnPoint relativeFfaSpawn,
                         boolean allowBuild,
                         boolean allowBlockBreak,
                         int minBuildY,
                         int maxBuildY,
                         @Nullable String schematicFile,
                         boolean enabled,
                         boolean regeneration,
                         boolean teleportToLobby,
                         @NotNull List<String> allowedModes) {
        this(templateId, id, displayName, relativeBounds, relativeSpawnA, relativeSpawnB,
                relativeSpawnA, relativeSpawnB, relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, true, false, true, true,
                minBuildY, maxBuildY, schematicFile,
                0, enabled, regeneration, teleportToLobby, allowedModes, false, null, true, 600, 180, 60, 6.0, 2.0);
    }

    public ArenaTemplate(int templateId,
                         @NotNull String id,
                         @NotNull String displayName,
                         @NotNull ArenaBounds relativeBounds,
                         @NotNull SpawnPoint relativeSpawnA,
                         @NotNull SpawnPoint relativeSpawnB,
                         @NotNull SpawnPoint relativeSpectatorSpawn,
                         @NotNull SpawnPoint relativeFfaSpawn,
                         boolean allowBuild,
                         boolean allowBlockBreak,
                         int minBuildY,
                         int maxBuildY,
                         @Nullable String schematicFile,
                         int schematicFloorY,
                         boolean enabled,
                         boolean regeneration,
                         boolean teleportToLobby,
                         @NotNull List<String> allowedModes) {
        this(templateId, id, displayName, relativeBounds, relativeSpawnA, relativeSpawnB,
                relativeSpawnA, relativeSpawnB, relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, true, false, true, true,
                minBuildY, maxBuildY, schematicFile,
                schematicFloorY, enabled, regeneration, teleportToLobby, allowedModes, false, null, true, 600, 180, 60, 6.0, 2.0);
    }

    public ArenaTemplate(int templateId,
                         @NotNull String id,
                         @NotNull String displayName,
                         @NotNull ArenaBounds relativeBounds,
                         @NotNull SpawnPoint relativeSpawnA,
                         @NotNull SpawnPoint relativeSpawnB,
                         @NotNull SpawnPoint relativeSpectatorSpawn,
                         @NotNull SpawnPoint relativeFfaSpawn,
                         boolean allowBuild,
                         boolean allowBlockBreak,
                         int minBuildY,
                         int maxBuildY,
                         @Nullable String schematicFile,
                         int schematicFloorY,
                         boolean enabled,
                         boolean regeneration,
                         boolean teleportToLobby,
                         @NotNull List<String> allowedModes,
                         boolean prebuilt,
                         @Nullable String iconMaterial) {
        this(templateId, id, displayName, relativeBounds, relativeSpawnA, relativeSpawnB,
                relativeSpawnA, relativeSpawnB, relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, true, false, true, true,
                minBuildY, maxBuildY, schematicFile,
                schematicFloorY, enabled, regeneration, teleportToLobby, allowedModes, prebuilt, iconMaterial,
                true, 600, 180, 60, 6.0, 2.0);
    }

    public int getTemplateId() {
        return templateId;
    }

    @NotNull
    public String getId() {
        return id;
    }

    @NotNull
    public String getDisplayName() {
        return displayName;
    }

    @NotNull
    public ArenaBounds getRelativeBounds() {
        return relativeBounds;
    }

    @NotNull
    public SpawnPoint getRelativeSpawnA() {
        return relativeSpawnA;
    }

    @NotNull
    public SpawnPoint getRelativeSpawnB() {
        return relativeSpawnB;
    }

    @NotNull
    public SpawnPoint getRelativeSpawnC() {
        return relativeSpawnC;
    }

    @NotNull
    public SpawnPoint getRelativeSpawnD() {
        return relativeSpawnD;
    }

    @NotNull
    public SpawnPoint getRelativeSpectatorSpawn() {
        return relativeSpectatorSpawn;
    }

    @NotNull
    public SpawnPoint getRelativeFfaSpawn() {
        return relativeFfaSpawn;
    }

    public boolean isAllowBuild() {
        return allowBuild;
    }

    public boolean isAllowBlockBreak() {
        return allowBlockBreak;
    }

    public boolean isAllowHunger() {
        return allowHunger;
    }

    public boolean isAllowMobs() {
        return allowMobs;
    }

    public boolean isNaturalRegeneration() {
        return naturalRegeneration;
    }

    public boolean isFallDamage() {
        return fallDamage;
    }

    public int getMinBuildY() {
        return minBuildY;
    }

    public int getMaxBuildY() {
        return maxBuildY;
    }

    @Nullable
    public String getSchematicFile() {
        return schematicFile;
    }

    public int getSchematicFloorY() {
        return schematicFloorY;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isRegeneration() {
        return regeneration;
    }

    public boolean isTeleportToLobby() {
        return teleportToLobby;
    }

    @NotNull
    public List<String> getAllowedModes() {
        return allowedModes;
    }

    public boolean isModeAllowed(@NotNull String kitId) {
        if (allowedModes.isEmpty()) return true;
        return allowedModes.contains(kitId.toLowerCase());
    }

    public boolean isPrebuilt() {
        return prebuilt;
    }

    @Nullable
    public String getIconMaterial() {
        return iconMaterial;
    }

    public boolean isSafeZoneEnabled() {
        return safeZoneEnabled;
    }

    public int getMatchDurationSeconds() {
        return matchDurationSeconds;
    }

    public int getBorderShrinkDelaySeconds() {
        return borderShrinkDelaySeconds;
    }

    public int getBorderShrinkDurationSeconds() {
        return borderShrinkDurationSeconds;
    }

    public double getBorderMinimumRadius() {
        return borderMinimumRadius;
    }

    public double getBorderDamagePerSecond() {
        return borderDamagePerSecond;
    }

    @NotNull
    public ArenaTemplate withMatchSettings(boolean newSafeZoneEnabled,
                                           int newMatchDurationSeconds,
                                           int newBorderShrinkDelaySeconds,
                                           int newBorderShrinkDurationSeconds,
                                           double newBorderMinimumRadius,
                                           double newBorderDamagePerSecond) {
        return new ArenaTemplate(templateId, id, displayName, relativeBounds,
                relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD,
                relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, fallDamage,
                minBuildY, maxBuildY, schematicFile, schematicFloorY,
                enabled, regeneration, teleportToLobby, allowedModes, prebuilt, iconMaterial,
                newSafeZoneEnabled, newMatchDurationSeconds, newBorderShrinkDelaySeconds,
                newBorderShrinkDurationSeconds, newBorderMinimumRadius, newBorderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withSafeZoneEnabled(boolean value) {
        return withMatchSettings(value, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withMatchDurationSeconds(int value) {
        return withMatchSettings(safeZoneEnabled, value, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withBorderShrinkDelaySeconds(int value) {
        return withMatchSettings(safeZoneEnabled, matchDurationSeconds, value,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withBorderShrinkDurationSeconds(int value) {
        return withMatchSettings(safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                value, borderMinimumRadius, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withBorderMinimumRadius(double value) {
        return withMatchSettings(safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, value, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withBorderDamagePerSecond(double value) {
        return withMatchSettings(safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, value);
    }

    @NotNull
    public ArenaTemplate withSpawnA(@NotNull SpawnPoint newSpawnA) {
        return copy(newSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withSpawnB(@NotNull SpawnPoint newSpawnB) {
        return copy(relativeSpawnA, newSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withSpawnC(@NotNull SpawnPoint newSpawnC) {
        return copy(relativeSpawnA, relativeSpawnB, newSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withSpawnD(@NotNull SpawnPoint newSpawnD) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, newSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withSpectatorSpawn(@NotNull SpawnPoint newSpec) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, newSpec,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withFfaSpawn(@NotNull SpawnPoint newFfa) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                newFfa, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withRules(boolean newAllowBuild, boolean newAllowBlockBreak,
                                   boolean newAllowHunger, boolean newAllowMobs,
                                   boolean newNaturalRegeneration, boolean newFallDamage) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, newAllowBuild, newAllowBlockBreak, newAllowHunger, newAllowMobs,
                newNaturalRegeneration, newFallDamage, enabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withAllowBuild(boolean value) {
        return withRules(value, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, fallDamage);
    }

    @NotNull
    public ArenaTemplate withAllowBlockBreak(boolean value) {
        return withRules(allowBuild, value, allowHunger, allowMobs, naturalRegeneration, fallDamage);
    }

    @NotNull
    public ArenaTemplate withAllowHunger(boolean value) {
        return withRules(allowBuild, allowBlockBreak, value, allowMobs, naturalRegeneration, fallDamage);
    }

    @NotNull
    public ArenaTemplate withAllowMobs(boolean value) {
        return withRules(allowBuild, allowBlockBreak, allowHunger, value, naturalRegeneration, fallDamage);
    }

    @NotNull
    public ArenaTemplate withNaturalRegeneration(boolean value) {
        return withRules(allowBuild, allowBlockBreak, allowHunger, allowMobs, value, fallDamage);
    }

    @NotNull
    public ArenaTemplate withFallDamage(boolean value) {
        return withRules(allowBuild, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, value);
    }

    @NotNull
    public ArenaTemplate withEnabled(boolean newEnabled) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, newEnabled, regeneration, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withRegeneration(boolean newRegen) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, newRegen, teleportToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withTeleportToLobby(boolean newToLobby) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, newToLobby, allowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withAllowedModes(@NotNull List<String> newAllowedModes) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, newAllowedModes, displayName);
    }

    @NotNull
    public ArenaTemplate withDisplayName(@NotNull String newDisplayName) {
        return copy(relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD, relativeSpectatorSpawn,
                relativeFfaSpawn, allowBuild, allowBlockBreak, allowHunger, allowMobs,
                naturalRegeneration, fallDamage, enabled, regeneration, teleportToLobby, allowedModes, newDisplayName);
    }

    @NotNull
    public ArenaTemplate withPrebuilt(boolean newPrebuilt) {
        return new ArenaTemplate(templateId, id, displayName, relativeBounds,
                relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD,
                relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, fallDamage,
                minBuildY, maxBuildY, schematicFile, schematicFloorY,
                enabled, regeneration, teleportToLobby, allowedModes, newPrebuilt, iconMaterial,
                safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withIconMaterial(@Nullable String newIconMaterial) {
        return new ArenaTemplate(templateId, id, displayName, relativeBounds,
                relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD,
                relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, fallDamage,
                minBuildY, maxBuildY, schematicFile, schematicFloorY,
                enabled, regeneration, teleportToLobby, allowedModes, prebuilt, newIconMaterial,
                safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }

    @NotNull
    public ArenaTemplate withClonedId(@NotNull String newId, @NotNull String newDisplayName, int newTemplateId) {
        return new ArenaTemplate(newTemplateId, newId, newDisplayName, relativeBounds,
                relativeSpawnA, relativeSpawnB, relativeSpawnC, relativeSpawnD,
                relativeSpectatorSpawn, relativeFfaSpawn,
                allowBuild, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, fallDamage,
                minBuildY, maxBuildY, schematicFile, schematicFloorY,
                enabled, regeneration, teleportToLobby, allowedModes, false, iconMaterial,
                safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }

    private ArenaTemplate copy(SpawnPoint a, SpawnPoint b, SpawnPoint c, SpawnPoint d,
                               SpawnPoint spec, SpawnPoint ffa,
                               boolean build, boolean blockBreak, boolean hunger, boolean mobs,
                               boolean regen, boolean fall, boolean en, boolean arenaRegen,
                               boolean toLobby, List<String> modes, String name) {
        return new ArenaTemplate(templateId, id, name, relativeBounds, a, b, c, d, spec, ffa,
                build, blockBreak, hunger, mobs, regen, fall,
                minBuildY, maxBuildY, schematicFile, schematicFloorY,
                en, arenaRegen, toLobby, modes, prebuilt, iconMaterial,
                safeZoneEnabled, matchDurationSeconds, borderShrinkDelaySeconds,
                borderShrinkDurationSeconds, borderMinimumRadius, borderDamagePerSecond);
    }
}
