package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.CustomKit;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitManager;
import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.ProfileManager;
import com.axolotlpvp.profile.Rank;
import com.axolotlpvp.ui.gui.KitGUI;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("/kit custom player-authored kits")
class KitCommandCustomTest {

    private AxolotlPvPPlugin plugin;
    private KitManager kitManager;
    private ProfileManager profileManager;
    private Player player;
    private PlayerInventory inventory;
    private PlayerProfile profile;
    private KitCommand command;
    private Command cmd;

    @BeforeEach
    void setUp() {
        plugin = mock(AxolotlPvPPlugin.class);
        kitManager = mock(KitManager.class);
        profileManager = mock(ProfileManager.class);
        when(plugin.getKitManager()).thenReturn(kitManager);
        when(plugin.getProfileManager()).thenReturn(profileManager);

        player = mock(Player.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Alex");
        when(player.hasPermission("axolotlpvp.kit")).thenReturn(true);
        inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getActivePotionEffects()).thenReturn(Collections.emptyList());
        ItemStack[] contents = new ItemStack[36];
        contents[0] = new ItemStack(Material.DIAMOND_SWORD);
        when(inventory.getContents()).thenReturn(contents);
        when(inventory.getArmorContents()).thenReturn(new ItemStack[4]);
        when(inventory.getItemInOffHand()).thenReturn(null);

        profile = new PlayerProfile(uuid, "Alex", Rank.IRON_1, 1100, 0.0);
        when(profileManager.getProfile(uuid)).thenReturn(profile);
        command = new KitCommand(plugin, mock(KitGUI.class));
        cmd = mock(Command.class);
    }

    @Test
    @DisplayName("create captures the player's inventory into a profile-owned custom kit")
    void createCapturesInventory() {
        boolean result = command.onCommand(player, cmd, "kit", new String[]{"custom", "create", "mykit", "My", "Kit"});
        assertTrue(result);

        CustomKit created = profile.getCustomKit("mykit");
        assertNotNull(created);
        assertEquals("My Kit", created.getDisplayName());
        assertEquals("mykit", created.toKit().getId());
        assertEquals(36, created.toKit().getMainContents().length);
        verify(profileManager).saveProfile(profile);
    }

    @Test
    @DisplayName("create rejects official kit ids, invalid ids and exceeding the 5-kit cap")
    void createValidation() {
        when(kitManager.getKit("nodebuff")).thenReturn(mock(Kit.class));
        command.onCommand(player, cmd, "kit", new String[]{"custom", "create", "nodebuff"});
        assertNull(profile.getCustomKit("nodebuff"));

        command.onCommand(player, cmd, "kit", new String[]{"custom", "create", "Bad Id"});
        assertTrue(profile.getAllCustomKits().isEmpty());

        for (int i = 0; i < CustomKit.MAX_CUSTOM_KITS; i++) {
            profile.putCustomKit(new CustomKit("kit" + i, "Kit " + i,
                    new ItemStack[]{new ItemStack(Material.IRON_SWORD)}, new ItemStack[4], null));
        }
        command.onCommand(player, cmd, "kit", new String[]{"custom", "create", "overflow"});
        assertNull(profile.getCustomKit("overflow"));
        assertEquals(CustomKit.MAX_CUSTOM_KITS, profile.getAllCustomKits().size());
    }

    @Test
    @DisplayName("update replaces contents but keeps the display name")
    void updateReplacesContents() {
        profile.putCustomKit(new CustomKit("mykit", "Original",
                new ItemStack[]{new ItemStack(Material.WOODEN_SWORD)}, new ItemStack[4], null));

        command.onCommand(player, cmd, "kit", new String[]{"custom", "update", "mykit"});

        CustomKit updated = profile.getCustomKit("mykit");
        assertNotNull(updated);
        assertEquals("Original", updated.getDisplayName());
        assertEquals(Material.DIAMOND_SWORD, updated.toKit().getMainContents()[0].getType());
        verify(profileManager).saveProfile(profile);
    }

    @Test
    @DisplayName("delete removes the kit from the profile and database")
    void deleteRemovesKit() {
        profile.putCustomKit(new CustomKit("mykit", "My Kit",
                new ItemStack[]{new ItemStack(Material.DIAMOND_SWORD)}, new ItemStack[4], null));

        command.onCommand(player, cmd, "kit", new String[]{"custom", "delete", "mykit"});

        verify(profileManager).deleteCustomKit(player.getUniqueId(), "mykit");
    }

    @Test
    @DisplayName("give equips the player's own custom kit")
    void giveEquipsKit() {
        profile.putCustomKit(new CustomKit("mykit", "My Kit",
                new ItemStack[]{new ItemStack(Material.DIAMOND_SWORD)}, new ItemStack[4], null));

        command.onCommand(player, cmd, "kit", new String[]{"custom", "give", "mykit"});

        verify(inventory).clear();
        verify(inventory).setStorageContents(any(ItemStack[].class));
        verify(inventory, atLeastOnce()).setArmorContents(any(ItemStack[].class));
    }

    @Test
    @DisplayName("tab completion lists the player's custom kit ids")
    void tabCompletionListsCustomKits() {
        profile.putCustomKit(new CustomKit("mykit", "My Kit",
                new ItemStack[]{new ItemStack(Material.DIAMOND_SWORD)}, new ItemStack[4], null));

        List<String> completions = command.onTabComplete(player, cmd, "kit", new String[]{"custom", "give", "my"});
        assertNotNull(completions);
        assertTrue(completions.contains("mykit"));
    }
}
