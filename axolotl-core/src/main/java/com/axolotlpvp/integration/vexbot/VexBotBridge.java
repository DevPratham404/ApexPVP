package com.axolotlpvp.integration.vexbot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.training.bot.BotTierProfile;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reflection bridge to the optional VexBot plugin.
 *
 * <p>VexBot's jar is all-rights-reserved and must not be compiled against or
 * shaded, so every call is resolved lazily through VexBot's own plugin
 * classloader. If VexBot is missing (or an incompatible build is installed)
 * this bridge stays unavailable and practice bots/drills are disabled without
 * affecting the rest of AxolotlPvP.</p>
 *
 * <p>All methods expect to be called from the server thread.</p>
 */
public final class VexBotBridge {

    private static final String VEXBOT_PLUGIN_NAME = "VexBot";
    private static final AtomicLong NAME_SEQUENCE = new AtomicLong();

    private final AxolotlPvPPlugin plugin;
    @Nullable private final Plugin vexBotPlugin;
    private final boolean available;

    /** Bots spawned by AxolotlPvP that still need to be removed on cleanup. */
    private final Set<String> ownedBots = ConcurrentHashMap.newKeySet();
    /** VexBot teams created by AxolotlPvP. */
    private final Set<String> ownedTeams = ConcurrentHashMap.newKeySet();
    /** Manual-mode drill bot name -> isolation team name. */
    private final Map<String, String> manualBotTeams = new ConcurrentHashMap<>();

    // Server handle reflection.
    private Method craftGetServer;
    private Class<?> minecraftServerClass;

    // vexbot.bot.BotManager
    private Method botSpawnMethod;
    private Method botKillMethod;
    private Method lastSpawnFailureMethod;
    private Method resolveTrackedBotMethod;
    private Method setAttackTargetMethod;
    private Method clearAttackTargetMethod;
    private Method forceTargetMethod;

    // vexbot.team.TeamManager + TeamManager$BotTeam
    private Method teamGetOrCreateMethod;
    private Method teamSetBotsMethod;
    private Method teamSetPlayersMethod;
    private Method teamSetTargetsMethod;
    private Method teamDeleteMethod;
    private Method removeBotFromAllTeamsMethod;
    private Method removePlayerFromTeamMethod;
    private Field teamBotLeaveOnDeathField;
    private Field teamAutoTargetField;
    private Field teamTargetPlayersField;
    private Field teamTargetBotsField;

    // vexbot.BotSettings + DifficultyParams + enums
    private Class<?> difficultyEnumClass;
    private Class<?> playStyleEnumClass;
    private Method difficultyForPresetMethod;
    private Method setPlayStyleMethod;
    private Field botDifficultiesField;

    // vexbot.command.ControlCli
    private Field controlManualField;

    // NMS ServerPlayer item/combat helpers used by manual drill bots.
    private Method botStartUsingItemMethod;
    private Method botStopUsingItemMethod;
    private Object mainHandConstant;
    private Object offHandConstant;

    // vexbot.SettingsPersistence
    private Method saveSettingsMethod;

    public VexBotBridge(@NotNull AxolotlPvPPlugin plugin) {
        this.plugin = plugin;
        Plugin found = null;
        try {
            found = Bukkit.getPluginManager().getPlugin(VEXBOT_PLUGIN_NAME);
        } catch (Throwable ignored) {
            // Bukkit not available (unit tests / early boot).
        }
        this.vexBotPlugin = found;

        boolean ok = false;
        if (found != null && found.isEnabled()) {
            try {
                initReflection(found);
                ok = true;
            } catch (Throwable t) {
                plugin.getLogger().warning("VexBot integration could not be initialised (incompatible VexBot build?): " + t);
            }
        }
        this.available = ok;
    }

