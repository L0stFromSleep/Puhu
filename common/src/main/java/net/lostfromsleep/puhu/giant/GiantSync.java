package net.lostfromsleep.puhu.giant;

import dev.architectury.platform.Platform;
import dev.architectury.utils.Env;
import net.lostfromsleep.puhu.Ids;
import net.lostfromsleep.puhu.platform.PuhuNet;
import net.lostfromsleep.puhu.platform.PuhuPlatform;
import net.lostfromsleep.puhu.platform.Tracking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

// Giants ride beside their chunk to clients: the whole chunk's on first sight, then each change.
public final class GiantSync {

    private static final ResourceLocation CHUNK_GIANTS = Ids.puhu("giant_chunk");
    private static final ResourceLocation UPDATE = Ids.puhu("giant_update");

    private GiantSync() {
    }

    public static void register() {
        // Only a client ever receives these; a server just has to be able to send them.
        if (Platform.getEnvironment() != Env.CLIENT) {
            PuhuNet.declareS2C(CHUNK_GIANTS);
            PuhuNet.declareS2C(UPDATE);
        } else {
            PuhuNet.registerS2C(CHUNK_GIANTS, (buf, context) -> {
                int x = buf.readVarInt();
                int z = buf.readVarInt();
                int count = buf.readVarInt();
                Map<Long, Giant> giants = new HashMap<>(count);
                for (int i = 0; i < count; i++) {
                    long origin = buf.readLong();
                    giants.put(origin, new Giant(Block.stateById(buf.readVarInt()), buf.readByte()));
                }
                context.queue(() -> {
                    ClientGiants.replaceChunk(new ChunkPos(x, z), giants);
                    giants.keySet().forEach(net.lostfromsleep.puhu.client.GiantClient::changed);
                });
            });
            PuhuNet.registerS2C(UPDATE, (buf, context) -> {
                long origin = buf.readLong();
                int state = buf.readVarInt();
                int size = buf.readByte();
                context.queue(() -> {
                    Giant giant = state < 0 ? null : new Giant(Block.stateById(state), size);
                    if (giant == null) ClientGiants.remove(origin);
                    else ClientGiants.put(origin, giant);
                    net.lostfromsleep.puhu.client.GiantClient.changed(origin);
                });
            });
        }
        PuhuPlatform.onChunkSentToPlayer(GiantSync::onChunkSent);
    }

    private static void onChunkSent(ServerPlayer player, LevelChunk chunk) {
        if (!(chunk.getLevel() instanceof ServerLevel level)) return;
        Map<Long, Giant> present = GiantChunkData.of(level).giants(chunk.getPos());
        if (present.isEmpty()) return;
        PuhuNet.sendToPlayer(player, CHUNK_GIANTS, buf -> {
            buf.writeVarInt(chunk.getPos().x);
            buf.writeVarInt(chunk.getPos().z);
            buf.writeVarInt(present.size());
            present.forEach((origin, giant) -> {
                buf.writeLong(origin);
                buf.writeVarInt(Block.getId(giant.state()));
                buf.writeByte(giant.size());
            });
        });
    }

    // A state of -1 means the giant of that size is gone.
    static void sendUpdate(ServerLevel level, BlockPos origin, int size, @Nullable Giant giant) {
        Tracking.send(level, new ChunkPos(origin), UPDATE, (FriendlyByteBuf buf) -> {
            buf.writeLong(origin.asLong());
            buf.writeVarInt(giant == null ? -1 : Block.getId(giant.state()));
            buf.writeByte(size);
        });
    }
}
