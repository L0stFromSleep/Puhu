package net.lostfromsleep.puhu.platform.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;

import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.lostfromsleep.puhu.blocks.neoforge.NeoForgeMiniReplicaBlock;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.lostfromsleep.puhu.giant.neoforge.NeoForgeGiantPartBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.function.BiConsumer;

public final class PuhuPlatformImpl {

    private PuhuPlatformImpl() {
    }

    public static GiantPartBlock giantPart(BlockBehaviour.Properties properties) {
        return new NeoForgeGiantPartBlock(properties);
    }

    public static MiniReplicaBlock miniReplica(BlockBehaviour.Properties properties) {
        return new NeoForgeMiniReplicaBlock(properties);
    }

    public static boolean postBlockBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        return !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player)).isCanceled();
    }

    public static void onChunkSentToPlayer(BiConsumer<ServerPlayer, LevelChunk> listener) {
        NeoForge.EVENT_BUS.addListener(ChunkWatchEvent.Sent.class,
                event -> listener.accept(event.getPlayer(), event.getChunk()));
    }
}
