package com.axolotlpvp.kit;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("Kit enabled state, creation and deletion persistence")
class KitEnabledStateTest {

    private KitManager managerFor(Path dir) {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        return new KitManager(plugin);
    }

    private void writeBaseKits(Path dir) throws Exception {
        Files.writeString(dir.resolve("kits.yml"), """
                kits:
                  alpha:
                    display-name: "<gold>Alpha</gold>"
                    icon: DIAMOND_SWORD
                    armor:
                      helmet: DIAMOND_HELMET
                    main-items:
                      '0': DIAMOND_SWORD
                  beta:
                    display-name: "<aqua>Beta</aqua>"
                    icon: BOW
                    main-items:
                      '0': BOW
                """);
    }

    @Test
    @DisplayName("Disabled kits are persisted, hidden from enabled list, and survive reload")
    void testDisablePersistsAcrossReload(@TempDir Path dir) throws Exception {
        writeBaseKits(dir);
        KitManager manager = managerFor(dir);
        manager.initialize();

        assertEquals(2, manager.getAllKits().size());
        assertEquals(2, manager.getEnabledKits().size());

        assertTrue(manager.setKitEnabled("alpha", false));
        assertFalse(manager.getKit("alpha").isEnabled());
        assertEquals(1, manager.getEnabledKits().size());
        assertEquals("beta", manager.getEnabledKits().iterator().next().getId());

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(new File(dir.toFile(), "kits.yml"));
        assertFalse(saved.getBoolean("kits.alpha.enabled"));
        assertTrue(saved.getBoolean("kits.beta.enabled", true));

        // Reload from disk: disabled state must persist.
        manager.reload();
        assertNotNull(manager.getKit("alpha"));
        assertFalse(manager.getKit("alpha").isEnabled());
        assertTrue(manager.getKit("beta").isEnabled());
        assertEquals(1, manager.getEnabledKits().size());

        // Re-enable and verify.
        assertTrue(manager.setKitEnabled("alpha", true));
        assertEquals(2, manager.getEnabledKits().size());
        assertFalse(manager.setKitEnabled("missing", false));
    }

    @Test
    @DisplayName("Create Kit snapshots player inventory, rejects duplicate IDs, and Delete Kit removes it from disk")
    void testCreateAndDeleteKit(@TempDir Path dir) throws Exception {
        writeBaseKits(dir);
        KitManager manager = managerFor(dir);
        manager.initialize();

        Player player = mock(Player.class);
        PlayerInventory inv = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inv);

        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemStack[] contents = new ItemStack[36];
        contents[0] = sword;
        when(inv.getContents()).thenReturn(contents);
        when(inv.getArmorContents()).thenReturn(new ItemStack[]{
                new ItemStack(Material.DIAMOND_BOOTS), new ItemStack(Material.DIAMOND_LEGGINGS),
                new ItemStack(Material.DIAMOND_CHESTPLATE), new ItemStack(Material.DIAMOND_HELMET)});
        when(inv.getItemInMainHand()).thenReturn(sword);
        when(inv.getItemInOffHand()).thenReturn(null);

        assertTrue(manager.createKitFromPlayer("gamma", "<green>Gamma</green>", player));
        assertNotNull(manager.getKit("gamma"));
        assertTrue(manager.getKit("gamma").isEnabled());
        assertFalse(manager.createKitFromPlayer("gamma", "Duplicate", player), "Duplicate IDs must be rejected");
        assertFalse(manager.createKitFromPlayer("alpha", "Duplicate", player), "Existing IDs must be rejected");

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(new File(dir.toFile(), "kits.yml"));
        assertTrue(saved.contains("kits.gamma"));
        assertTrue(saved.getBoolean("kits.gamma.enabled"));

        Collection<Kit> enabled = manager.getEnabledKits();
        assertEquals(3, enabled.size());

        assertTrue(manager.deleteKitFromConfig("gamma"));
        assertNull(manager.getKit("gamma"));
        assertFalse(manager.deleteKitFromConfig("gamma"));

        YamlConfiguration afterDelete = YamlConfiguration.loadConfiguration(new File(dir.toFile(), "kits.yml"));
        assertFalse(afterDelete.contains("kits.gamma"));
        assertEquals(2, manager.getEnabledKits().size());
    }
}
