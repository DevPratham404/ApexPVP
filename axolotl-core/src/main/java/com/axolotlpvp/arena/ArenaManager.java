package com.axolotlpvp.arena;

import com.axolotlpvp.arena.listener.BlockTrackerListener;
import com.axolotlpvp.arena.scale.ArenaScaleSupervisor;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;

/**
 * Enterprise Multi-Arena Engine managing templates, mathematical grid instances,
 * dynamic auto-scaling, and lifecycle state transitions.
 */
public class ArenaManager {

    private final JavaPlugin plugin;
    private final String arenaWorldName;
    private World arenaWorld;

    private final Map<String, ArenaTemplate> templates = new ConcurrentHashMap<>();
    private final Map<String, List<ArenaInstance>> instances = new ConcurrentHashMap<>();
    private final Set<String> scalingRequests = ConcurrentHashMap.newKeySet();

    /** Built-in practice arena used exclusively by PvP skill drills. */
    public static final String DRILL_TEMPLATE_ID = "practice_drill";
    private static final int DRILL_HALF_SIZE = 24;

    private ArenaScaleSupervisor scaleSupervisor;
    private ArenaTemplate drillTemplate;
    /**
     * Monotonic template-id allocator persisted as {@code next-template-id}.
     * Reusing an old id reuses its world grid cell (X = id * grid-spacing),
     * where a deleted arena can still have leftover platform blocks.
     */
    private java.util.concurrent.atomic.AtomicInteger nextTemplateId =
            new java.util.concurrent.atomic.AtomicInteger(1);
    /** Legacy world files were generated for ids up to the mid-20s; skip those cells. */
    private static final int LEGACY_TEMPLATE_ID_FLOOR = 64;
    private final int baselineY = 64;
    private final int gridSpacing;

    private final File mapsFolder;
    private final File schematicsFolder;

    public ArenaManager(@NotNull JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin cannot be null");
        this.arenaWorldName = plugin.getConfig().getString("arenas.world-name", "axolotl_arenas");
        int configuredSpacing = plugin.getConfig().getInt("arenas.grid-spacing", 1000);
        this.gridSpacing = configuredSpacing > 0 ? configuredSpacing : 1000;
        this.mapsFolder = new File(plugin.getDataFolder(), "maps");
        this.schematicsFolder = new File(plugin.getDataFolder(), "schematics");
    }

    public void initialize() {
        plugin.getLogger().info("Initializing Multi-Arena Engine...");

        // 0. Ensure maps/ and schematics/ directories and default schematics exist
        ensureDefaultDirectoriesAndSchematics();

        // 1. Initialize or Load Void World
        this.arenaWorld = loadOrCreateVoidWorld();

        // 2. Load Arena Templates from arenas.yml
        loadTemplates();
        // Built-in drill arena is registered in memory only; instances are
        // created lazily the first time somebody starts a drill.
        ensureDrillTemplate();

        // 3. Register Block Tracker Listener
        plugin.getServer().getPluginManager().registerEvents(new BlockTrackerListener(this), plugin);

        // 4. Initialize Standby Arena Instances (Instance #0 for each spar arena)
        for (ArenaTemplate template : templates.values()) {
            if (template.getId().equals(DRILL_TEMPLATE_ID)) {
                continue;
            }
            allocateInitialInstance(template);
        }

        // 5. Start Auto-Scale Supervisor
        boolean autoScale = plugin.getConfig().getBoolean("arenas.scaling.auto-scale-enabled", true);
        if (autoScale) {
            int maxPerTemplate = plugin.getConfig().getInt("arenas.scaling.max-instances-per-template", 25);
            long idleTimeout = plugin.getConfig().getLong("arenas.scaling.idle-cleanup-timeout-minutes", 15);
            this.scaleSupervisor = new ArenaScaleSupervisor(plugin, this, maxPerTemplate, idleTimeout);
            this.scaleSupervisor.start();
        }

        plugin.getLogger().info("Multi-Arena Engine successfully loaded " + templates.size() +
                " templates and " + getTotalInstanceCount() + " active instances in " + arenaWorldName + ".");
    }

    private World loadOrCreateVoidWorld() {
        World existing = Bukkit.getWorld(arenaWorldName);
        if (existing != null) {
            configureWorldRules(existing);
            return existing;
        }

        plugin.getLogger().info("Generating dedicated void arena world [" + arenaWorldName + "]...");
        WorldCreator creator = new WorldCreator(arenaWorldName);
        creator.generator(new VoidWorldGenerator());
        creator.environment(World.Environment.NORMAL);

        World world = creator.createWorld();
        if (world == null) {
            throw new IllegalStateException("Failed to create void arena world: " + arenaWorldName);
        }

        configureWorldRules(world);
        return world;
    }

    private void configureWorldRules(@NotNull World world) {
        world.setKeepSpawnInMemory(false);
        world.setAutoSave(false);
        world.setTime(6000); // Eternal noon
        world.setClearWeatherDuration(Integer.MAX_VALUE);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        world.setPVP(true);
    }

    private void ensureDefaultDirectoriesAndSchematics() {
        if (!mapsFolder.exists()) {
            mapsFolder.mkdirs();
        }
        if (!schematicsFolder.exists()) {
            schematicsFolder.mkdirs();
        }

        File readme = new File(mapsFolder, "README.txt");
        if (!readme.exists()) {
            try {
                java.nio.file.Files.writeString(readme.toPath(),
                        "=== AxolotlPvP Maps & Schematics Directory ===\n" +
                        "Upload your custom arena schematics here (.schem or .schematic format)!\n\n" +
                        "How to import a map in-game:\n" +
                        "1. Drop your .schem or .schematic file into this 'maps/' folder (e.g. 'castle.schem').\n" +
                        "2. In-game as OP/admin, run:\n" +
                        "   /arena import castle.schem castle \"Castle Arena\"\n" +
                        "3. The plugin will automatically detect dimensions, register the arena template,\n" +
                        "   save it to arenas.yml, and paste instance #0.\n" +
                        "4. Fine-tune your spawn points:\n" +
                        "   - Stand at player 1 spawn: /arena setspawn castle a\n" +
                        "   - Stand at player 2 spawn: /arena setspawn castle b\n" +
                        "   - Fly to spectator spawn: /arena setspawn castle spec\n" +
                        "5. Your arena will immediately appear in the /duel arena selection menu!\n"
                );
            } catch (Exception ignored) {}
        }

        // Bundled schematics are no longer shipped; custom maps are uploaded by the admin.
    }

    @NotNull
    public File getMapsFolder() {
        return mapsFolder;
    }

    @NotNull
    public File getSchematicsFolder() {
        return schematicsFolder;
    }

    @Nullable
    public File getSchematicFile(@NotNull String fileName) {
        File f1 = new File(mapsFolder, fileName);
        if (f1.exists()) return f1;
        File f2 = new File(schematicsFolder, fileName);
        if (f2.exists()) return f2;
        return null;
    }

    public List<String> getAvailableSchematicFiles() {
        Set<String> files = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        File[] inMaps = mapsFolder.listFiles((dir, name) -> name.endsWith(".schem") || name.endsWith(".schematic"));
        if (inMaps != null) {
            for (File f : inMaps) files.add(f.getName());
        }
        File[] inSchems = schematicsFolder.listFiles((dir, name) -> name.endsWith(".schem") || name.endsWith(".schematic"));
        if (inSchems != null) {
            for (File f : inSchems) files.add(f.getName());
        }
        return new ArrayList<>(files);
    }

