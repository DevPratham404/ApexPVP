package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.ProfileManager;
import com.axolotlpvp.profile.Rank;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("/axel elo and /axel rank administrative commands")
class AxolotlAdminEloRankTest {

    private AxolotlPvPPlugin plugin;
    private ProfileManager profileManager;
    private Player target;
    private PlayerProfile profile;
    private AxelCommand command;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        profileManager = mock(ProfileManager.class);
        when(plugin.getProfileManager()).thenReturn(profileManager);
        target = mock(Player.class);
        UUID targetId = UUID.randomUUID();
        when(target.getUniqueId()).thenReturn(targetId);
        when(target.getName()).thenReturn("Alex");
        when(target.isOnline()).thenReturn(true);
        profile = new PlayerProfile(targetId, "Alex", Rank.COPPER_1, 800, 0.0);
        when(profileManager.getProfile(targetId)).thenReturn(profile);
        command = new AxelCommand(plugin);
    }

    private boolean run(CommandSender sender, String... args) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayerExact("Alex")).thenReturn(target);
            return command.onCommand(sender, mock(Command.class), "axel", args);
        }
    }

    @Test
    @DisplayName("elo give/take/set update and persist the profile")
    void eloMutations() {
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("axolotlpvp.admin")).thenReturn(true);

        assertTrue(run(admin, "elo", "give", "Alex", "100"));
        assertEquals(900, profile.getElo());
        assertTrue(run(admin, "elo", "take", "Alex", "50"));
        assertEquals(850, profile.getElo());
        assertTrue(run(admin, "elo", "set", "Alex", "1234"));
        assertEquals(1234, profile.getElo());
        verify(profileManager, atLeast(3)).saveProfile(profile);
    }

    @Test
    @DisplayName("elo rejects negative amounts and non-admins")
    void eloValidation() {
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("axolotlpvp.admin")).thenReturn(true);
        assertTrue(run(admin, "elo", "give", "Alex", "-5"));
        assertEquals(800, profile.getElo());

        CommandSender user = mock(CommandSender.class);
        when(user.hasPermission("axolotlpvp.admin")).thenReturn(false);
        assertTrue(run(user, "elo", "set", "Alex", "2000"));
        assertEquals(800, profile.getElo());
        verify(profileManager, never()).saveProfile(profile);
    }

    @Test
    @DisplayName("rank set accepts compact names and rejects unknown ranks")
    void rankSet() {
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("axolotlpvp.admin")).thenReturn(true);

        assertTrue(run(admin, "rank", "set", "Alex", "iron2"));
        assertEquals(Rank.IRON_2, profile.getRank());
        assertTrue(run(admin, "rank", "set", "Alex", "notarank"));
        assertEquals(Rank.IRON_2, profile.getRank());
    }

    @Test
    @DisplayName("rank reset restores COPPER_1 and 800 ELO")
    void rankReset() {
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("axolotlpvp.admin")).thenReturn(true);
        profile.setRank(Rank.DIAMOND_2);
        profile.setElo(1850);

        assertTrue(run(admin, "rank", "reset", "Alex"));
        assertEquals(Rank.COPPER_1, profile.getRank());
        assertEquals(800, profile.getElo());
        verify(profileManager).saveProfile(profile);
    }

    @Test
    @DisplayName("rank rankup delegates to ProfileManager.adminRankup")
    void rankRankup() {
        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("axolotlpvp.admin")).thenReturn(true);
        when(profileManager.adminRankup(profile, target)).thenReturn(true);

        assertTrue(run(admin, "rank", "rankup", "Alex"));
        verify(profileManager).adminRankup(profile, target);
    }
}
