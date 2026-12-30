package com.apexpvp;

import com.apexpvp.arena.ArenaManager;
import com.apexpvp.arena.ArenaWizard;
import com.apexpvp.database.DatabaseManager;
import com.apexpvp.kit.KitManager;
import com.apexpvp.match.MatchManager;
import com.apexpvp.match.SpectatorManager;
import com.apexpvp.match.listener.MatchListener;
import com.apexpvp.profile.ProfileManager;
import com.apexpvp.profile.listener.ProfileListener;
import com.apexpvp.util.TextUtil;
import com.apexpvp.command.ApexBotCommand;
import com.apexpvp.command.ApexCommand;
import com.apexpvp.command.ArenaCommand;
import com.apexpvp.command.BetCommand;
import com.apexpvp.command.DuelCommand;
import com.apexpvp.command.FfaCommand;
import com.apexpvp.command.KitCommand;
import com.apexpvp.command.LeaderboardCommand;
import com.apexpvp.command.TeamCommand;
import com.apexpvp.command.PracticeCommand;
import com.apexpvp.command.QueueCommand;
import com.apexpvp.command.RankedCommand;
import com.apexpvp.command.RankupCommand;
import com.apexpvp.command.StatsCommand;
import com.apexpvp.command.SpecCommand;
import com.apexpvp.duel.DuelManager;
import com.apexpvp.economy.BettingManager;
import com.apexpvp.economy.EscrowManager;
import com.apexpvp.integration.papi.ApexExpansion;
import com.apexpvp.integration.vexbot.VexBotBridge;
import com.apexpvp.integration.proxy.VelocityReporter;
import com.apexpvp.leaderboard.LeaderboardManager;
import com.apexpvp.party.PartyManager;
import com.apexpvp.practice.PracticeManager;
import com.apexpvp.practice.drills.DrillListener;
import com.apexpvp.practice.gui.DrillProgressGui;
import com.apexpvp.queue.QueueManager;
import com.apexpvp.training.DuelDataRecorder;
import com.apexpvp.training.TrainingDataListener;
import com.apexpvp.training.bot.OnnxBotModelManager;
import com.apexpvp.training.bot.SelfPlayManager;
import com.apexpvp.ui.bossbar.LobbyBossBarManager;
import com.apexpvp.ui.gui.KitGUI;
import com.apexpvp.ui.gui.ArmorTrimGUI;
import com.apexpvp.ui.gui.KitEditorGUI;
import com.apexpvp.ui.gui.DuelKitGUI;
import com.apexpvp.ui.gui.DuelArenaGUI;
import com.apexpvp.ui.gui.DuelPreviewGUI;
import com.apexpvp.ui.gui.DuelsMenuGUI;
import com.apexpvp.ui.gui.FfaMenuGUI;
import com.apexpvp.ui.gui.PracticeMenuGUI;
import com.apexpvp.ui.gui.RankedMenuGUI;
import com.apexpvp.ui.gui.admin.AdminEditorGUI;
import com.apexpvp.ui.gui.admin.AdminArenaListGUI;
import com.apexpvp.ui.gui.admin.AdminKitEditorGUI;
import com.apexpvp.ui.gui.admin.AdminKitRulesGUI;
import com.apexpvp.ui.gui.admin.ArenaDetailEditorGUI;
import com.apexpvp.ui.gui.admin.ArenaImportGUI;
import com.apexpvp.ui.gui.PartyGUI;
import com.apexpvp.ui.gui.PartyInviteGUI;
import com.apexpvp.ui.gui.PartyKitSelectGUI;
import com.apexpvp.ui.gui.PartyArenaSelectGUI;
import com.apexpvp.ui.gui.ItemBettingGUI;
import com.apexpvp.ui.gui.LiveMatchesGUI;
import com.apexpvp.ui.gui.SpectateMatchGUI;
import com.apexpvp.ui.gui.SpectateBetGUI;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.SQLException;
import java.util.Objects;
import java.util.logging.Level;