    private void initReflection(@NotNull Plugin vexBot) throws Exception {
        ClassLoader loader = vexBot.getClass().getClassLoader();
        Class<?> botManager = Class.forName("vexbot.bot.BotManager", false, loader);

        // Resolve the NMS server type from VexBot's own method signature instead
        // of CraftServer#getServer(), whose covariant override on Paper returns
        // DedicatedServer (a subclass) and would fail exact-parameter lookup.
        Class<?> nmsServer = null;
        for (Method candidate : botManager.getMethods()) {
            if (candidate.getName().equals("spawn") && candidate.getParameterCount() == 8) {
                nmsServer = candidate.getParameterTypes()[0];
                this.botSpawnMethod = candidate;
                break;
            }
        }
        if (nmsServer == null) {
            throw new NoSuchMethodException("vexbot.bot.BotManager.spawn(MinecraftServer, String, double, double, double, float, float, String)");
        }

        Object craftServer = Bukkit.getServer();
        Method getServer = null;
        for (Method candidate : craftServer.getClass().getMethods()) {
            if (candidate.getName().equals("getServer") && candidate.getParameterCount() == 0
                    && nmsServer.isAssignableFrom(candidate.getReturnType())) {
                if (getServer == null || getServer.getReturnType().isAssignableFrom(candidate.getReturnType())) {
                    getServer = candidate;
                }
            }
        }
        if (getServer != null) {
            getServer.setAccessible(true);
        }
        if (getServer == null) {
            throw new NoSuchMethodException("CraftServer.getServer() returning " + nmsServer.getName());
        }
        this.craftGetServer = getServer;
        this.minecraftServerClass = nmsServer;

        Class<?> teamManager = Class.forName("vexbot.team.TeamManager", false, loader);
        Class<?> botSettings = Class.forName("vexbot.BotSettings", false, loader);
        Class<?> difficultyParams = Class.forName("vexbot.DifficultyParams", false, loader);
        Class<?> difficultyEnum = Class.forName("vexbot.BotSettings$Difficulty", false, loader);
        Class<?> playStyleEnum = Class.forName("vexbot.BotSettings$PlayStyle", false, loader);
        Class<?> controlCli = Class.forName("vexbot.command.ControlCli", false, loader);
        Class<?> settingsPersistence = Class.forName("vexbot.SettingsPersistence", false, loader);

        this.botKillMethod = botManager.getMethod("kill", nmsServer, String.class);
        this.lastSpawnFailureMethod = botManager.getMethod("lastSpawnFailure");
        this.resolveTrackedBotMethod = botManager.getMethod("resolveTrackedBotPlayer", nmsServer, String.class);
        this.setAttackTargetMethod = botManager.getMethod("setAttackTarget", String.class, String.class);
        this.clearAttackTargetMethod = botManager.getMethod("clearAttackTarget", String.class);
        this.forceTargetMethod = botManager.getMethod("forceTarget", String.class, String.class);

        this.teamGetOrCreateMethod = teamManager.getMethod("getOrCreate", String.class);
        this.teamSetBotsMethod = teamManager.getMethod("setTeamBots", String.class, Collection.class);
        this.teamSetPlayersMethod = teamManager.getMethod("setTeamPlayers", String.class, Collection.class);
        this.teamSetTargetsMethod = teamManager.getMethod("setTargets", String.class, Collection.class);
        this.teamDeleteMethod = teamManager.getMethod("delete", String.class);
        this.removeBotFromAllTeamsMethod = teamManager.getMethod("removeBotFromAllTeams", String.class);
        this.removePlayerFromTeamMethod = teamManager.getMethod("removePlayerFromTeam", String.class, String.class);

        Class<?> botTeam = teamGetOrCreateMethod.getReturnType();
        this.teamBotLeaveOnDeathField = botTeam.getField("botLeaveOnDeath");
        this.teamAutoTargetField = botTeam.getField("autoTarget");
        this.teamTargetPlayersField = botTeam.getField("targetPlayers");
        this.teamTargetBotsField = botTeam.getField("targetBots");

        this.difficultyEnumClass = difficultyEnum;
        this.playStyleEnumClass = playStyleEnum;
        this.difficultyForPresetMethod = difficultyParams.getMethod("forPreset", difficultyEnum);
        this.setPlayStyleMethod = botSettings.getMethod("setPlayStyle", String.class, playStyleEnum);
        this.botDifficultiesField = botSettings.getField("botDifficulties");

        this.controlManualField = controlCli.getDeclaredField("MANUAL");
        this.controlManualField.setAccessible(true);

        Class<?> serverPlayerClass = resolveTrackedBotMethod.getReturnType();
        for (Method candidate : serverPlayerClass.getMethods()) {
            if (candidate.getName().equals("startUsingItem") && candidate.getParameterCount() == 1
                    && candidate.getParameterTypes()[0].isEnum()) {
                this.botStartUsingItemMethod = candidate;
                for (Object constant : candidate.getParameterTypes()[0].getEnumConstants()) {
                    String name = ((Enum<?>) constant).name();
                    if (name.equals("MAIN_HAND")) {
                        this.mainHandConstant = constant;
                    } else if (name.equals("OFF_HAND")) {
                        this.offHandConstant = constant;
                    }
                }
            } else if (candidate.getName().equals("stopUsingItem") && candidate.getParameterCount() == 0) {
                this.botStopUsingItemMethod = candidate;
            }
        }
        if (this.botStartUsingItemMethod == null || this.mainHandConstant == null || this.offHandConstant == null) {
            throw new NoSuchMethodException("ServerPlayer.startUsingItem(InteractionHand)");
        }

        this.saveSettingsMethod = settingsPersistence.getMethod("save", nmsServer);
    }

