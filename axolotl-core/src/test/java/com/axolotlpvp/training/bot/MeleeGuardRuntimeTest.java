package com.axolotlpvp.training.bot;

import com.axolotlpvp.AxolotlPvPPlugin;
import com.axolotlpvp.kit.Kit;
import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.match.Match;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Locks the runtime central melee guard + force-swap weapon restore. */
class MeleeGuardRuntimeTest {

    private static HybridCombatRuntime newRuntime() throws Exception {
        Path tmp = Files.createTempDirectory("axolotl-runtime-guard");
        AxolotlPvPPlugin plugin = mock(AxolotlPvPPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tmp.toFile());
        Match match = mock(Match.class);
        Kit kit = mock(Kit.class);
        when(kit.getId()).thenReturn("mace");
        when(kit.getCapabilities()).thenReturn(new KitCapabilities(
                true, true, true, true, true, true, true, true));
        when(match.getKit()).thenReturn(kit);
        return new HybridCombatRuntime(plugin, match, BotTierProfile.HT1,
                new Random(1), null, null, 0f);
    }

    private static String invokeAttack(HybridCombatRuntime runtime,
                                       Player bot, Player target) throws Exception {
        java.lang.reflect.Field botField = HybridCombatRuntime.class.getDeclaredField("bot");
        botField.setAccessible(true);
        botField.set(runtime, bot);
        Method m = HybridCombatRuntime.class.getDeclaredMethod(
                "applyFinalAttack", Player.class, Player.class);
        m.setAccessible(true);
        return (String) m.invoke(runtime, bot, target);
    }

    @Test
    void centralMeleeGuardAbortsSwingAndForceSwapsToWeapon() throws Exception {
        HybridCombatRuntime runtime = newRuntime();
        try {
            Material[] blocked = {
                    Material.GOLDEN_APPLE, Material.WIND_CHARGE,
                    Material.FIREWORK_ROCKET, Material.RAIL,
                    Material.TNT_MINECART, Material.FLINT_AND_STEEL,
                    Material.FIRE_CHARGE, Material.END_CRYSTAL,
                    Material.RESPAWN_ANCHOR, Material.COBWEB, Material.BOW,
                    Material.CROSSBOW
            };
            for (Material heldType : blocked) {
                Player bot = mock(Player.class);
                Player target = mock(Player.class);
                PlayerInventory inv = mock(PlayerInventory.class);
                ItemStack held = new ItemStack(heldType);
                ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
                when(bot.getInventory()).thenReturn(inv);
                when(bot.getLocation()).thenReturn(new Location(null, 0, 64, 0));
                when(inv.getItemInMainHand()).thenReturn(held);
                when(inv.getHeldItemSlot()).thenReturn(0);
                when(inv.getItem(anyInt())).thenAnswer(call -> {
                    int slot = call.getArgument(0);
                    if (slot == 2) return sword;
                    if (slot == 0) return held;
                    return null;
                });

                String result = invokeAttack(runtime, bot, target);

                assertTrue(result.startsWith("blocked_nonweapon_swap"),
                        heldType + " -> " + result);
                verify(inv).setHeldItemSlot(2);
                verify(bot, never()).swingMainHand();
                verify(bot, never()).attack(target);
            }
        } finally {
            runtime.shutdown();
        }
    }
}