/**
 * ApexPvP Core Plugin targeting Paper 26.3 (Java 21+).
 */
public class ApexPvPPlugin extends JavaPlugin {

    private static ApexPvPPlugin instance;

    private DatabaseManager databaseManager;
    private ProfileManager profileManager;
    private ArenaManager arenaManager;
    private ArenaWizard arenaWizard;
    private KitManager kitManager;
    private MatchManager matchManager;
    private SelfPlayManager selfPlayManager;
    private EscrowManager escrowManager;
    private QueueManager queueManager;
    private DuelManager duelManager;
    private PartyManager partyManager;
    private VelocityReporter velocityReporter;
    private Economy economy;
    private LeaderboardManager leaderboardManager;
    private BettingManager bettingManager;
    private KitGUI kitGUI;
    private KitEditorGUI kitEditorGUI;
    private ArmorTrimGUI armorTrimGUI;
    private DuelKitGUI duelKitGUI;
    private DuelArenaGUI duelArenaGUI;
    private DuelPreviewGUI duelPreviewGUI;
    private DuelsMenuGUI duelsMenuGUI;
    private RankedMenuGUI rankedMenuGUI;
    private PracticeMenuGUI practiceMenuGUI;
    private FfaMenuGUI ffaMenuGUI;
    private AdminEditorGUI adminEditorGUI;
    private AdminArenaListGUI adminArenaListGUI;
    private AdminKitEditorGUI adminKitEditorGUI;
    private AdminKitRulesGUI adminKitRulesGUI;
    private ArenaDetailEditorGUI arenaDetailEditorGUI;
    private ArenaImportGUI arenaImportGUI;
    private PartyGUI partyGUI;
    private PartyInviteGUI partyInviteGUI;
    private PartyKitSelectGUI partyKitSelectGUI;
    private PartyArenaSelectGUI partyArenaSelectGUI;
    private ItemBettingGUI itemBettingGUI;
    private LiveMatchesGUI liveMatchesGUI;
    private SpectateMatchGUI spectateMatchGUI;
    private SpectateBetGUI spectateBetGUI;
    private PracticeManager practiceManager;
    private LobbyBossBarManager lobbyBossBarManager;
    private SpectatorManager spectatorManager;
    private DuelDataRecorder trainingRecorder;
    private OnnxBotModelManager botModelManager;
    private VexBotBridge vexBotBridge;

    private boolean citizensAvailable;
    private boolean faweAvailable;
    private boolean placeholderApiAvailable;

