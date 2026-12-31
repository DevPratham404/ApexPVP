package com.axolotlpvp.command;

import com.axolotlpvp.AxolotlPvPPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@DisplayName("/axel reload")
class AxolotlReloadCommandTest {

    @Test
    @DisplayName("Admin reload triggers the full reload pipeline")
    void reloadCallsFullPipeline() {
        AxolotlPvPPlugin plugin = mock(AxolotlPvPPlugin.class);
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.admin")).thenReturn(true);

        boolean result = new AxelCommand(plugin)
                .onCommand(sender, mock(Command.class), "axel", new String[]{"reload"});

        assertTrue(result);
        verify(plugin).reloadAllConfigs();
    }

    @Test
    @DisplayName("Non-admin reload is denied and does nothing")
    void reloadRequiresAdmin() {
        AxolotlPvPPlugin plugin = mock(AxolotlPvPPlugin.class);
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission("axolotlpvp.admin")).thenReturn(false);

        boolean result = new AxelCommand(plugin)
                .onCommand(sender, mock(Command.class), "axel", new String[]{"reload"});

        assertTrue(result);
        verify(plugin, never()).reloadAllConfigs();
    }
}