    public boolean isAvailable() {
        return available && vexBotPlugin != null && vexBotPlugin.isEnabled();
    }

    @Nullable
    public Plugin getVexBotPlugin() {
        return vexBotPlugin;
    }

    // ------------------------------------------------------------------
    // Spawning / removing bots
    // ------------------------------------------------------------------

    /**
     * Spawns a VexBot fake player at {@code spawn} and applies the requested
     * tier/kit settings. The bot joins asynchronously; poll {@link #getBotPlayer(String)}.
     *
     * @return the unique bot name, or {@code null} when spawning was refused
     */
    @Nullable
    public String spawnBot(@NotNull Location spawn,
                           @NotNull String namePrefix,
                           @Nullable BotTierProfile tier,
                           @Nullable String kitId,
                           boolean manual) {
        if (!isAvailable()) {
            return null;
        }
        World world = spawn.getWorld();
        if (world == null) {
            return null;
        }
        String name = nextBotName(namePrefix);
        try {
            Object server = getMinecraftServer();
            String dimensionId = world.getKey().toString();
            Object result = botSpawnMethod.invoke(null, server, name,
                    spawn.getX(), spawn.getY(), spawn.getZ(), spawn.getYaw(), spawn.getPitch(), dimensionId);
            if (!Boolean.TRUE.equals(result)) {
                plugin.getLogger().warning("VexBot refused to spawn practice bot '" + name + "': " + lastSpawnFailure());
                return null;
            }
        } catch (Throwable t) {
            warn("spawn VexBot bot", t);
            return null;
        }

        ownedBots.add(name);
        if (tier != null) {
            applyDifficulty(name, tier);
        }
        if (kitId != null) {
            setPlayStyle(name, playStyleForKit(kitId));
        }
        if (manual) {
            setManual(name, true);
            String teamName = nextTeamName("D");
            if (createManualTeam(teamName, name)) {
                manualBotTeams.put(name, teamName);
            }
        }
        return name;
    }