    @Override
    public void onEnable() {
        instance = this;

        // 1. Save default configuration files
        saveDefaultConfig();
        reloadMessages();

        // 2. Initialize Database Layer
        try {
            this.databaseManager = new DatabaseManager(this);
            this.databaseManager.initialize();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "CRITICAL: Failed to initialize ApexPvP database. Disabling plugin...", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // 3. Initialize Profile & Player Data Manager
        this.profileManager = new ProfileManager(this, databaseManager);
        getServer().getPluginManager().registerEvents(new ProfileListener(profileManager), this);

        // 4. Initialize Multi-Arena Engine
        this.arenaManager = new ArenaManager(this);
        this.arenaManager.initialize();
        this.arenaWizard = new ArenaWizard(this);
        getServer().getPluginManager().registerEvents(arenaWizard, this);

        // 5. Initialize Multi-Kit Engine, Kit Selection GUI, and Layout Editor
        this.kitManager = new KitManager(this);
        this.kitManager.initialize();
        this.kitGUI = new KitGUI(this);
        getServer().getPluginManager().registerEvents(kitGUI, this);
        this.kitEditorGUI = new KitEditorGUI(this);
        getServer().getPluginManager().registerEvents(kitEditorGUI, this);
        this.armorTrimGUI = new ArmorTrimGUI(this);
        getServer().getPluginManager().registerEvents(armorTrimGUI, this);
        this.duelKitGUI = new DuelKitGUI(this);
        getServer().getPluginManager().registerEvents(duelKitGUI, this);
        this.duelArenaGUI = new DuelArenaGUI(this);
        getServer().getPluginManager().registerEvents(duelArenaGUI, this);
        this.duelPreviewGUI = new DuelPreviewGUI(this);
        getServer().getPluginManager().registerEvents(duelPreviewGUI, this);
        this.duelsMenuGUI = new DuelsMenuGUI(this);
        getServer().getPluginManager().registerEvents(duelsMenuGUI, this);
        this.rankedMenuGUI = new RankedMenuGUI(this);
        getServer().getPluginManager().registerEvents(rankedMenuGUI, this);
        this.practiceMenuGUI = new PracticeMenuGUI(this);
        getServer().getPluginManager().registerEvents(practiceMenuGUI, this);
        this.ffaMenuGUI = new FfaMenuGUI(this);
        getServer().getPluginManager().registerEvents(ffaMenuGUI, this);
        this.adminEditorGUI = new AdminEditorGUI(this);
        getServer().getPluginManager().registerEvents(adminEditorGUI, this);
        this.adminArenaListGUI = new AdminArenaListGUI(this);
        getServer().getPluginManager().registerEvents(adminArenaListGUI, this);
        this.adminKitEditorGUI = new AdminKitEditorGUI(this);
        getServer().getPluginManager().registerEvents(adminKitEditorGUI, this);
        this.adminKitRulesGUI = new AdminKitRulesGUI(this);
        getServer().getPluginManager().registerEvents(adminKitRulesGUI, this);
        this.arenaDetailEditorGUI = new ArenaDetailEditorGUI(this);
        getServer().getPluginManager().registerEvents(arenaDetailEditorGUI, this);
        this.arenaImportGUI = new ArenaImportGUI(this);
        getServer().getPluginManager().registerEvents(arenaImportGUI, this);
        this.partyGUI = new PartyGUI(this);
        getServer().getPluginManager().registerEvents(partyGUI, this);
        this.partyInviteGUI = new PartyInviteGUI(this);
        getServer().getPluginManager().registerEvents(partyInviteGUI, this);
        this.partyKitSelectGUI = new PartyKitSelectGUI(this);
        getServer().getPluginManager().registerEvents(partyKitSelectGUI, this);
        this.partyArenaSelectGUI = new PartyArenaSelectGUI(this);
        getServer().getPluginManager().registerEvents(partyArenaSelectGUI, this);
        this.itemBettingGUI = new ItemBettingGUI(this);
        getServer().getPluginManager().registerEvents(itemBettingGUI, this);

        // 6. Initialize Lobby BossBar Manager
        this.lobbyBossBarManager = new LobbyBossBarManager(this);
        this.lobbyBossBarManager.start();

        // 7. Initialize Match Lifecycle Engine
        this.matchManager = new MatchManager(this);
        getServer().getPluginManager().registerEvents(new MatchListener(matchManager, this), this);
        this.selfPlayManager = new SelfPlayManager(this);
        getServer().getPluginManager().registerEvents(selfPlayManager, this);
        this.spectatorManager = new SpectatorManager(this);
        getServer().getPluginManager().registerEvents(spectatorManager, this);

        // 7b. Behavior-cloning training data recorder (optional, config-gated)
        this.trainingRecorder = new DuelDataRecorder(this);
        if (trainingRecorder.isEnabled()) {
            getServer().getPluginManager().registerEvents(new TrainingDataListener(trainingRecorder), this);
            trainingRecorder.start();
        }

        // 7c. Behavior-cloning ONNX bot models (optional; legacy bot fallback)
        this.botModelManager = new OnnxBotModelManager(this);
        this.botModelManager.initialize();

        // 8. Initialize Escrow, Queue, Duels, and Party Systems
        this.escrowManager = new EscrowManager(this);
        this.queueManager = new QueueManager(this);
        this.queueManager.start();
        this.duelManager = new DuelManager(this, escrowManager);
        this.partyManager = new PartyManager(this);
        this.leaderboardManager = new LeaderboardManager(this);
        this.bettingManager = new BettingManager(this);

        // 8b. Spectator browser, match detail, and betting GUIs
        this.liveMatchesGUI = new LiveMatchesGUI(this);
        getServer().getPluginManager().registerEvents(liveMatchesGUI, this);
        this.spectateMatchGUI = new SpectateMatchGUI(this);
        getServer().getPluginManager().registerEvents(spectateMatchGUI, this);
        this.spectateBetGUI = new SpectateBetGUI(this);
        getServer().getPluginManager().registerEvents(spectateBetGUI, this);

        // 8c. Standalone /practice hub, bot fights, and drill engine
        this.vexBotBridge = new VexBotBridge(this);
        this.practiceManager = new PracticeManager(this);
        getServer().getPluginManager().registerEvents(practiceManager.getGui(), this);
        getServer().getPluginManager().registerEvents(practiceManager.getProgressGui(), this);
        getServer().getPluginManager().registerEvents(new DrillListener(this), this);

        // 9. Register Commands
        registerCommands();

        // 10. Velocity Proxy Heartbeat Bridge
        if (getConfig().getBoolean("proxy.velocity-support", false)) {
            this.velocityReporter = new VelocityReporter(this);
            this.velocityReporter.start();
            getLogger().info("Started Velocity proxy capacity reporting on channel " + VelocityReporter.CHANNEL);
        }

        // 11. Inspect External Integrations (Strict Citizens Requirement)
        verifyDependencies();

        getLogger().info("=================================================");
        getLogger().info(" ApexPvP Core v" + getPluginMeta().getVersion() + " initialized successfully!");
        getLogger().info(" Storage: " + databaseManager.getDatabaseType().getFriendlyName());
        getLogger().info(" Arenas: " + arenaManager.getTotalInstanceCount() + " instances across " + arenaManager.getAllTemplates().size() + " templates");
        getLogger().info(" Kits: " + kitManager.getAllKits().size() + " loaded kits");
        getLogger().info(" Citizens: " + (citizensAvailable ? "ENABLED" : "MISSING (legacy bots)"));
        getLogger().info(" VexBot: " + (isVexBotAvailable() ? "ENABLED" : "MISSING (Required for Practice)"));
        getLogger().info(" Vault: " + (economy != null ? "HOOKED" : "DISABLED"));
        getLogger().info(" FAWE: " + (faweAvailable ? "HOOKED" : "DISABLED"));
        getLogger().info(" PlaceholderAPI: " + (placeholderApiAvailable ? "HOOKED" : "DISABLED"));
        getLogger().info("=================================================");
    }

    @Override
    public void onDisable() {
        getLogger().info("Initiating ApexPvP graceful shutdown...");

        // 0. Stop Lobby BossBar Manager
        if (lobbyBossBarManager != null) {
            lobbyBossBarManager.stop();
        }

        // 1. Stop Velocity reporter
        if (velocityReporter != null) {
            velocityReporter.stop();
        }

        // 2. Stop Queue ticker
        if (queueManager != null) {
            queueManager.stop();
        }

        // 3. Abort all active matches and restore player inventories
        if (trainingRecorder != null) {
            trainingRecorder.shutdown();
        }
        if (spectatorManager != null) {
            spectatorManager.leaveAllSessions();
        }
        if (selfPlayManager != null) {
            selfPlayManager.shutdown();
        }
        if (practiceManager != null) {
            practiceManager.shutdown();
        }
        if (matchManager != null) {
            matchManager.shutdown();
        }
        if (vexBotBridge != null) {
            vexBotBridge.shutdown();
        }
        if (botModelManager != null) {
            botModelManager.shutdown();
        }

        // 4. Refund active escrows and spectator bets
        if (bettingManager != null) {
            bettingManager.shutdown();
        }
        if (escrowManager != null) {
            escrowManager.shutdown();
        }

        // 5. Cancel team auto-dissolve timers
        if (partyManager != null) {
            partyManager.shutdown();
        }

        // 5. Flush all pending dirty player profiles synchronously
        if (profileManager != null) {
            profileManager.saveAllSync();
        }

        // 6. Teardown Arena Engine and clean chunk tickets
        if (arenaManager != null) {
            arenaManager.shutdown();
        }

        // 7. Terminate Database Pool & Virtual Threads
        if (databaseManager != null) {
            databaseManager.shutdown();
        }

        getLogger().info("ApexPvP Core successfully disabled.");
        instance = null;
    }

    private void verifyDependencies() {
        // Vault Economy
        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
            if (rsp != null) {
                this.economy = rsp.getProvider();
                getLogger().info("Hooked into Vault Economy (" + economy.getName() + ").");
            }
        }

        // Citizens 2 (legacy practice/self-play bots)
        this.citizensAvailable = getServer().getPluginManager().isPluginEnabled("Citizens");
        if (!citizensAvailable) {
            getLogger().warning("Citizens 2 is not detected! Legacy practice/self-play bots will remain locked until Citizens is installed.");
        }

        // VexBot (practice bot fights and PvP skill drills)
        if (isVexBotAvailable()) {
            getLogger().info("VexBot integration enabled for practice bot fights and drills.");
        } else {
            getLogger().warning("VexBot is not detected! Practice bot fights and drills will remain locked until VexBot is installed.");
        }

        // FAWE
        this.faweAvailable = getServer().getPluginManager().isPluginEnabled("FastAsyncWorldEdit");

        // PlaceholderAPI
        this.placeholderApiAvailable = getServer().getPluginManager().isPluginEnabled("PlaceholderAPI");
        if (placeholderApiAvailable) {
            new ApexExpansion(this).register();
            getLogger().info("Registered ApexPvP PlaceholderAPI expansion.");
        }
    }

