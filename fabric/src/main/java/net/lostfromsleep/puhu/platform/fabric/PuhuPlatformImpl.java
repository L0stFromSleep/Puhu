package net.lostfromsleep.puhu.platform.fabric;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

public final class PuhuPlatformImpl {

    private static final List<BiConsumer<ServerPlayer, LevelChunk>> CHUNK_SENT = new CopyOnWriteArrayList<>();

    private PuhuPlatformImpl() {
    }

    // The plain blocks: what NeoForge answers through block extensions, Fabric answers through the
    // mixins in core.giant (path type, blast resistance, break sound and particles).
    public static GiantPartBlock giantPart(BlockBehaviour.Properties properties) {
        return new GiantPartBlock(properties);
    }

    public static MiniReplicaBlock miniReplica(BlockBehaviour.Properties properties) {
        return new MiniReplicaBlock(properties);
    }

    public static boolean postBlockBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        return PlayerBlockBreakEvents.BEFORE.invoker()
                .beforeBlockBreak(level, player, pos, state, level.getBlockEntity(pos));
    }

    public static void onChunkSentToPlayer(BiConsumer<ServerPlayer, LevelChunk> listener) {
        CHUNK_SENT.add(listener);
    }

    /** Called from {@code PlayerChunkSenderMixin}; Fabric has no event for this. */
    public static void fireChunkSent(ServerPlayer player, LevelChunk chunk) {
        for (BiConsumer<ServerPlayer, LevelChunk> listener : CHUNK_SENT) listener.accept(player, chunk);
    }
}
