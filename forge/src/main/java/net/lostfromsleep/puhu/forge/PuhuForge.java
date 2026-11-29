package net.lostfromsleep.puhu.forge;

import dev.architectury.platform.forge.EventBuses;
import net.lostfromsleep.puhu.Puhu;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(Puhu.MOD_ID)
public final class PuhuForge {

    public PuhuForge() {
        EventBuses.registerModEventBus(Puhu.MOD_ID, FMLJavaModLoadingContext.get().getModEventBus());
        Puhu.init();
    }
}