    private void registerCommands() {
        if (getCommand("apex") != null) {
            ApexCommand apexCmd = new ApexCommand(this);
            getCommand("apex").setExecutor(apexCmd);
            getCommand("apex").setTabCompleter(apexCmd);
        }
        if (getCommand("duel") != null) {
            DuelCommand duelCmd = new DuelCommand(this);
            getCommand("duel").setExecutor(duelCmd);
            getCommand("duel").setTabCompleter(duelCmd);
        }
        RankedCommand rankedCmd = new RankedCommand(this);
        if (getCommand("ranked") != null) {
            getCommand("ranked").setExecutor(rankedCmd);
            getCommand("ranked").setTabCompleter(rankedCmd);
        }
        if (getCommand("queue") != null) {
            getCommand("queue").setExecutor(rankedCmd);
            getCommand("queue").setTabCompleter(rankedCmd);
        }
        if (getCommand("leavequeue") != null) {
            getCommand("leavequeue").setExecutor(rankedCmd);
            getCommand("leavequeue").setTabCompleter(rankedCmd);
        }
        TeamCommand teamCmd = new TeamCommand(this);
        if (getCommand("team") != null) {
            getCommand("team").setExecutor(teamCmd);
            getCommand("team").setTabCompleter(teamCmd);
        }
        if (getCommand("practice") != null) {
            PracticeCommand practiceCmd = new PracticeCommand(this);
            getCommand("practice").setExecutor(practiceCmd);
            getCommand("practice").setTabCompleter(practiceCmd);
        }
        if (getCommand("rankup") != null) {
            RankupCommand rankupCmd = new RankupCommand(this);
            getCommand("rankup").setExecutor(rankupCmd);
            getCommand("rankup").setTabCompleter(rankupCmd);
        }
        if (getCommand("stats") != null) {
            StatsCommand statsCmd = new StatsCommand(this);
            getCommand("stats").setExecutor(statsCmd);
            getCommand("stats").setTabCompleter(statsCmd);
        }
        if (getCommand("top") != null) {
            LeaderboardCommand topCmd = new LeaderboardCommand(this);
            getCommand("top").setExecutor(topCmd);
            getCommand("top").setTabCompleter(topCmd);
        }
        if (getCommand("bet") != null) {
            BetCommand betCmd = new BetCommand(this);
            getCommand("bet").setExecutor(betCmd);
            getCommand("bet").setTabCompleter(betCmd);
        }
        if (getCommand("spec") != null) {
            SpecCommand specCmd = new SpecCommand(this);
            getCommand("spec").setExecutor(specCmd);
            getCommand("spec").setTabCompleter(specCmd);
        }
        if (getCommand("kits") != null) {
            KitCommand kitCmd = new KitCommand(this, kitGUI);
            getCommand("kits").setExecutor(kitCmd);
            getCommand("kits").setTabCompleter(kitCmd);
        }
        if (getCommand("kiteditor") != null) {
            KitCommand kitCmd = new KitCommand(this, kitGUI);
            getCommand("kiteditor").setExecutor(kitCmd);
            getCommand("kiteditor").setTabCompleter(kitCmd);
        }
        if (getCommand("arena") != null) {
            ArenaCommand arenaCmd = new ArenaCommand(this);
            getCommand("arena").setExecutor(arenaCmd);
            getCommand("arena").setTabCompleter(arenaCmd);
        }
        if (getCommand("ffa") != null) {
            FfaCommand ffaCmd = new FfaCommand(this);
            getCommand("ffa").setExecutor(ffaCmd);
            getCommand("ffa").setTabCompleter(ffaCmd);
        }
        if (getCommand("apexbot") != null) {
            ApexBotCommand botCmd = new ApexBotCommand(this);
            getCommand("apexbot").setExecutor(botCmd);
            getCommand("apexbot").setTabCompleter(botCmd);
        }
    }