    private void loadTemplates() {
        File arenasFile = new File(plugin.getDataFolder(), "arenas.yml");
        if (!arenasFile.exists()) {
            plugin.saveResource("arenas.yml", false);
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(arenasFile);
        ConfigurationSection section = config.getConfigurationSection("templates");
        if (section == null) {
            plugin.getLogger().warning("No arena templates defined in arenas.yml!");
            return;
        }

        // A reload must reflect the file exactly; otherwise deleted templates linger.
        templates.clear();

        // Reserve explicit template ids first so templates saved without a
        // `template-id` (older builds) can be assigned a collision-free id below.
        Set<Integer> reservedIds = new HashSet<>();
        int highestId = 0;
        for (String key : section.getKeys(false)) {
            ConfigurationSection tSec = section.getConfigurationSection(key);
            if (tSec == null) continue;
            int explicitId = tSec.getInt("template-id", 0);
            if (explicitId > 0) {
                reservedIds.add(explicitId);
                highestId = Math.max(highestId, explicitId);
            }
        }

        for (String key : section.getKeys(false)) {
            ConfigurationSection tSec = section.getConfigurationSection(key);
            if (tSec == null) continue;

            try {
                int configuredId = tSec.getInt("template-id", 0);
                int templateId = configuredId;
                // A missing id defaults to 0 and used to make every imported/
                // wizard-created arena share the same grid cell (origin X = 0),
                // which looked like a random prebuilt arena appearing instead.
                if (templateId <= 0 || !reservedIds.remove(templateId)) {
                    templateId = ++highestId;
                }
                boolean idChanged = templateId != configuredId;
                String displayName = tSec.getString("display-name", key);

                // Relative bounds
                int minX = tSec.getInt("bounds.min-x", -30);
                int minY = tSec.getInt("bounds.min-y", 0);
                int minZ = tSec.getInt("bounds.min-z", -30);
                int maxX = tSec.getInt("bounds.max-x", 30);
                int maxY = tSec.getInt("bounds.max-y", 40);
                int maxZ = tSec.getInt("bounds.max-z", 30);
                ArenaBounds relativeBounds = new ArenaBounds(minX, minY, minZ, maxX, maxY, maxZ);

                // Relative Spawns
                ArenaTemplate.SpawnPoint spawnA = readSpawn(tSec.getConfigurationSection("spawns.spawn-a"), -15, 1, 0, -90, 0);
                ArenaTemplate.SpawnPoint spawnB = readSpawn(tSec.getConfigurationSection("spawns.spawn-b"), 15, 1, 0, 90, 0);
                ArenaTemplate.SpawnPoint spawnC = readSpawn(tSec.getConfigurationSection("spawns.spawn-c"), 0, 1, -15, 180, 0);
                ArenaTemplate.SpawnPoint spawnD = readSpawn(tSec.getConfigurationSection("spawns.spawn-d"), 0, 1, 15, 0, 0);
                ArenaTemplate.SpawnPoint specSpawn = readSpawn(tSec.getConfigurationSection("spawns.spectator"), 0, 15, 0, 0, 45);
                ArenaTemplate.SpawnPoint ffaSpawn = readSpawn(tSec.getConfigurationSection("spawns.ffa"), 0, 1, 0, 0, 0);

                boolean allowBuild = tSec.getBoolean("rules.allow-build", true);
                boolean allowBreak = tSec.getBoolean("rules.allow-block-break", true);
                boolean allowHunger = tSec.getBoolean("rules.allow-hunger", true);
                boolean allowMobs = tSec.getBoolean("rules.allow-mobs", false);
                boolean naturalRegen = tSec.getBoolean("rules.natural-regeneration", true);
                boolean fallDamage = tSec.getBoolean("rules.fall-damage", true);
                int minBuildY = tSec.getInt("rules.min-build-y", 64);
                int maxBuildY = tSec.getInt("rules.max-build-y", 84);
                String schematic = tSec.getString("schematic");
                int schematicFloorY = tSec.getInt("schematic-floor-y", 0);

                boolean enabled = tSec.getBoolean("enabled", true);
                boolean regeneration = tSec.getBoolean("regeneration", true);
                boolean teleportToLobby = tSec.getBoolean("teleport-to-lobby", true);
                List<String> allowedModes = tSec.getStringList("allowed-modes");
                boolean isPrebuiltDefault = java.util.Set.of(
                        "colosseum", "temple", "netherforge", "cybervoid", "desertdune", "frostpeak", "sumo"
                ).contains(key.toLowerCase());
                boolean prebuilt = tSec.getBoolean("prebuilt", isPrebuiltDefault);
                String iconMaterial = tSec.getString("icon");

                boolean safeZone = tSec.getBoolean("settings.safe-zone",
                        plugin.getConfig().getBoolean("match.border.enabled", true));
                int matchDuration = tSec.getInt("settings.match-duration-seconds",
                        plugin.getConfig().getInt("match.max-match-duration-seconds", 600));
                int shrinkDelay = tSec.getInt("settings.border-shrink-delay-seconds",
                        plugin.getConfig().getInt("match.border.shrink-delay-seconds", 180));
                int shrinkDuration = tSec.getInt("settings.border-shrink-duration-seconds",
                        plugin.getConfig().getInt("match.border.shrink-duration-seconds", 60));
                double minRadius = tSec.getDouble("settings.border-minimum-radius",
                        plugin.getConfig().getDouble("match.border.minimum-radius", 6.0));
                double borderDamage = tSec.getDouble("settings.border-damage-per-second",
                        plugin.getConfig().getDouble("match.border.damage-per-second", 2.0));

                ArenaTemplate template = new ArenaTemplate(
                        templateId, key, displayName, relativeBounds,
                        spawnA, spawnB, spawnC, spawnD, specSpawn, ffaSpawn,
                        allowBuild, allowBreak, allowHunger, allowMobs, naturalRegen, fallDamage,
                        minBuildY, maxBuildY, schematic, schematicFloorY,
                        enabled, regeneration, teleportToLobby, allowedModes, prebuilt, iconMaterial,
                        safeZone, matchDuration, shrinkDelay, shrinkDuration, minRadius, borderDamage
                );

                templates.put(key.toLowerCase(), template);
                instances.put(key.toLowerCase(), new CopyOnWriteArrayList<>());

                if (idChanged) {
                    // Persist the repaired id so the arena keeps a stable grid cell.
                    saveTemplateToConfig(template);
                    plugin.getLogger().info("Assigned missing template-id " + templateId
                            + " to arena '" + key + "'.");
                }
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to load arena template: " + key, e);
            }
        }

        // Never hand out an id whose grid cell may still contain blocks from an
        // older deleted arena. Persist the counter so deleting an arena can never
        // recycle its cell for a totally different map.
        int maxLoadedId = templates.values().stream()
                .mapToInt(ArenaTemplate::getTemplateId)
                .max().orElse(0);
        int persistedNext = config.getInt("next-template-id", 0);
        int base = persistedNext > 0
                ? Math.max(persistedNext, maxLoadedId + 1)
                : Math.max(LEGACY_TEMPLATE_ID_FLOOR, Math.max(highestId, maxLoadedId) + 1);
        nextTemplateId.set(Math.max(1, base));
        if (persistedNext != nextTemplateId.get()) {
            config.set("next-template-id", nextTemplateId.get());
            try {
                config.save(arenasFile);
            } catch (Exception e) {
                plugin.getLogger().warning("Could not persist next-template-id: " + e.getMessage());
            }
        }
    }

    private ArenaTemplate.SpawnPoint readSpawn(@Nullable ConfigurationSection sec,
                                              double defX, double defY, double defZ,
                                              float defYaw, float defPitch) {
        if (sec == null) {
            return new ArenaTemplate.SpawnPoint(defX, defY, defZ, defYaw, defPitch);
        }
        return new ArenaTemplate.SpawnPoint(
                sec.getDouble("x", defX),
                sec.getDouble("y", defY),
                sec.getDouble("z", defZ),
                (float) sec.getDouble("yaw", defYaw),
                (float) sec.getDouble("pitch", defPitch)
        );
    }

    private void allocateInitialInstance(@NotNull ArenaTemplate template) {
        ArenaInstance instance = new ArenaInstance(template, 0, arenaWorld, baselineY, false, gridSpacing);
        instance.addChunkTickets(plugin);
        buildArenaPlatform(instance);
        instances.get(template.getId()).add(instance);
    }

    @NotNull
    public ArenaInstance allocateDynamicInstance(@NotNull ArenaTemplate template) {
        List<ArenaInstance> list = instances.get(template.getId());
        int nextIndex = computeNextInstanceIndex(list);
        ArenaInstance dynamicInstance = new ArenaInstance(template, nextIndex, arenaWorld, baselineY, true, gridSpacing);
        dynamicInstance.addChunkTickets(plugin);
        buildArenaPlatform(dynamicInstance);
        list.add(dynamicInstance);
        return dynamicInstance;
    }

    /**
     * Allocates a fresh index above every index still present in the list.
     * Using {@code list.size()} would reuse the Z origin of a removed instance and can spawn a
     * second match on top of a live one.
     */
    static int computeNextInstanceIndex(@NotNull List<ArenaInstance> instances) {
        return instances.stream()
                .mapToInt(ArenaInstance::getInstanceIndex)
                .max()
                .orElse(0) + 1;
    }

    /**
     * Registers the built-in practice drill template if it is not present.
     * It is never written to arenas.yml and cannot be selected for real matches
     * (its only allowed mode is the internal drill marker).
     */
    private void ensureDrillTemplate() {
        if (templates.containsKey(DRILL_TEMPLATE_ID)) {
            return;
        }
        if (drillTemplate == null || templates.containsKey(drillTemplate.getId())) {
            int templateId = getNextAvailableTemplateId();
            ArenaBounds bounds = new ArenaBounds(-DRILL_HALF_SIZE, 0, -DRILL_HALF_SIZE,
                    DRILL_HALF_SIZE, 40, DRILL_HALF_SIZE);
            ArenaTemplate.SpawnPoint spawnA = new ArenaTemplate.SpawnPoint(0.5, 1.0, 8.5, 180.0f, 0.0f);
            ArenaTemplate.SpawnPoint spawnB = new ArenaTemplate.SpawnPoint(0.5, 1.0, -8.5, 0.0f, 0.0f);
            ArenaTemplate.SpawnPoint spawnC = new ArenaTemplate.SpawnPoint(-8.5, 1.0, 0.5, -90.0f, 0.0f);
            ArenaTemplate.SpawnPoint spawnD = new ArenaTemplate.SpawnPoint(8.5, 1.0, 0.5, 90.0f, 0.0f);
            ArenaTemplate.SpawnPoint specSpawn = new ArenaTemplate.SpawnPoint(0.5, 22.0, 0.5, 0.0f, 45.0f);
            ArenaTemplate.SpawnPoint ffaSpawn = new ArenaTemplate.SpawnPoint(0.5, 1.0, 0.5, 0.0f, 0.0f);
            drillTemplate = new ArenaTemplate(
                    templateId, DRILL_TEMPLATE_ID, "Practice Drill Arena", bounds,
                    spawnA, spawnB, spawnC, spawnD, specSpawn, ffaSpawn,
                    true, true, false, false, true, false,
                    baselineY, baselineY + 20, null, 0,
                    true, true, false, List.of("__practice_drill__"), true, "MACE",
                    false, 600, 180, 60, 6.0, 2.0
            );
        }
        templates.put(DRILL_TEMPLATE_ID, drillTemplate);
        instances.computeIfAbsent(DRILL_TEMPLATE_ID, k -> new CopyOnWriteArrayList<>());
    }

    /**
     * Returns a free instance of the dedicated drill arena, lazily creating the
     * template pool and building a fresh training platform if needed. Normal
     * spar arenas are never consumed by drills.
     */
    @Nullable
    public ArenaInstance findAvailableDrillArena() {
        ensureDrillTemplate();
        List<ArenaInstance> list = instances.computeIfAbsent(DRILL_TEMPLATE_ID, k -> new CopyOnWriteArrayList<>());
        for (ArenaInstance instance : list) {
            if (instance.getState() == ArenaState.AVAILABLE) {
                return instance;
            }
        }
        int maxPerTemplate = Math.max(1, plugin.getConfig().getInt("arenas.scaling.max-instances-per-template", 25));
        if (list.size() >= maxPerTemplate) {
            return null;
        }
        try {
            return allocateDynamicInstance(drillTemplate);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to create a practice drill arena instance", e);
            return null;
        }
    }

    public void buildArenaPlatform(@NotNull ArenaInstance instance) {
        if (instance.getTemplate().getId().equals(DRILL_TEMPLATE_ID)) {
            generateDrillPlatform(instance);
            instance.getHazardIndex().rebuild();
            return;
        }
        boolean pasted = false;
        String schemName = instance.getTemplate().getSchematicFile();
        File schemFile = schemName != null ? getSchematicFile(schemName) : null;
        boolean hasUsableSchematic = schemFile != null && com.axolotlpvp.integration.worldedit.WorldEditHook.isAvailable();

        if (hasUsableSchematic) {
            int centerX = (instance.getBounds().getMinX() + instance.getBounds().getMaxX()) / 2;
            int centerZ = (instance.getBounds().getMinZ() + instance.getBounds().getMaxZ()) / 2;
            int floorY = instance.getTemplate().getSchematicFloorY();

            // Wipe the whole arena cell first. Without this, leftover blocks from a
            // previous platform build (notably the old bedrock sub-floor) stay in the
            // world and show up directly underneath the freshly imported map.
            clearArenaRegion(instance);

            pasted = com.axolotlpvp.integration.worldedit.WorldEditHook.pasteSchematic(
                    schemFile, instance.getWorld(), centerX, instance.getOriginY(), centerZ, floorY
            );
            if (pasted) {
                plugin.getLogger().info("Successfully pasted schematic [" + schemName + "] for instance " + instance.getInstanceIdentifier());
            } else {
                plugin.getLogger().warning("Failed to paste schematic [" + schemName + "] for instance "
                        + instance.getInstanceIdentifier() + ".");
            }
        }

        if (!pasted) {
            if (!hasUsableSchematic) {
                // No schematic (or WorldEdit unavailable): fall back to the built-in platform.
                generateDefaultPlatform(instance);
            } else if (plugin.getConfig().getBoolean("arenas.schematic.fallback-to-default-platform", false)) {
                plugin.getLogger().warning("Falling back to the built-in platform for "
                        + instance.getInstanceIdentifier() + " (schematic paste failed).");
                generateDefaultPlatform(instance);
            } else {
                // A schematic is configured but could not be pasted. Do NOT build the
                // bedrock platform on top of it — leave the cleared cell empty so the
                // admin can fix the schematic and run /arena rebuild.
                plugin.getLogger().warning("Skipping default platform for " + instance.getInstanceIdentifier()
                        + ": schematic is configured but could not be pasted. "
                        + "Fix the file then run /arena rebuild " + instance.getTemplate().getId() + ".");
            }
        }

        // Rebuild the block-hazard index once the final platform is in place.
        instance.getHazardIndex().rebuild();
    }

    /**
     * Clears the full arena cell (plus a small buffer below and above) to air.
     * Used before pasting an imported schematic so stale platform blocks, including
     * a previously generated bedrock sub-floor, can never remain underneath it.
     */
    private void clearArenaRegion(@NotNull ArenaInstance instance) {
        if (!plugin.getConfig().getBoolean("arenas.default-platform.clear-before-paste", true)) {
            return;
        }
        ArenaBounds b = instance.getBounds();
        int originY = instance.getOriginY();
        int clearMinY = Math.min(b.getMinY(), originY) - 8;
        int clearMaxY = Math.max(b.getMaxY(), originY) + 4;
        boolean cleared = com.axolotlpvp.integration.worldedit.WorldEditHook.clearRegion(
                instance.getWorld(),
                b.getMinX() - 2, clearMinY, b.getMinZ() - 2,
                b.getMaxX() + 2, clearMaxY, b.getMaxZ() + 2
        );
        if (cleared) {
            plugin.getLogger().info("Cleared arena cell " + instance.getInstanceIdentifier()
                    + " before pasting schematic.");
        }
    }

    /**
     * Generates a solid arena combat platform with bedrock subfloor, checkered stone surface,
     * and perimeter glass boundary walls.
     */
    /**
     * Generates a high-aesthetic competitive combat platform with bedrock subfloor,
     * themed floor patterns, recessed glowing light channels, center combat medallion,
     * and architectural corner pylons.
     */
    public void generateDefaultPlatform(@NotNull ArenaInstance instance) {
        World world = instance.getWorld();
        ArenaBounds bounds = instance.getBounds();
        int originY = instance.getOriginY();
        int minX = bounds.getMinX();
        int maxX = bounds.getMaxX();
        int minZ = bounds.getMinZ();
        int maxZ = bounds.getMaxZ();
        int centerX = (minX + maxX) / 2;
        int centerZ = (minZ + maxZ) / 2;

        plugin.getLogger().info("Generating aesthetic platform for arena [" + instance.getInstanceIdentifier() + "] at Y=" + originY + "...");

        String theme = instance.getTemplate().getId().toLowerCase();
        boolean bedrockFoundation = plugin.getConfig()
                .getBoolean("arenas.default-platform.bedrock-foundation", false);

        // Special handling for Sumo ring
        if (theme.contains("sumo")) {
            int radius = Math.min((maxX - minX) / 2, (maxZ - minZ) / 2);
            if (radius > 10) radius = 8;
            int radiusSq = radius * radius;
            int outerBorderSq = (radius - 1) * (radius - 1);

            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    int distSq = (x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ);
                    if (distSq <= radiusSq) {
                        world.getBlockAt(x, originY - 1, z).setType(
                                bedrockFoundation ? Material.BEDROCK : Material.OAK_PLANKS, false);
                        if (distSq >= outerBorderSq) {
                            world.getBlockAt(x, originY, z).setType(Material.OAK_PLANKS, false);
                        } else if (distSq <= 4) {
                            world.getBlockAt(x, originY, z).setType(Material.RED_CONCRETE, false);
                        } else {
                            world.getBlockAt(x, originY, z).setType(((x + z) % 2 == 0) ? Material.WHITE_CONCRETE : Material.RED_CONCRETE, false);
                        }
                        for (int y = originY + 1; y <= originY + 8; y++) {
                            world.getBlockAt(x, y, z).setType(Material.AIR, false);
                        }
                    } else {
                        for (int y = originY - 1; y <= originY + 8; y++) {
                            world.getBlockAt(x, y, z).setType(Material.AIR, false);
                        }
                    }
                }
            }
            return;
        }

