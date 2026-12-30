package com.apexpvp.command;

import com.apexpvp.ApexPvPPlugin;
import com.apexpvp.profile.PlayerProfile;
import com.apexpvp.profile.ProfileManager;
import com.apexpvp.profile.Rank;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@DisplayName("/rankup <player> administrative promotion")
class RankupCommandAdminTest {

    @Test
    @DisplayName("Admin can promote an online target without paying a fee")
    void adminPromotesTarget() {
        ApexPvPPlugin plugin = mock(ApexPvPPlugin.class);
        ProfileManager profileManager = mock(ProfileManager.class);
        when(plugin.getProfileManager()).thenReturn(profileManager);

        Player target = mock(Player.class);
        when(target.getName()).thenReturn("Alex");
        when(target.isOnline()).thenReturn(true);
        PlayerProfile profile = new PlayerProfile(UUID.randomUUID(), "Alex", Rank.COPPER_1, 1100, 0.0);
        when(profileManager.getProfile(target.getUniqueId())).thenReturn(profile);
        when(profileManager.adminRankup(profile, target)).thenAnswer(inv -> {
            profile.setRank(Rank.IRON_1);
            return true;
        });

        CommandSender admin = mock(CommandSender.class);
        when(admin.hasPermission("apexpvp.admin")).thenReturn(true);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayerExact("Alex")).thenReturn(target);
            boolean result = new RankupCommand(plugin)
                    .onCommand(admin, mock(Command.class), "rankup", new String[]{"Alex"});
            assertTrue(result);
        }

        verify(profileManager).adminRankup(profile, target);
        assertEquals(Rank.IRON_1, profile.getRank());
    }

    @Test
    @DisplayName("Non-admin cannot rank up another player")
    void nonAdminDenied() {
        ApexPvPPlugin plugin = mock(ApexPvPPlugin.class);
        ProfileManager profileManager = mock(ProfileManager.class);
        when(plugin.getProfileManager()).thenReturn(profileManager);

        CommandSender user = mock(CommandSender.class);
        when(user.hasPermission("apexpvp.admin")).thenReturn(false);

        assertTrue(new RankupCommand(plugin)
                .onCommand(user, mock(Command.class), "rankup", new String[]{"Alex"}));
        verify(profileManager, never()).adminRankup(any(), any());
    }
}