    @NotNull
    public static ApexPvPPlugin getInstance() {
        return instance;
    }

    /**
     * Reloads every runtime-editable resource in a safe order:
     * config, message prefix, kits, arena templates, queue tuning, and caches.
     * Database pools are intentionally left alone.
     */
    public void reloadAllConfigs() {
        reloadConfig();
        reloadMessages();

        if (kitManager != null) {
            kitManager.reload();
        }
        if (arenaManager != null) {
            arenaManager.reloadTemplates();
        }
        if (queueManager != null) {
            queueManager.reloadConfig();
        }
        if (leaderboardManager != null) {
            leaderboardManager.invalidateCache();
        }
    }

    /**
     * Re-reads {@code messages.yml} and applies the MiniMessage prefix.
     */
    public void reloadMessages() {
        java.io.File messagesFile = new java.io.File(getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            saveResource("messages.yml", false);
        }

        org.bukkit.configuration.file.FileConfiguration messages =
                org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(messagesFile);
        String prefix = messages.getString("prefix");
        if (prefix == null || prefix.isBlank()) {
            prefix = getConfig().getString("prefix");
        }
        if (prefix != null && !prefix.isBlank()) {
            TextUtil.setPrefix(prefix);
        }
    }

    @NotNull
    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    @NotNull
    public ProfileManager getProfileManager() {
        return profileManager;
    }