        Material edgeMat;
        Material floorMat1;
        Material floorMat2;
        Material lightMat;
        Material glassMat;
        Material centerCore;
        Material pylonBase;
        Material pylonPillar;
        Material pylonTop;

        switch (theme) {
            case "temple" -> {
                edgeMat = Material.SMOOTH_QUARTZ;
                floorMat1 = Material.QUARTZ_BRICKS;
                floorMat2 = Material.SMOOTH_QUARTZ;
                lightMat = Material.SEA_LANTERN;
                glassMat = Material.WHITE_STAINED_GLASS;
                centerCore = Material.CHISELED_QUARTZ_BLOCK;
                pylonBase = Material.CHISELED_QUARTZ_BLOCK;
                pylonPillar = Material.QUARTZ_PILLAR;
                pylonTop = Material.SEA_LANTERN;
            }
            case "netherforge" -> {
                edgeMat = Material.POLISHED_BLACKSTONE;
                floorMat1 = Material.POLISHED_BLACKSTONE_BRICKS;
                floorMat2 = Material.CRACKED_POLISHED_BLACKSTONE_BRICKS;
                lightMat = Material.SHROOMLIGHT;
                glassMat = Material.RED_STAINED_GLASS;
                centerCore = Material.GILDED_BLACKSTONE;
                pylonBase = Material.CHISELED_NETHER_BRICKS;
                pylonPillar = Material.POLISHED_BLACKSTONE_BRICKS;
                pylonTop = Material.SOUL_LANTERN;
            }
            case "cybervoid" -> {
                edgeMat = Material.OBSIDIAN;
                floorMat1 = Material.POLISHED_BLACKSTONE_BRICKS;
                floorMat2 = Material.CRYING_OBSIDIAN;
                lightMat = Material.SEA_LANTERN;
                glassMat = Material.CYAN_STAINED_GLASS;
                centerCore = Material.LODESTONE;
                pylonBase = Material.CHISELED_POLISHED_BLACKSTONE;
                pylonPillar = Material.OBSIDIAN;
                pylonTop = Material.END_ROD;
            }
            case "desertdune" -> {
                edgeMat = Material.CUT_SANDSTONE;
                floorMat1 = Material.SMOOTH_SANDSTONE;
                floorMat2 = Material.ORANGE_TERRACOTTA;
                lightMat = Material.GLOWSTONE;
                glassMat = Material.ORANGE_STAINED_GLASS;
                centerCore = Material.CHISELED_SANDSTONE;
                pylonBase = Material.CUT_SANDSTONE;
                pylonPillar = Material.CHISELED_SANDSTONE;
                pylonTop = Material.LANTERN;
            }
            case "frostpeak" -> {
                edgeMat = Material.BLUE_ICE;
                floorMat1 = Material.PACKED_ICE;
                floorMat2 = Material.SNOW_BLOCK;
                lightMat = Material.SEA_LANTERN;
                glassMat = Material.LIGHT_BLUE_STAINED_GLASS;
                centerCore = Material.BLUE_ICE;
                pylonBase = Material.DARK_PRISMARINE;
                pylonPillar = Material.PACKED_ICE;
                pylonTop = Material.END_ROD;
            }
            default -> { // Colosseum and generic
                edgeMat = Material.STONE_BRICKS;
                floorMat1 = Material.SMOOTH_STONE;
                floorMat2 = Material.POLISHED_ANDESITE;
                lightMat = Material.GLOWSTONE;
                glassMat = Material.TINTED_GLASS;
                centerCore = Material.CHISELED_STONE_BRICKS;
                pylonBase = Material.CHISELED_STONE_BRICKS;
                pylonPillar = Material.STONE_BRICKS;
                pylonTop = Material.LANTERN;
            }
        }

