package net.lostfromsleep.puhu.fabric.mixin;

import net.lostfromsleep.puhu.platform.fabric.PuhuPlatformImpl;
import net.minecraft.server.level.ServerPlayer;
//? if >=1.20.2 {
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerLevel;
//?}
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fabric has no "chunk sent to a player" event, so this stands in for NeoForge's
 * {@code ChunkWatchEvent.Sent}: it is what lets a chunk's giants and carrier cells ride along with
 * the chunk itself, rather than only arriving with a later change.
 */
//? if >=1.20.2 {
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {

    @Inject(method = "sendChunk", at = @At("RETURN"))
    private static void puhu$afterSendChunk(ServerGamePacketListenerImpl connection, ServerLevel level,
                                            LevelChunk chunk, CallbackInfo info) {
        ServerPlayer player = connection.getPlayer();
        if (player != null) PuhuPlatformImpl.fireChunkSent(player, chunk);
    }
}
//?} else {
/*@Mixin(net.minecraft.server.level.ChunkMap.class)
public abstract class PlayerChunkSenderMixin {

    // 1.20.1 has no PlayerChunkSender; the chunk map sends chunks itself.
    @Inject(method = "playerLoadedChunk", at = @At("RETURN"))
    private void puhu$afterSendChunk(ServerPlayer player,
                                     org.apache.commons.lang3.mutable.MutableObject<net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket> packet,
                                     LevelChunk chunk, CallbackInfo info) {
        PuhuPlatformImpl.fireChunkSent(player, chunk);
    }
}
*///?}
