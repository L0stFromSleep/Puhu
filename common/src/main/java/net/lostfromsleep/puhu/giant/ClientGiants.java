package net.lostfromsleep.puhu.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// The giants the client has been told about, by origin. Concurrent: chunk meshing reads it off-thread.
public final class ClientGiants {

    private static final Map<Long, Giant> GIANTS = new ConcurrentHashMap<>();

    private ClientGiants() {
    }

    @Nullable
    public static Giant get(long origin) {
        return GIANTS.get(origin);
    }

    @Nullable
    public static Giant find(BlockPos pos, BlockState part) {
        if (!(part.getBlock() instanceof GiantPartBlock)) return null;
        int size = GiantPartBlock.size(part);
        Giant giant = GIANTS.get(Giants.origin(pos, size).asLong());
        return giant != null && giant.size() == size ? giant : null;
    }

    static void put(long origin, Giant giant) {
        GIANTS.put(origin, giant);
    }

    static void remove(long origin) {
        GIANTS.remove(origin);
    }

    static void replaceChunk(ChunkPos chunk, Map<Long, Giant> giants) {
        dropChunk(chunk);
        GIANTS.putAll(giants);
    }

    public static void dropChunk(ChunkPos chunk) {
        GIANTS.keySet().removeIf(origin -> {
            BlockPos pos = BlockPos.of(origin);
            return SectionPos.blockToSectionCoord(pos.getX()) == chunk.x && SectionPos.blockToSectionCoord(pos.getZ()) == chunk.z;
        });
    }

    public static void clear() {
        GIANTS.clear();
    }
}