        // Build combat arena
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                // Reinforced foundation to protect against Crystal PvP explosions.
                // When bedrock is disabled via config, a single themed support layer is
                // used instead so the underside of the platform still looks clean.
                if (bedrockFoundation) {
                    world.getBlockAt(x, originY - 1, z).setType(Material.BEDROCK, false);
                    world.getBlockAt(x, originY - 2, z).setType(Material.BEDROCK, false);
                    world.getBlockAt(x, originY - 3, z).setType(Material.BEDROCK, false);
                } else {
                    world.getBlockAt(x, originY - 1, z).setType(edgeMat, false);
                }

                int distEdge = Math.min(Math.min(x - minX, maxX - x), Math.min(z - minZ, maxZ - z));
                int distCenterSq = (x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ);

                boolean isPerimeter = (distEdge == 0);
                boolean isLightChannel = (distEdge == 2);
                boolean isCorner = ((x == minX || x == minX + 1) || (x == maxX || x == maxX - 1)) &&
                                  ((z == minZ || z == minZ + 1) || (z == maxZ || z == maxZ - 1));

                if (isPerimeter) {
                    world.getBlockAt(x, originY, z).setType(edgeMat, false);
                    for (int y = originY + 1; y <= originY + 4; y++) {
                        world.getBlockAt(x, y, z).setType(glassMat, false);
                    }
                    for (int y = originY + 5; y <= originY + 10; y++) {
                        world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                } else if (isLightChannel) {
                    // Recessed glowing light channel covered by theme glass
                    world.getBlockAt(x, originY - 1, z).setType(lightMat, false);
                    world.getBlockAt(x, originY, z).setType(glassMat, false);
                    for (int y = originY + 1; y <= originY + 10; y++) {
                        world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                } else if (distCenterSq == 0) {
                    // Center combat medallion core
                    world.getBlockAt(x, originY, z).setType(centerCore, false);
                    for (int y = originY + 1; y <= originY + 10; y++) {
                        world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                } else if (distCenterSq <= 2) {
                    // Center ring glow
                    world.getBlockAt(x, originY - 1, z).setType(lightMat, false);
                    world.getBlockAt(x, originY, z).setType(glassMat, false);
                    for (int y = originY + 1; y <= originY + 10; y++) {
                        world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                } else if (distCenterSq <= 8) {
                    // Center medallion accent border
                    world.getBlockAt(x, originY, z).setType(edgeMat, false);
                    for (int y = originY + 1; y <= originY + 10; y++) {
                        world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                } else {
                    // Combat floor pattern
                    Material mat = ((x + z) % 2 == 0) ? floorMat1 : floorMat2;
                    world.getBlockAt(x, originY, z).setType(mat, false);
                    for (int y = originY + 1; y <= originY + 10; y++) {
                        world.getBlockAt(x, y, z).setType(Material.AIR, false);
                    }
                }
            }
        }

        // Construct 4 Thematic Corner Pylon Towers
        int[][] corners = new int[][]{
                {minX + 1, minZ + 1},
                {minX + 1, maxZ - 1},
                {maxX - 1, minZ + 1},
                {maxX - 1, maxZ - 1}
        };

        for (int[] corner : corners) {
            int cx = corner[0];
            int cz = corner[1];
            world.getBlockAt(cx, originY + 1, cz).setType(pylonBase, false);
            world.getBlockAt(cx, originY + 2, cz).setType(pylonPillar, false);
            world.getBlockAt(cx, originY + 3, cz).setType(pylonPillar, false);
            world.getBlockAt(cx, originY + 4, cz).setType(lightMat, false);
            world.getBlockAt(cx, originY + 5, cz).setType(pylonTop, false);
        }
    }

    /**
     * Generates the dedicated PvP drill training platform: a wide, completely
     * flat floor with reinforced bedrock support, colour-coded player/bot spawn
     * pads, corner light pylons, and an invisible barrier perimeter so pearls,
     * carts, and retreating bots stay inside the drill cell.
     */
    public void generateDrillPlatform(@NotNull ArenaInstance instance) {
        World world = instance.getWorld();
        ArenaBounds bounds = instance.getBounds();
        int originY = instance.getOriginY();
        int minX = bounds.getMinX();
        int maxX = bounds.getMaxX();
        int minZ = bounds.getMinZ();
        int maxZ = bounds.getMaxZ();
        int centerX = (minX + maxX) / 2;
        int centerZ = (minZ + maxZ) / 2;

        plugin.getLogger().info("Generating practice drill platform for arena ["
                + instance.getInstanceIdentifier() + "] at Y=" + originY + "...");

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                boolean perimeter = x == minX || x == maxX || z == minZ || z == maxZ;
                int dx = x - centerX;
                int dz = z - centerZ;

                // Reinforced sub-floor so no drill explosion can punch through.
                world.getBlockAt(x, originY - 1, z).setType(Material.BEDROCK, false);

                // Flat floor with subtle checkerboard, dark border and spawn pads.
                Material floor;
                if (perimeter) {
                    floor = Material.POLISHED_BLACKSTONE;
                } else if (Math.abs(dx) <= 2 && Math.abs(dz - 8) <= 2) {
                    floor = Material.CYAN_CONCRETE; // player spawn pad
                } else if (Math.abs(dx) <= 2 && Math.abs(dz + 8) <= 2) {
                    floor = Material.RED_CONCRETE; // bot spawn pad
                } else if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                    floor = Material.LODESTONE; // centre focus point
                } else {
                    floor = ((x + z) & 1) == 0 ? Material.SMOOTH_QUARTZ : Material.LIGHT_GRAY_CONCRETE;
                }
                world.getBlockAt(x, originY, z).setType(floor, false);

                // Clear everything above the floor and rebuild an invisible
                // containment box: 20-high perimeter walls plus a ceiling roof,
                // so pearls, carts, and elytra mace flights cannot escape.
                for (int y = originY + 1; y <= originY + 24; y++) {
                    boolean wall = perimeter && y <= originY + 20;
                    boolean roof = y == originY + 24;
                    world.getBlockAt(x, y, z).setType(wall || roof ? Material.BARRIER : Material.AIR, false);
                }
            }
        }