    @NotNull
    public ArenaManager getArenaManager() {
        return arenaManager;
    }

    @NotNull
    public ArenaWizard getArenaWizard() {
        return arenaWizard;
    }

    @NotNull
    public KitManager getKitManager() {
        return kitManager;
    }

    @NotNull
    public MatchManager getMatchManager() {
        return matchManager;
    }

    @NotNull
    public SelfPlayManager getSelfPlayManager() {
        return selfPlayManager;
    }

    @NotNull
    public DuelDataRecorder getTrainingRecorder() {
        return trainingRecorder;
    }

    @Nullable
    public OnnxBotModelManager getBotModelManager() {
        return botModelManager;
    }

    @NotNull
    public EscrowManager getEscrowManager() {
        return escrowManager;
    }

    @NotNull
    public QueueManager getQueueManager() {
        return queueManager;
    }

    @NotNull
    public DuelManager getDuelManager() {
        return duelManager;
    }

    @NotNull
    public PartyManager getPartyManager() {
        return partyManager;
    }

    @Nullable
    public VelocityReporter getVelocityReporter() {
        return velocityReporter;
    }

    @Nullable
    public Economy getEconomy() {
        return economy;
    }

    public boolean isCitizensAvailable() {
        return citizensAvailable;
    }

    @Nullable
    public VexBotBridge getVexBotBridge() {
        return vexBotBridge;
    }

