package com.axolotlpvp.training.bot;

import com.axolotlpvp.kit.KitCapabilities;
import com.axolotlpvp.training.bot.modules.CrystalCombatModule;
import com.axolotlpvp.training.bot.modules.MaceCombatModule;
import com.axolotlpvp.training.bot.modules.SpearTridentCombatModule;
import com.axolotlpvp.training.bot.modules.SurvivalHealModule;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Selects the primary kit combat module using the documented priority:
 * {@code MACE > CRYSTAL > SPEAR/TRIDENT > SURVIVAL}.
 */
public final class KitCombatModuleSelector {

    private static final List<String> PRIORITY = List.of("MACE", "CRYSTAL", "SPEAR", "SURVIVAL");

    private final List<KitCombatModule> modules;

    public KitCombatModuleSelector(@NotNull List<KitCombatModule> modules) {
        this.modules = List.copyOf(modules);
    }

    /** Default module set used by the live controller. */
    @NotNull
    public static KitCombatModuleSelector createDefault() {
        return new KitCombatModuleSelector(List.of(
                new MaceCombatModule(),
                new CrystalCombatModule(),
                new SpearTridentCombatModule(),
                new SurvivalHealModule()));
    }

    @Nullable
    public KitCombatModule select(@NotNull KitCapabilities capabilities) {
        for (String wanted : PRIORITY) {
            for (KitCombatModule module : modules) {
                if (module.id().equalsIgnoreCase(wanted) && module.canHandle(capabilities)) {
                    return module;
                }
            }
        }
        return null;
    }

    @Nullable
    public KitCombatModule findByPriority(@NotNull String id) {
        for (KitCombatModule module : modules) {
            if (module.id().equalsIgnoreCase(id)) {
                return module;
            }
        }
        return null;
    }

    /** Fixed selector priority, exposed for diagnostics/tests. */
    @NotNull
    public static List<String> priority() {
        return PRIORITY;
    }
}