    /**
     * Resolves the online Bukkit player for a VexBot fake player.
     */
    @Nullable
    public Player getBotPlayer(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            Player byName = Bukkit.getPlayerExact(name);
            if (byName != null && byName.isOnline()) {
                return byName;
            }
        } catch (Throwable ignored) {
        }
        if (!isAvailable()) {
            return null;
        }
        try {
            Object serverPlayer = resolveTrackedBotMethod.invoke(null, getMinecraftServer(), name);
            if (serverPlayer != null) {
                Method getBukkitEntity = serverPlayer.getClass().getMethod("getBukkitEntity");
                Object entity = getBukkitEntity.invoke(serverPlayer);
                if (entity instanceof Player player && player.isOnline()) {
                    return player;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Removes a bot from VexBot, deletes its Axolotl-owned team (if any), and
     * clears per-bot difficulty, play-style and manual-control settings.
     */
    public void despawnBot(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        ownedBots.removeIf(n -> n.equalsIgnoreCase(name));
        String manualTeam = removeIgnoreCase(manualBotTeams, name);
        if (!isAvailable()) {
            if (manualTeam != null) {
                ownedTeams.remove(manualTeam);
            }
            return;
        }
        try {
            botKillMethod.invoke(null, getMinecraftServer(), name);
        } catch (Throwable ignored) {
        }
        if (manualTeam == null) {
            // kill() already removes the bot from all teams; do it again defensively
            // in case the tracked name was released earlier (e.g. VexBot death handling).
            try {
                removeBotFromAllTeamsMethod.invoke(null, name);
            } catch (Throwable ignored) {
            }
        }
        try {
            clearAttackTargetMethod.invoke(null, name);
        } catch (Throwable ignored) {
        }
        setManual(name, false);
        clearPerBotSettings(name);
        if (manualTeam != null) {
            deleteTeam(manualTeam);
        }
    }

    private void clearPerBotSettings(@NotNull String name) {
        try {
            Object watched = botDifficultiesField.get(null);
            if (watched instanceof Map<?, ?> map) {
                map.remove(name);
                map.keySet().removeIf(key -> key instanceof String s && s.equalsIgnoreCase(name));
            }
        } catch (Throwable ignored) {
        }
        try {
            setPlayStyleMethod.invoke(null, name, null);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Combat settings
    // ------------------------------------------------------------------

    public void setAttackTarget(@Nullable String botName, @Nullable String targetName) {
        if (!isAvailable() || botName == null || targetName == null) {
            return;
        }
        try {
            setAttackTargetMethod.invoke(null, botName, targetName);
            forceTargetMethod.invoke(null, botName, targetName);
        } catch (Throwable t) {
            warn("set VexBot attack target", t);
        }
    }

    public void clearAttackTarget(@Nullable String botName) {
        if (!isAvailable() || botName == null) {
            return;
        }
        try {
            clearAttackTargetMethod.invoke(null, botName);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Puts a VexBot under or releases it from VexBot's manual-control mode.
     * While manual, VexBot's SwordPvP AI does not tick the bot, which lets
     * matches hold bots frozen during the countdown and lets drills drive
     * every movement deterministically.
     */
    public void setManualControl(@Nullable String botName, boolean manual) {
        if (!isAvailable() || botName == null || botName.isBlank()) {
            return;
        }
        setManual(botName, manual);
    }

    /** Removes a player from one VexBot team (used when a practice match ends). */
    public void removePlayerFromTeam(@Nullable String teamName, @Nullable String playerName) {
        if (!isAvailable() || teamName == null || teamName.isBlank() || playerName == null || playerName.isBlank()) {
            return;
        }
        try {
            removePlayerFromTeamMethod.invoke(null, teamName, playerName);
        } catch (Throwable t) {
            warn("remove player from VexBot team", t);
        }
    }

    /**
     * Makes a manual drill bot actually use its offhand (for example raise a
     * shield) through the NMS use-item state so blocking is real on the server.
     *
     * @return true when the bot was resolved and the call succeeded
     */
    public boolean setUsingItem(@Nullable String botName, boolean offHand) {
        if (!isAvailable() || botName == null || botName.isBlank()) {
            return false;
        }
        try {
            Object serverPlayer = resolveTrackedBotMethod.invoke(null, getMinecraftServer(), botName);
            if (serverPlayer == null) {
                return false;
            }
            botStartUsingItemMethod.invoke(serverPlayer, offHand ? offHandConstant : mainHandConstant);
            return true;
        } catch (Throwable t) {
            warn("start using item for VexBot bot", t);
            return false;
        }
    }

    /** Stops a manual drill bot from using/blocking with its held item. */
    public void stopUsingItem(@Nullable String botName) {
        if (!isAvailable() || botName == null || botName.isBlank() || botStopUsingItemMethod == null) {
            return;
        }
        try {
            Object serverPlayer = resolveTrackedBotMethod.invoke(null, getMinecraftServer(), botName);
            if (serverPlayer != null) {
                botStopUsingItemMethod.invoke(serverPlayer);
            }
        } catch (Throwable ignored) {
        }
    }

    private void applyDifficulty(@NotNull String botName, @NotNull BotTierProfile tier) {
        try {
            String preset = difficultyPreset(tier);
            Object difficulty = enumConstant(difficultyEnumClass, preset);
            Object params = difficultyForPresetMethod.invoke(null, difficulty);
            Object watched = botDifficultiesField.get(null);
            if (watched instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> typed = (Map<String, Object>) map;
                typed.put(botName, params);
            }
        } catch (Throwable t) {
            warn("apply VexBot difficulty", t);
        }
    }

    private void setPlayStyle(@NotNull String botName, @Nullable String styleName) {
        try {
            Object style = styleName == null ? null : enumConstant(playStyleEnumClass, styleName);
            setPlayStyleMethod.invoke(null, botName, style);
        } catch (Throwable t) {
            warn("apply VexBot play style", t);
        }
    }

    private void setManual(@NotNull String botName, boolean manual) {
        try {
            Object raw = controlManualField.get(null);
            if (raw instanceof Set<?> set) {
                @SuppressWarnings("unchecked")
                Set<String> manualSet = (Set<String>) set;
                String key = botName.toLowerCase(Locale.ROOT);
                if (manual) {
                    manualSet.add(key);
                } else {
                    manualSet.remove(key);
                }
            }
        } catch (Throwable t) {
            warn("toggle VexBot manual control", t);
        }
    }

    // ------------------------------------------------------------------
    // Teams
    // ------------------------------------------------------------------

    /**
     * Creates (or replaces) an Axolotl-owned VexBot team with the given bots,
     * players and specific target names.
     */
    public boolean createFightTeam(@NotNull String teamName,
                                   @NotNull Collection<String> botNames,
                                   @NotNull Collection<String> playerNames,
                                   @NotNull Collection<String> targetNames) {
        if (!isAvailable()) {
            return false;
        }
        try {
            ownedTeams.add(teamName);
            teamSetBotsMethod.invoke(null, teamName, new ArrayList<>(botNames));
            teamSetPlayersMethod.invoke(null, teamName, new ArrayList<>(playerNames));
            teamSetTargetsMethod.invoke(null, teamName, new ArrayList<>(targetNames));
            return true;
        } catch (Throwable t) {
            warn("create VexBot team '" + teamName + "'", t);
            ownedTeams.remove(teamName);
            return false;
        }
    }

    private boolean createManualTeam(@NotNull String teamName, @NotNull String botName) {
        if (!isAvailable()) {
            return false;
        }
        try {
            ownedTeams.add(teamName);
            Object team = teamGetOrCreateMethod.invoke(null, teamName);
            if (team == null) {
                ownedTeams.remove(teamName);
                return false;
            }
            // A manual drill bot must never auto-target, wander, or leave on death.
            teamBotLeaveOnDeathField.setBoolean(team, false);
            teamAutoTargetField.setBoolean(team, false);
            teamTargetPlayersField.setBoolean(team, false);
            teamTargetBotsField.setBoolean(team, false);
            teamSetBotsMethod.invoke(null, teamName, List.of(botName));
            teamSetPlayersMethod.invoke(null, teamName, Collections.emptyList());
            teamSetTargetsMethod.invoke(null, teamName, Collections.emptyList());
            return true;
        } catch (Throwable t) {
            warn("create VexBot drill team '" + teamName + "'", t);
            ownedTeams.remove(teamName);
            return false;
        }
    }

    public void deleteTeam(@Nullable String teamName) {
        if (teamName == null || !ownedTeams.remove(teamName)) {
            return;
        }
        if (!isAvailable()) {
            return;
        }
        try {
            teamDeleteMethod.invoke(null, teamName);
        } catch (Throwable t) {
            warn("delete VexBot team '" + teamName + "'", t);
        }
    }

    public void saveSettings() {
        if (!isAvailable()) {
            return;
        }
        try {
            saveSettingsMethod.invoke(null, getMinecraftServer());
        } catch (Throwable ignored) {
        }
    }

    /** Removes every bot and team created by AxolotlPvP. */
    public void shutdown() {
        for (String bot : new ArrayList<>(ownedBots)) {
            despawnBot(bot);
        }
        for (String team : new ArrayList<>(ownedTeams)) {
            deleteTeam(team);
        }
        manualBotTeams.clear();
        if (isAvailable()) {
            saveSettings();
        }
    }

    // ------------------------------------------------------------------
    // Static helpers (pure, unit-testable)
    // ------------------------------------------------------------------

    /** Maps an Axolotl practice tier to a VexBot difficulty preset name. */
    @NotNull
    public static String difficultyPreset(@NotNull BotTierProfile tier) {
        return switch (tier) {
            case LT5, LT4 -> "EASY";
            case LT3, LT2 -> "MEDIUM";
            case LT1 -> "HARD";
            case HT1 -> "EXPERT";
            case HT2, HT3, HT4, HT5 -> "PERFECT";
        };
    }

    /** Chooses a VexBot play style suited to the practice kit. */
    @NotNull
    public static String playStyleForKit(@Nullable String kitId) {
        String id = kitId == null ? "" : kitId.toLowerCase(Locale.ROOT);
        return switch (id) {
            case "smp" -> "BALANCED";
            default -> "AGGRESSIVE";
        };
    }

    /**
     * Generates a VexBot-valid name ({@code [A-Za-z0-9_]{1,16}}) unique across
     * this server session.
     */
    @NotNull
    public static String nextBotName(@NotNull String prefix) {
        String base = prefix == null ? "" : prefix.replaceAll("[^A-Za-z0-9_]", "");
        if (base.isEmpty()) {
            base = "Axolotl";
        }
        if (base.length() > 6) {
            base = base.substring(0, 6);
        }
        long sequence = NAME_SEQUENCE.incrementAndGet();
        String suffix = Long.toString(System.nanoTime() & 0xFFFFFFFL, 36) + Long.toString(sequence, 36);
        String name = base + suffix;
        return name.length() <= 16 ? name : name.substring(0, 16);
    }

    /** Generates a unique Axolotl-owned team name. */
    @NotNull
    public static String nextTeamName(@NotNull String prefix) {
        long sequence = NAME_SEQUENCE.incrementAndGet();
        String name = prefix + Long.toString(sequence, 36) + Long.toString(System.nanoTime() & 0xFFFFL, 36);
        return name.length() <= 16 ? name : name.substring(0, 16);
    }

    // ------------------------------------------------------------------
    // Reflection helpers
    // ------------------------------------------------------------------

    private Object getMinecraftServer() throws Exception {
        return craftGetServer.invoke(Bukkit.getServer());
    }

    @Nullable
    private String lastSpawnFailure() {
        try {
            Object value = lastSpawnFailureMethod.invoke(null);
            return value == null ? "unknown reason" : value.toString();
        } catch (Throwable ignored) {
            return "unknown reason";
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumConstant(@NotNull Class<?> enumClass, @NotNull String name) {
        return Enum.valueOf((Class<? extends Enum>) enumClass, name);
    }

    @Nullable
    private static <V> V removeIgnoreCase(@NotNull Map<String, V> map, @NotNull String key) {
        for (String existing : new ArrayList<>(map.keySet())) {
            if (existing.equalsIgnoreCase(key)) {
                return map.remove(existing);
            }
        }
        return null;
    }

    private void warn(@NotNull String action, @NotNull Throwable t) {
        plugin.getLogger().warning("VexBot bridge failed to " + action + ": " + t);
    }
}