    public boolean isVexBotAvailable() {
        return vexBotBridge != null && vexBotBridge.isAvailable();
    }

    public boolean isFaweAvailable() {
        return faweAvailable;
    }

    public boolean isPlaceholderApiAvailable() {
        return placeholderApiAvailable;
    }

    @Nullable
    public LeaderboardManager getLeaderboardManager() {
        return leaderboardManager;
    }

    @Nullable
    public BettingManager getBettingManager() {
        return bettingManager;
    }

    @Nullable
    public SpectatorManager getSpectatorManager() {
        return spectatorManager;
    }

    @NotNull
    public LiveMatchesGUI getLiveMatchesGUI() {
        return liveMatchesGUI;
    }

    @NotNull
    public SpectateMatchGUI getSpectateMatchGUI() {
        return spectateMatchGUI;
    }

    @NotNull
    public SpectateBetGUI getSpectateBetGUI() {
        return spectateBetGUI;
    }

    @NotNull
    public KitGUI getKitGUI() {
        return kitGUI;
    }

    @NotNull
    public KitEditorGUI getKitEditorGUI() {
        return kitEditorGUI;
    }

    @NotNull
    public ArmorTrimGUI getArmorTrimGUI() {
        return armorTrimGUI;
    }

    @NotNull
    public DuelKitGUI getDuelKitGUI() {
        return duelKitGUI;
    }

    @NotNull
    public DuelArenaGUI getDuelArenaGUI() {
        return duelArenaGUI;
    }

    @NotNull
    public DuelPreviewGUI getDuelPreviewGUI() {
        return duelPreviewGUI;
    }

    @NotNull
    public DuelsMenuGUI getDuelsMenuGUI() {
        return duelsMenuGUI;
    }

    @NotNull
    public RankedMenuGUI getRankedMenuGUI() {
        return rankedMenuGUI;
    }

    @NotNull
    public PracticeMenuGUI getPracticeMenuGUI() {
        return practiceMenuGUI;
    }

    @NotNull
    public PracticeManager getPracticeManager() {
        return practiceManager;
    }

    @NotNull
    public FfaMenuGUI getFfaMenuGUI() {
        return ffaMenuGUI;
    }

    @NotNull
    public LobbyBossBarManager getLobbyBossBarManager() {
        return lobbyBossBarManager;
    }

    @NotNull
    public AdminEditorGUI getAdminEditorGUI() {
        return adminEditorGUI;
    }

    @NotNull
    public AdminArenaListGUI getAdminArenaListGUI() {
        return adminArenaListGUI;
    }

    @NotNull
    public AdminKitEditorGUI getAdminKitEditorGUI() {
        return adminKitEditorGUI;
    }

    @NotNull
    public AdminKitRulesGUI getAdminKitRulesGUI() {
        return adminKitRulesGUI;
    }

    @NotNull
    public ArenaDetailEditorGUI getArenaDetailEditorGUI() {
        return arenaDetailEditorGUI;
    }

    @NotNull
    public ArenaImportGUI getArenaImportGUI() {
        return arenaImportGUI;
    }

    @NotNull
    public PartyGUI getPartyGUI() {
        return partyGUI;
    }

    @NotNull
    public PartyInviteGUI getPartyInviteGUI() {
        return partyInviteGUI;
    }

    @NotNull
    public PartyKitSelectGUI getPartyKitSelectGUI() {
        return partyKitSelectGUI;
    }

    @NotNull
    public PartyArenaSelectGUI getPartyArenaSelectGUI() {
        return partyArenaSelectGUI;
    }

    @NotNull
    public ItemBettingGUI getItemBettingGUI() {
        return itemBettingGUI;
    }
}
