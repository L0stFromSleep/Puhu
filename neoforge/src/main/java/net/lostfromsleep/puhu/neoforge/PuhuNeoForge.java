package net.lostfromsleep.puhu.neoforge;

import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.neoforge.client.ClientModBusEvents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

@Mod(Puhu.MOD_ID)
public final class PuhuNeoForge {

    public PuhuNeoForge(IEventBus modEventBus) {
        Puhu.init();
        if (FMLEnvironment.dist.isClient()) ClientModBusEvents.register(modEventBus);
    }
}
