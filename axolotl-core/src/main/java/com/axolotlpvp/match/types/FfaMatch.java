package com.axolotlpvp.match.types;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.arena.ArenaInstance;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.match.Match;
import com.axolotlpvp.match.MatchParticipant;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Free-For-All (FFA) match where every participant battles independently.
 * Spawns combatants around a radial perimeter facing the center and resolves
 * when only a single surviving player remains.
 */
public class FfaMatch extends Match {

    public FfaMatch(@NotNull AxolotlPvPPlugin plugin,
                    @NotNull ArenaInstance arena,
                    @NotNull Kit kit,
                    @NotNull List<Player> combatants) {
        super(plugin, arena, kit);

        // Every participant receives their own unique team index (0..N-1)
        // to enable mutual combat without triggering same-team friendly fire cancellation.
        for (int i = 0; i < combatants.size(); i++) {
            addParticipant(combatants.get(i), i);
        }
    }

    @Override
    protected Location getSpawnForParticipant(@NotNull MatchParticipant participant) {
        World world = arena.getWorld();
        if (world == null) {
            return new Location(null, 0, 0, 0);
        }

        // Sort combatants deterministically so spawn assignment never depends on
        // hash-map iteration order.
        List<UUID> sortedUuids = participants.keySet().stream().sorted().toList();
        int index = Math.max(0, sortedUuids.indexOf(participant.getUuid()));

        // Prefer the configured Team 1-4 spawns. Admins already place these at
        // hand-verified, safe standing spots around the map, so using them avoids
        // radial spawn points landing inside walls, on pillars, or over void.
        List<Location> teamBases = uniqueTeamSpawnBases();
        if (!teamBases.isEmpty() && index >= 0) {
            int total = sortedUuids.size();
            int baseCount = teamBases.size();
            List<Location> targets = new ArrayList<>(total);
            for (int i = 0; i < total; i++) {
                int baseIndex = i % baseCount;
                int localIndex = i / baseCount;
                int membersInGroup = (total - 1 - baseIndex) / baseCount + 1;
                // Additional players beyond the first share their assigned team base
                // and are placed on nearby validated floor spots.
                List<Location> group = com.axolotlpvp.arena.SafeSpawnFinder.findTeamSpawns(
                        teamBases.get(baseIndex), arena.getBounds(), membersInGroup);
                targets.add(group.get(Math.min(localIndex, group.size() - 1)));
            }
            List<Location> resolved = com.axolotlpvp.arena.SafeSpawnFinder.resolveDistinctSafeSpawns(
                    targets, arena.getBounds());
            if (!resolved.isEmpty()) {
                return resolved.get(Math.min(index, resolved.size() - 1));
            }
        }

        // Fallback: radial perimeter around the configured FFA center for unusual
        // templates whose team spawns are unusable.
        double centerX;
        double centerY;
        double centerZ;

        Location ffaSpawn = arena.getFfaSpawn();
        if (ffaSpawn != null && ffaSpawn.getWorld() != null) {
            centerX = ffaSpawn.getX();
            centerY = ffaSpawn.getY();
            centerZ = ffaSpawn.getZ();
        } else {
            centerX = (arena.getBounds().getMinX() + arena.getBounds().getMaxX()) / 2.0;
            centerY = arena.getOriginY();
            centerZ = (arena.getBounds().getMinZ() + arena.getBounds().getMaxZ()) / 2.0;
        }

        int halfWidth = (arena.getBounds().getMaxX() - arena.getBounds().getMinX()) / 2;
        int halfLength = (arena.getBounds().getMaxZ() - arena.getBounds().getMinZ()) / 2;
        double radius = Math.max(8.0, Math.min(halfWidth, halfLength) * 0.65);

        // Build every radial target deterministically, then resolve each one to a
        // validated, distinct floor spot. Raw radial points can land inside walls,
        // on pillars, over void, or outside irregular map geometry.
        List<Location> targets = new ArrayList<>();
        for (int i = 0; i < sortedUuids.size(); i++) {
            double angle = (2.0 * Math.PI * i) / sortedUuids.size();
            double spawnX = centerX + radius * Math.cos(angle);
            double spawnZ = centerZ + radius * Math.sin(angle);

            // Face towards the center of the arena
            double dx = centerX - spawnX;
            double dz = centerZ - spawnZ;
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            targets.add(new Location(world, spawnX, centerY, spawnZ, yaw, 0.0f));
        }

        List<Location> resolved = com.axolotlpvp.arena.SafeSpawnFinder.resolveDistinctSafeSpawns(
                targets, arena.getBounds());
        if (index >= 0 && index < resolved.size()) {
            return resolved.get(index);
        }
        return resolved.isEmpty() ? new Location(world, centerX, centerY, centerZ) : resolved.get(0);
    }