        // Corner light pylons give the flat training floor a clear sense of scale.
        int[][] corners = new int[][]{
                {minX + 2, minZ + 2},
                {minX + 2, maxZ - 2},
                {maxX - 2, minZ + 2},
                {maxX - 2, maxZ - 2}
        };
        for (int[] corner : corners) {
            int cx = corner[0];
            int cz = corner[1];
            world.getBlockAt(cx, originY + 1, cz).setType(Material.CHISELED_QUARTZ_BLOCK, false);
            world.getBlockAt(cx, originY + 2, cz).setType(Material.QUARTZ_PILLAR, false);
            world.getBlockAt(cx, originY + 3, cz).setType(Material.SEA_LANTERN, false);
        }
    }

    public void deallocateDynamicInstance(@NotNull ArenaInstance instance) {
        List<ArenaInstance> list = instances.get(instance.getTemplate().getId());
        if (list != null) {
            list.remove(instance);
            instance.removeChunkTickets(plugin);
        }
    }

    @Nullable
    public ArenaInstance getAvailableInstance(@NotNull ArenaTemplate template) {
        return getAvailableInstance(template.getId());
    }

    @Nullable
    public ArenaInstance getAvailableInstance(@NotNull String templateId) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null || !template.isEnabled()) {
            return null;
        }

        List<ArenaInstance> list = instances.get(templateId.toLowerCase());
        if (list == null) return null;

        for (ArenaInstance instance : list) {
            if (instance.getState() == ArenaState.AVAILABLE) {
                return instance;
            }
        }

        // On-demand instant scaling if permitted by config
        boolean autoScale = plugin.getConfig().getBoolean("arenas.scaling.auto-scale-enabled", true);
        int maxPerTemplate = plugin.getConfig().getInt("arenas.scaling.max-instances-per-template", 25);

        if (autoScale && template != null && list.size() < maxPerTemplate) {
            try {
                ArenaInstance allocated = allocateDynamicInstance(template);
                plugin.getLogger().info("On-demand scaled new ArenaInstance [" + allocated.getInstanceIdentifier() + "] at Z=" + allocated.getOriginZ());
                return allocated;
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "Failed on-demand instance scale for template " + templateId, e);
            }
        }

        // Signal scale supervisor that this template is under pressure
        requestScaling(templateId);
        return null;
    }

    @Nullable
    public ArenaInstance findAvailableInstanceForKit(@NotNull String kitId) {
        List<ArenaTemplate> eligible = eligibleTemplatesForKit(templates.values(), kitId);
        if (eligible.isEmpty()) {
            return null;
        }

        for (ArenaTemplate template : eligible) {
            ArenaInstance instance = getAvailableInstance(template);
            if (instance != null) {
                return instance;
            }
        }
        for (ArenaTemplate template : eligible) {
            requestScaling(template.getId());
        }
        return null;
    }

    /**
     * Returns the templates that can host the given kit in a random order. Randomising here is
     * what gives every arena a chance instead of always picking the first map (Colosseum).
     */
    @NotNull
    static List<ArenaTemplate> eligibleTemplatesForKit(@NotNull Collection<ArenaTemplate> all, @NotNull String kitId) {
        List<ArenaTemplate> eligible = new ArrayList<>();
        for (ArenaTemplate template : all) {
            if (template.getId().equals(DRILL_TEMPLATE_ID)) {
                continue;
            }
            if (template.isEnabled() && template.isModeAllowed(kitId)) {
                eligible.add(template);
            }
        }
        Collections.shuffle(eligible, java.util.concurrent.ThreadLocalRandom.current());
        return eligible;
    }

    @Nullable
    public ArenaInstance findInstanceAt(@NotNull Location location) {
        if (arenaWorld == null || !arenaWorld.equals(location.getWorld())) {
            return null;
        }

        for (List<ArenaInstance> list : instances.values()) {
            for (ArenaInstance instance : list) {
                if (instance.getBounds().contains(location)) {
                    return instance;
                }
            }
        }
        return null;
    }

    public void requestScaling(@NotNull String templateId) {
        scalingRequests.add(templateId.toLowerCase());
    }

    public boolean isScalingRequested(@NotNull String templateId) {
        return scalingRequests.remove(templateId.toLowerCase());
    }

    @Nullable
    public ArenaTemplate getTemplate(@NotNull String id) {
        return templates.get(id.toLowerCase());
    }

    /**
     * Returns every player-selectable arena template. Internal templates such as
     * the built-in practice drill arena are kept out of playable arena pickers and
     * the admin arena editor.
     */
    @NotNull
    public Collection<ArenaTemplate> getAllTemplates() {
        List<ArenaTemplate> visible = new ArrayList<>();
        for (ArenaTemplate template : templates.values()) {
            if (!isInternalTemplateId(template.getId())) {
                visible.add(template);
            }
        }
        return Collections.unmodifiableList(visible);
    }

    /**
     * True for built-in arenas that exist only to back an internal system
     * (the practice drill arena) and must never be shown or edited as playable arenas.
     */
    public static boolean isInternalTemplateId(@Nullable String id) {
        return id != null && DRILL_TEMPLATE_ID.equalsIgnoreCase(id);
    }

    @NotNull
    public List<ArenaInstance> getInstances(@NotNull String templateId) {
        List<ArenaInstance> list = instances.get(templateId.toLowerCase());
        return list != null ? list : Collections.emptyList();
    }

    @Nullable
    public ArenaInstance getInstance(@NotNull String templateId, int index) {
        List<ArenaInstance> list = getInstances(templateId);
        if (list.isEmpty()) return null;
        if (index >= 0 && index < list.size()) {
            return list.get(index);
        }
        return list.get(0);
    }

    public int getTotalInstanceCount() {
        int count = 0;
        for (List<ArenaInstance> list : instances.values()) {
            count += list.size();
        }
        return count;
    }

    public int getAvailableInstanceCount() {
        int count = 0;
        for (List<ArenaInstance> list : instances.values()) {
            for (ArenaInstance instance : list) {
                if (instance.getState() == ArenaState.AVAILABLE) {
                    count++;
                }
            }
        }
        return count;
    }

    @NotNull
    public World getArenaWorld() {
        return arenaWorld;
    }

    public int getNextAvailableTemplateId() {
        int maxLoaded = templates.values().stream()
                .mapToInt(ArenaTemplate::getTemplateId)
                .max().orElse(0);
        while (true) {
            int current = nextTemplateId.get();
            int candidate = Math.max(current, maxLoaded + 1);
            if (nextTemplateId.compareAndSet(current, candidate + 1)) {
                persistNextTemplateId(candidate + 1);
                return candidate;
            }
        }
    }

    private void persistNextTemplateId(int value) {
        File arenasFile = new File(plugin.getDataFolder(), "arenas.yml");
        FileConfiguration config = YamlConfiguration.loadConfiguration(arenasFile);
        config.set("next-template-id", value);
        try {
            config.save(arenasFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Could not persist next-template-id: " + e.getMessage());
        }
    }

    public boolean createTemplate(@NotNull String id, @NotNull String displayName, @NotNull ArenaBounds bounds,
                                  @NotNull ArenaTemplate.SpawnPoint spawnA,
                                  @NotNull ArenaTemplate.SpawnPoint spawnB,
                                  @NotNull ArenaTemplate.SpawnPoint specSpawn) {
        return createTemplate(id, displayName, bounds, spawnA, spawnB, specSpawn, id + ".schem");
    }

    public boolean createTemplate(@NotNull String id, @NotNull String displayName, @NotNull ArenaBounds bounds,
                                  @NotNull ArenaTemplate.SpawnPoint spawnA,
                                  @NotNull ArenaTemplate.SpawnPoint spawnB,
                                  @NotNull ArenaTemplate.SpawnPoint specSpawn,
                                  @Nullable String schematicFileName) {
        return createTemplate(id, displayName, bounds, spawnA, spawnB, spawnA, spawnB, specSpawn,
                true, true, true, false, true, true, schematicFileName);
    }

    /**
     * Full creation entry point used by the in-game arena wizard.
     */
    public boolean createTemplate(@NotNull String id, @NotNull String displayName, @NotNull ArenaBounds bounds,
                                  @NotNull ArenaTemplate.SpawnPoint spawnA,
                                  @NotNull ArenaTemplate.SpawnPoint spawnB,
                                  @NotNull ArenaTemplate.SpawnPoint spawnC,
                                  @NotNull ArenaTemplate.SpawnPoint spawnD,
                                  @NotNull ArenaTemplate.SpawnPoint specSpawn,
                                  boolean allowBuild,
                                  boolean allowBlockBreak,
                                  boolean allowHunger,
                                  boolean allowMobs,
                                  boolean naturalRegeneration,
                                  boolean fallDamage,
                                  @Nullable String schematicFileName) {
        String key = id.toLowerCase();
        if (templates.containsKey(key)) {
            return false;
        }

        int nextId = getNextAvailableTemplateId();
        ArenaTemplate template = new ArenaTemplate(
                nextId, key, displayName, bounds, spawnA, spawnB, spawnC, spawnD, specSpawn,
                new ArenaTemplate.SpawnPoint(0, 1, 0, 0, 0),
                allowBuild, allowBlockBreak, allowHunger, allowMobs, naturalRegeneration, fallDamage,
                baselineY, baselineY + Math.max(1, bounds.getMaxY()), schematicFileName,
                0, true, true, true, List.of(), false, null,
                true, 600, 180, 60, 6.0, 2.0
        );

        templates.put(key, template);
        instances.put(key, new CopyOnWriteArrayList<>());
        allocateInitialInstance(template);
        saveTemplateToConfig(template);
        return true;
    }

    /**
     * Imports a schematic file as a new arena template with sensible default spawns.
     * Returns the created template, or {@code null} if the id already exists or creation failed.
     */
    @Nullable
    public ArenaTemplate importSchematic(@NotNull File file, @NotNull String id, @NotNull String displayName) {
        String key = id.toLowerCase();
        if (templates.containsKey(key)) {
            return null;
        }

        ArenaBounds bounds = com.axolotlpvp.integration.worldedit.WorldEditHook.getSchematicBounds(file);
        if (bounds == null) {
            bounds = new ArenaBounds(-35, 0, -35, 35, 40, 35);
        }

        int halfX = Math.max(5, bounds.getMaxX() * 2 / 3);
        int halfZ = Math.max(5, bounds.getMaxZ() * 2 / 3);
        ArenaTemplate.SpawnPoint spawnA = new ArenaTemplate.SpawnPoint(-halfX, 1.0, 0.5, -90.0f, 0.0f);
        ArenaTemplate.SpawnPoint spawnB = new ArenaTemplate.SpawnPoint(halfX, 1.0, 0.5, 90.0f, 0.0f);
        ArenaTemplate.SpawnPoint spawnC = new ArenaTemplate.SpawnPoint(0.5, 1.0, -halfZ, 180.0f, 0.0f);
        ArenaTemplate.SpawnPoint spawnD = new ArenaTemplate.SpawnPoint(0.5, 1.0, halfZ, 0.0f, 0.0f);
        ArenaTemplate.SpawnPoint spec = new ArenaTemplate.SpawnPoint(0.5, Math.max(10, bounds.getMaxY() / 2.0), 0.5, 0.0f, 45.0f);

        boolean created = createTemplate(id, displayName, bounds,
                spawnA, spawnB, spawnC, spawnD, spec,
                true, true, true, false, true, true, file.getName());
        return created ? getTemplate(key) : null;
    }

    public void propagateTemplateUpdate(@NotNull ArenaTemplate updated) {
        List<ArenaInstance> list = instances.get(updated.getId().toLowerCase());
        if (list != null) {
            for (ArenaInstance inst : list) {
                inst.applyTemplateUpdate(updated);
            }
        }
    }

    public boolean updateSpawnA(@NotNull String templateId, @NotNull ArenaTemplate.SpawnPoint spawnA) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withSpawnA(spawnA);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean updateSpawnB(@NotNull String templateId, @NotNull ArenaTemplate.SpawnPoint spawnB) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withSpawnB(spawnB);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean updateSpawnC(@NotNull String templateId, @NotNull ArenaTemplate.SpawnPoint spawnC) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withSpawnC(spawnC);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean updateSpawnD(@NotNull String templateId, @NotNull ArenaTemplate.SpawnPoint spawnD) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withSpawnD(spawnD);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean updateSpectatorSpawn(@NotNull String templateId, @NotNull ArenaTemplate.SpawnPoint specSpawn) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withSpectatorSpawn(specSpawn);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    /**
     * Converts a world location into arena-relative coordinates, using the live
     * instance origin when the player is inside the arena world and falling back
     * to the nearest grid-spacing coordinates or template's instance-0 origin otherwise.
     */
    @NotNull
    public ArenaTemplate.SpawnPoint toRelativeSpawn(@NotNull ArenaTemplate template,
                                                    @NotNull Location loc) {
        int originX = template.getTemplateId() * gridSpacing;
        int originY = baselineY;
        int originZ = 0;
        if (arenaWorld != null && loc.getWorld() != null && loc.getWorld().equals(arenaWorld)) {
            ArenaInstance inside = findInstanceAt(loc);
            if (inside != null) {
                originX = inside.getOriginX();
                originY = inside.getOriginY();
                originZ = inside.getOriginZ();
            } else {
                originX = (int) Math.round(loc.getX() / (double) gridSpacing) * gridSpacing;
                originZ = (int) Math.round(loc.getZ() / (double) gridSpacing) * gridSpacing;
            }
        }
        return new ArenaTemplate.SpawnPoint(
                loc.getX() - originX, loc.getY() - originY, loc.getZ() - originZ,
                loc.getYaw(), loc.getPitch());
    }

    public boolean setSpawnA(@NotNull String templateId, @NotNull Location loc) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null) return false;
        return updateSpawnA(templateId, toRelativeSpawn(template, loc));
    }

    public boolean setSpawnB(@NotNull String templateId, @NotNull Location loc) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null) return false;
        return updateSpawnB(templateId, toRelativeSpawn(template, loc));
    }

    public boolean setSpawnC(@NotNull String templateId, @NotNull Location loc) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null) return false;
        return updateSpawnC(templateId, toRelativeSpawn(template, loc));
    }

    public boolean setSpawnD(@NotNull String templateId, @NotNull Location loc) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null) return false;
        return updateSpawnD(templateId, toRelativeSpawn(template, loc));
    }

    public boolean setSpectatorSpawn(@NotNull String templateId, @NotNull Location loc) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null) return false;
        return updateSpectatorSpawn(templateId, toRelativeSpawn(template, loc));
    }

    public boolean setFfaSpawn(@NotNull String templateId, @NotNull Location loc) {
        ArenaTemplate template = getTemplate(templateId);
        if (template == null) return false;
        return setFfaSpawn(templateId, toRelativeSpawn(template, loc));
    }

    public void saveTemplateToConfig(@NotNull ArenaTemplate template) {
        File arenasFile = new File(plugin.getDataFolder(), "arenas.yml");
        FileConfiguration config = YamlConfiguration.loadConfiguration(arenasFile);
        String path = "templates." + template.getId();

        config.set(path + ".template-id", template.getTemplateId());
        config.set(path + ".display-name", template.getDisplayName());

        ArenaBounds b = template.getRelativeBounds();
        config.set(path + ".bounds.min-x", b.getMinX());
        config.set(path + ".bounds.min-y", b.getMinY());
        config.set(path + ".bounds.min-z", b.getMinZ());
        config.set(path + ".bounds.max-x", b.getMaxX());
        config.set(path + ".bounds.max-y", b.getMaxY());
        config.set(path + ".bounds.max-z", b.getMaxZ());

        ArenaTemplate.SpawnPoint sa = template.getRelativeSpawnA();
        config.set(path + ".spawns.spawn-a.x", sa.x());
        config.set(path + ".spawns.spawn-a.y", sa.y());
        config.set(path + ".spawns.spawn-a.z", sa.z());
        config.set(path + ".spawns.spawn-a.yaw", sa.yaw());
        config.set(path + ".spawns.spawn-a.pitch", sa.pitch());

        ArenaTemplate.SpawnPoint sb = template.getRelativeSpawnB();
        config.set(path + ".spawns.spawn-b.x", sb.x());
        config.set(path + ".spawns.spawn-b.y", sb.y());
        config.set(path + ".spawns.spawn-b.z", sb.z());
        config.set(path + ".spawns.spawn-b.yaw", sb.yaw());
        config.set(path + ".spawns.spawn-b.pitch", sb.pitch());

        ArenaTemplate.SpawnPoint sc = template.getRelativeSpawnC();
        config.set(path + ".spawns.spawn-c.x", sc.x());
        config.set(path + ".spawns.spawn-c.y", sc.y());
        config.set(path + ".spawns.spawn-c.z", sc.z());
        config.set(path + ".spawns.spawn-c.yaw", sc.yaw());
        config.set(path + ".spawns.spawn-c.pitch", sc.pitch());

        ArenaTemplate.SpawnPoint sd = template.getRelativeSpawnD();
        config.set(path + ".spawns.spawn-d.x", sd.x());
        config.set(path + ".spawns.spawn-d.y", sd.y());
        config.set(path + ".spawns.spawn-d.z", sd.z());
        config.set(path + ".spawns.spawn-d.yaw", sd.yaw());
        config.set(path + ".spawns.spawn-d.pitch", sd.pitch());

        ArenaTemplate.SpawnPoint spec = template.getRelativeSpectatorSpawn();
        config.set(path + ".spawns.spectator.x", spec.x());
        config.set(path + ".spawns.spectator.y", spec.y());
        config.set(path + ".spawns.spectator.z", spec.z());
        config.set(path + ".spawns.spectator.yaw", spec.yaw());
        config.set(path + ".spawns.spectator.pitch", spec.pitch());

        ArenaTemplate.SpawnPoint ffa = template.getRelativeFfaSpawn();
        config.set(path + ".spawns.ffa.x", ffa.x());
        config.set(path + ".spawns.ffa.y", ffa.y());
        config.set(path + ".spawns.ffa.z", ffa.z());
        config.set(path + ".spawns.ffa.yaw", ffa.yaw());
        config.set(path + ".spawns.ffa.pitch", ffa.pitch());

        config.set(path + ".enabled", template.isEnabled());
        config.set(path + ".template-id", template.getTemplateId());
        config.set(path + ".prebuilt", template.isPrebuilt());
        // Setting null removes the key so resetting an icon survives a reload too.
        config.set(path + ".icon", template.getIconMaterial());
        config.set(path + ".regeneration", template.isRegeneration());
        config.set(path + ".teleport-to-lobby", template.isTeleportToLobby());
        config.set(path + ".allowed-modes", template.getAllowedModes());

        config.set(path + ".rules.allow-build", template.isAllowBuild());
        config.set(path + ".rules.allow-block-break", template.isAllowBlockBreak());
        config.set(path + ".rules.allow-hunger", template.isAllowHunger());
        config.set(path + ".rules.allow-mobs", template.isAllowMobs());
        config.set(path + ".rules.natural-regeneration", template.isNaturalRegeneration());
        config.set(path + ".rules.fall-damage", template.isFallDamage());
        config.set(path + ".rules.min-build-y", template.getMinBuildY());
        config.set(path + ".rules.max-build-y", template.getMaxBuildY());
        config.set(path + ".settings.safe-zone", template.isSafeZoneEnabled());
        config.set(path + ".settings.match-duration-seconds", template.getMatchDurationSeconds());
        config.set(path + ".settings.border-shrink-delay-seconds", template.getBorderShrinkDelaySeconds());
        config.set(path + ".settings.border-shrink-duration-seconds", template.getBorderShrinkDurationSeconds());
        config.set(path + ".settings.border-minimum-radius", template.getBorderMinimumRadius());
        config.set(path + ".settings.border-damage-per-second", template.getBorderDamagePerSecond());
        if (template.getSchematicFile() != null) {
            config.set(path + ".schematic", template.getSchematicFile());
        }

        try {
            config.save(arenasFile);
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save arena template " + template.getId() + " to arenas.yml", e);
        }
    }

    public boolean setArenaEnabled(@NotNull String templateId, boolean enabled) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withEnabled(enabled);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean toggleArenaEnabled(@NotNull String templateId) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        boolean next = !existing.isEnabled();
        setArenaEnabled(templateId, next);
        return next;
    }

    public int setPrebuiltArenasEnabled(boolean enabled) {
        int count = 0;
        for (ArenaTemplate template : templates.values()) {
            if (template.isPrebuilt()) {
                setArenaEnabled(template.getId(), enabled);
                count++;
            }
        }
        return count;
    }

    public boolean arePrebuiltArenasEnabled() {
        for (ArenaTemplate template : templates.values()) {
            if (template.isPrebuilt() && template.isEnabled()) {
                return true;
            }
        }
        return false;
    }

    public boolean togglePrebuiltArenas() {
        boolean anyEnabled = arePrebuiltArenasEnabled();
        boolean nextState = !anyEnabled;
        setPrebuiltArenasEnabled(nextState);
        return nextState;
    }

    public boolean setArenaIcon(@NotNull String templateId, @Nullable String iconMaterial) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withIconMaterial(iconMaterial);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean setArenaRegeneration(@NotNull String templateId, boolean regen) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withRegeneration(regen);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean setArenaTeleportToLobby(@NotNull String templateId, boolean toLobby) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withTeleportToLobby(toLobby);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean setArenaAllowedModes(@NotNull String templateId, @NotNull java.util.List<String> modes) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withAllowedModes(modes);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean setFfaSpawn(@NotNull String templateId, @NotNull ArenaTemplate.SpawnPoint ffaSpawn) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = existing.withFfaSpawn(ffaSpawn);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean setArenaAllowBuild(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withAllowBuild(value));
    }

    public boolean setArenaAllowBlockBreak(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withAllowBlockBreak(value));
    }

    public boolean setArenaAllowHunger(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withAllowHunger(value));
    }

    public boolean setArenaAllowMobs(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withAllowMobs(value));
    }

    public boolean setArenaNaturalRegeneration(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withNaturalRegeneration(value));
    }

    public boolean setArenaFallDamage(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withFallDamage(value));
    }

    public boolean setArenaSafeZoneEnabled(@NotNull String templateId, boolean value) {
        return updateArena(templateId, t -> t.withSafeZoneEnabled(value));
    }

    public boolean setArenaMatchDurationSeconds(@NotNull String templateId, int value) {
        return updateArena(templateId, t -> t.withMatchDurationSeconds(value));
    }

    public boolean setArenaBorderShrinkDelaySeconds(@NotNull String templateId, int value) {
        return updateArena(templateId, t -> t.withBorderShrinkDelaySeconds(value));
    }

    public boolean setArenaBorderShrinkDurationSeconds(@NotNull String templateId, int value) {
        return updateArena(templateId, t -> t.withBorderShrinkDurationSeconds(value));
    }

    public boolean setArenaBorderMinimumRadius(@NotNull String templateId, double value) {
        return updateArena(templateId, t -> t.withBorderMinimumRadius(value));
    }

    public boolean setArenaBorderDamagePerSecond(@NotNull String templateId, double value) {
        return updateArena(templateId, t -> t.withBorderDamagePerSecond(value));
    }

    public boolean resetArenaMatchSettings(@NotNull String templateId) {
        return updateArena(templateId, t -> t.withMatchSettings(true, 600, 180, 60, 6.0, 2.0));
    }

    private boolean updateArena(@NotNull String templateId, @NotNull java.util.function.UnaryOperator<ArenaTemplate> mutator) {
        ArenaTemplate existing = templates.get(templateId.toLowerCase());
        if (existing == null) return false;
        ArenaTemplate updated = mutator.apply(existing);
        templates.put(templateId.toLowerCase(), updated);
        saveTemplateToConfig(updated);
        propagateTemplateUpdate(updated);
        return true;
    }

    public boolean cloneArena(@NotNull String sourceId, @NotNull String newId, @NotNull String newDisplayName) {
        ArenaTemplate source = templates.get(sourceId.toLowerCase());
        if (source == null || templates.containsKey(newId.toLowerCase())) return false;
        int nextId = getNextAvailableTemplateId();
        ArenaTemplate cloned = source.withClonedId(newId, newDisplayName, nextId);
        templates.put(newId.toLowerCase(), cloned);
        instances.put(newId.toLowerCase(), new java.util.concurrent.CopyOnWriteArrayList<>());
        saveTemplateToConfig(cloned);
        allocateInitialInstance(cloned);
        return true;
    }

    public boolean deleteArena(@NotNull String templateId) {
        String key = templateId.toLowerCase();
        if (isInternalTemplateId(key)) return false;
        if (!templates.containsKey(key)) return false;
        templates.remove(key);
        java.util.List<ArenaInstance> instList = instances.remove(key);
        if (instList != null) {
            for (ArenaInstance instance : instList) {
                // Wipe the removed arena's cell so deleted junk arenas do not leave
                // ghost platforms or blocks behind in the arena world.
                clearArenaRegion(instance);
                instance.removeChunkTickets(plugin);
            }
            instList.clear();
        }
        File arenasFile = new File(plugin.getDataFolder(), "arenas.yml");
        FileConfiguration config = YamlConfiguration.loadConfiguration(arenasFile);
        config.set("templates." + key, null);
        try {
            config.save(arenasFile);
        } catch (Exception ignored) {}
        return true;
    }

    /**
     * Rebuilds every live instance of the given template (or all templates when
     * {@code templateId} is {@code null}) by re-clearing and re-pasting/regenerating
     * its platform. Useful for removing stale blocks such as an old bedrock sub-floor
     * without restarting the server.
     *
     * @return the number of instances rebuilt.
     */
    public int rebuildArena(@Nullable String templateId) {
        List<ArenaInstance> targets = new ArrayList<>();
        if (templateId == null) {
            for (List<ArenaInstance> list : instances.values()) {
                targets.addAll(list);
            }
        } else {
            List<ArenaInstance> list = instances.get(templateId.toLowerCase());
            if (list != null) {
                targets.addAll(list);
            }
        }
        int rebuilt = 0;
        for (ArenaInstance instance : targets) {
            if (instance.getState() == ArenaState.IN_USE || instance.getState() == ArenaState.REGENERATING) {
                plugin.getLogger().warning("Skipping rebuild of " + instance.getInstanceIdentifier()
                        + " because it is " + instance.getState().getFriendlyName() + ".");
                continue;
            }
            buildArenaPlatform(instance);
            rebuilt++;
        }
        return rebuilt;
    }

    public void reloadTemplates() {
        loadTemplates();
        ensureDrillTemplate();
        // Drop instance pools for templates that no longer exist in arenas.yml.
        instances.entrySet().removeIf(entry -> {
            if (templates.containsKey(entry.getKey())) {
                return false;
            }
            for (ArenaInstance instance : entry.getValue()) {
                instance.removeChunkTickets(plugin);
            }
            return true;
        });
        for (ArenaTemplate template : templates.values()) {
            List<ArenaInstance> list = instances.computeIfAbsent(template.getId(), k -> new CopyOnWriteArrayList<>());
            if (template.getId().equals(DRILL_TEMPLATE_ID)) {
                for (ArenaInstance inst : list) {
                    inst.applyTemplateUpdate(template);
                }
                continue;
            }
            if (list.isEmpty()) {
                allocateInitialInstance(template);
            } else {
                for (ArenaInstance inst : list) {
                    inst.applyTemplateUpdate(template);
                }
            }
        }
        plugin.getLogger().info("Reloaded arena templates. Active templates: " + templates.size());
    }

    public void shutdown() {
        if (scaleSupervisor != null) {
            scaleSupervisor.stop();
        }
        for (List<ArenaInstance> list : instances.values()) {
            for (ArenaInstance instance : list) {
                instance.removeChunkTickets(plugin);
            }
            list.clear();
        }
        templates.clear();
    }
}
