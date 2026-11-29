package net.lostfromsleep.puhu.platform.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.function.BiConsumer;

public final class PuhuPlatformImpl {

    private PuhuPlatformImpl() {
    }

    // The plain blocks: what NeoForge answers through block extensions, Forge answers through the
    // mixins in core.giant (path type, blast resistance, break sound and particles).
    public static GiantPartBlock giantPart(BlockBehaviour.Properties properties) {
        return new GiantPartBlock(properties);
    }

    public static MiniReplicaBlock miniReplica(BlockBehaviour.Properties properties) {
        return new MiniReplicaBlock(properties);
    }

    // NOT IMPLEMENTED: no Forge equivalent wired up yet. Breaks go ahead unseen by protection
    // mods that only listen on Forge's own BlockEvent.BreakEvent.
    public static boolean postBlockBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        return true;
    }

    // NOT IMPLEMENTED: needs Forge's ChunkWatchEvent.Watch wired up. Without it a
    // client learns a chunk's giants and carrier cells from per-change updates only, so grids that
    // existed before the player arrived stay invisible until they change.
    public static void onChunkSentToPlayer(BiConsumer<ServerPlayer, LevelChunk> listener) {
    }
}
