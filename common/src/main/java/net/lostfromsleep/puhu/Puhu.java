package net.lostfromsleep.puhu;

import net.lostfromsleep.puhu.commands.PuhuCommand;
import net.lostfromsleep.puhu.giant.GiantSync;
import net.lostfromsleep.puhu.handlers.ScaleTicker;
import net.lostfromsleep.puhu.registry.BlockEntityRegistry;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.lostfromsleep.puhu.registry.GameRuleRegistry;
import net.lostfromsleep.puhu.scale.ScaleSystem;
import net.lostfromsleep.puhu.scale.building.GiantBuilding;
import net.lostfromsleep.puhu.scale.building.ReplicaCellSync;
import net.lostfromsleep.puhu.scale.building.ScaledBuilding;

/**
 * Loader-agnostic entry point. Each loader module has a thin entry class of its own whose only job
 * is to call {@link #init()} once, so the order below is the same on every loader and version.
 */
public final class Puhu {
    public static final String MOD_ID = "puhu";

    private Puhu() {
    }

    public static void init() {
        Config.load();
        GameRuleRegistry.init();
        ScaleSystem.init();
        ReplicaCellSync.register();
        GiantSync.register();
        ScaleTicker.register();
        ScaledBuilding.register();
        GiantBuilding.register();
        PuhuCommand.register();

        BlockRegistry.register();
        BlockEntityRegistry.register();
    }
}