    /**
     * Returns the configured Team 1-4 spawns with duplicate block columns removed.
     * Templates with only two configured team spawns (C/D fall back to A/B) therefore
     * distribute players across the two real bases and offset extras safely beside them.
     */
    @NotNull
    private List<Location> uniqueTeamSpawnBases() {
        Location[] configured = { arena.getSpawnA(), arena.getSpawnB(), arena.getSpawnC(), arena.getSpawnD() };
        List<Location> bases = new ArrayList<>(configured.length);
        java.util.Set<Long> columns = new java.util.HashSet<>();
        for (Location spawn : configured) {
            if (spawn == null || spawn.getWorld() == null) {
                continue;
            }
            long column = (((long) spawn.getBlockX()) << 32) ^ (spawn.getBlockZ() & 0xffffffffL);
            if (columns.add(column)) {
                bases.add(spawn);
            }
        }
        return bases;
    }

    @Override
    protected void checkWinCondition() {
        List<MatchParticipant> alive = participants.values().stream()
                .filter(MatchParticipant::isAlive)
                .toList();

        if (alive.size() <= 1) {
            if (alive.size() == 1) {
                enterEnding(alive.get(0).getTeamIndex());
            } else {
                enterEnding(-1); // Simultaneous elimination -> Draw
            }
        }
    }

    @Override
    protected void processMatchResults(int winningTeamIndex) {
        if (winningTeamIndex < 0) {
            broadcast("<yellow>The FFA match ended in a draw! No fighters survived.");
            return;
        }

        MatchParticipant winnerPart = participants.values().stream()
                .filter(p -> p.getTeamIndex() == winningTeamIndex)
                .findFirst()
                .orElse(null);

        if (winnerPart == null) return;
        Player winner = Bukkit.getPlayer(winnerPart.getUuid());
        String winnerName = (winner != null) ? winner.getName() : "Unknown";

        broadcast("<gradient:#00FFAA:#00AAFF><bold>FFA VICTORY!</bold></gradient> <gold>" + winnerName + "</gold> is the last player standing!");

        double winReward = plugin.getConfig().getDouble("ffa.win-reward", 50.0);
        boolean economyEnabled = plugin.getConfig().getBoolean("ranked.economy.enabled", true);

        for (MatchParticipant part : participants.values()) {
            boolean isWinner = (part.getTeamIndex() == winningTeamIndex);
            PlayerProfile profile = plugin.getProfileManager().getProfile(part.getUuid());
            if (profile != null) {
                var stats = profile.getOrCreateStats(kit.getId());
                if (isWinner) {
                    stats.incrementWins();
                    profile.incrementStreak();
                    plugin.getProfileManager().checkAndApplyAutoRankup(profile, Bukkit.getPlayer(part.getUuid()));

                    if (economyEnabled && winReward > 0 && plugin.getEconomy() != null) {
                        double reward = winReward * profile.getStreakMultiplier();
                        plugin.getEconomy().depositPlayer(Bukkit.getOfflinePlayer(part.getUuid()), reward);
                        Player p = Bukkit.getPlayer(part.getUuid());
                        if (p != null) {
                            TextUtil.sendPrefixed(p, "<gradient:#FFAA00:#FFFF55><bold>REWARD!</bold></gradient> <gold>+" + String.format("%.2f", reward) + " coins</gold> awarded for FFA victory!");
                        }
                    }
                } else {
                    stats.incrementLosses();
                    profile.resetStreak();
                }
                profile.markDirty();
                plugin.getProfileManager().saveProfile(profile);
            }
        }
    }
}
