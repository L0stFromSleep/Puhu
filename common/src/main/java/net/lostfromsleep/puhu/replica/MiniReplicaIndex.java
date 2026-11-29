package net.lostfromsleep.puhu.replica;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which carrier blocks the client knows about, grouped by chunk section, with a version per
 * section that bumps whenever one of them changes. The renderer bakes a section once and rebuilds
 * it only when its version moves. Plain maps of positions, so it is safe to touch from common code.
 */
public final class MiniReplicaIndex {

    private static final Map<Long, Set<BlockPos>> CARRIERS = new ConcurrentHashMap<>();
    private static final Map<Long, Integer> VERSIONS = new ConcurrentHashMap<>();

    private MiniReplicaIndex() {
    }

    public static void track(BlockPos pos) {
        long section = SectionPos.asLong(pos);
        CARRIERS.computeIfAbsent(section, ignored -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
        touch(pos);
    }

    public static void untrack(BlockPos pos) {
        long section = SectionPos.asLong(pos);
        Set<BlockPos> carriers = CARRIERS.get(section);
        if (carriers != null) {
            carriers.remove(pos);
            if (carriers.isEmpty()) CARRIERS.remove(section);
        }
        touch(pos);
    }

    public static void touch(BlockPos pos) {
        VERSIONS.merge(SectionPos.asLong(pos), 1, Integer::sum);
    }

    public static Map<Long, Set<BlockPos>> sections() {
        return CARRIERS;
    }

    public static int version(long section) {
        return VERSIONS.getOrDefault(section, 0);
    }

    public static void clear() {
        CARRIERS.clear();
        VERSIONS.clear();
    }
}
