package net.lostfromsleep.puhu.platform;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import net.lostfromsleep.puhu.blocks.MiniReplicaBlock;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.function.BiConsumer;

/**
 * The few things with no Architectury counterpart, resolved per loader. Each method has an
 * {@code Impl} class in the {@code platform.<loader>} package of that loader's module.
 *
 * <p>A loader that does not implement one of these yet must still return something harmless rather
 * than throw: the mod's own systems call these on ordinary paths, so a stub has to let play
 * continue with that one integration missing. Each stub says in a comment what is missing.
 */
public final class PuhuPlatform {

    private PuhuPlatform() {
    }

    /**
     * A giant part block for this loader. NeoForge can answer sound, harvestability, blast
     * resistance and mob path type per position - that is, as the giant's own block - through its
     * block extensions, so its subclass does. A loader without those returns the plain block, whose
     * parts then sound and resist as their own properties say.
     */
    @ExpectPlatform
    public static GiantPartBlock giantPart(BlockBehaviour.Properties properties) {
        throw new AssertionError();
    }

    /**
     * A mini replica carrier block for this loader, for the same reason as {@link #giantPart}: only
     * NeoForge lets the carrier tell a pathfinder what its cells actually block.
     */
    @ExpectPlatform
    public static MiniReplicaBlock miniReplica(BlockBehaviour.Properties properties) {
        throw new AssertionError();
    }

    /**
     * Fires the loader's own "player is about to break this block" event, so protection mods see
     * each block a scaled player's one swing removes.
     *
     * @return {@code false} if another mod cancelled the break; a loader with no such event
     *         returns {@code true} and the break goes ahead.
     */
    @ExpectPlatform
    public static boolean postBlockBreak(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
        throw new AssertionError();
    }

    /**
     * Calls back once per chunk sent to a player, so a chunk's giants and carrier cells can ride
     * along with it. A loader with no such hook never calls back, and clients then learn about
     * them from the per-change updates only.
     */
    @ExpectPlatform
    public static void onChunkSentToPlayer(BiConsumer<ServerPlayer, LevelChunk> listener) {
        throw new AssertionError();
    }
}
