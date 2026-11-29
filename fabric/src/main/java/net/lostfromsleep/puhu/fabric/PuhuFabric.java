package net.lostfromsleep.puhu.fabric;

import net.fabricmc.api.ModInitializer;
import net.lostfromsleep.puhu.Puhu;

public final class PuhuFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        Puhu.init();
        PuhuSceneBuilder.register();
    }
}
