package net.lostfromsleep.puhu.handlers;

import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import net.lostfromsleep.puhu.scale.ScaleSystem;
import net.minecraft.server.level.ServerPlayer;

public final class ScaleTicker {

    private ScaleTicker() {
    }

    public static void register() {
        TickEvent.SERVER_POST.register(server -> ScaleSystem.tickTransitions());
        TickEvent.PLAYER_POST.register(player -> {
            if (!(player instanceof ServerPlayer serverPlayer)) return;
            if (serverPlayer.tickCount % 2 == 0) ScaleSystem.tickZones(serverPlayer);
            if (serverPlayer.tickCount % 40 == 0) ScaleSystem.reconcile(serverPlayer);
        });
        PlayerEvent.PLAYER_JOIN.register(ScaleSystem::reconcile);
        //? if >=1.20.5 {
        PlayerEvent.PLAYER_RESPAWN.register((player, endConquered, removalReason) -> ScaleSystem.reconcile(player));
        //?} else
        /*PlayerEvent.PLAYER_RESPAWN.register((player, endConquered) -> ScaleSystem.reconcile(player));*/
    }
}
