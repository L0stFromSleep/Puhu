package net.lostfromsleep.puhu.scale;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Ids;
import net.lostfromsleep.puhu.Config;
import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.api.ScaleZone;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import org.jetbrains.annotations.Nullable;

// Standing on a giant block holds a player at its scale, the mirror of a mini replica.
final class GiantScaleZone implements ScaleZone {

    private static final ResourceLocation ID = Ids.puhu("giant");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Nullable
    @Override
    public Hold check(Entity entity, boolean held) {
        if (!Config.giantBlocksGrowPlayers) return null;
        Level level = Compat.levelOf(entity);

        // Entering takes a giant right underfoot; staying allows a jump's worth of air beneath.
        AABB box = entity.getBoundingBox();
        double below = held ? Math.max(1.0, box.getYsize()) : 0.5;
        int x0 = Mth.floor(box.minX);
        int x1 = Mth.floor(box.maxX);
        int z0 = Mth.floor(box.minZ);
        int z1 = Mth.floor(box.maxZ);
        int top = Mth.floor(box.minY - 1.0e-3);
        int bottom = Mth.floor(box.minY - below);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = top; y >= bottom; y--) {
            Giant nearest = null;
            double nearestDistance = Double.MAX_VALUE;
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    cursor.set(x, y, z);
                    if (!level.isLoaded(cursor)) continue;
                    Giant giant = Giants.find(level, cursor, level.getBlockState(cursor));
                    if (giant == null) continue;
                    double distance = cursor.distToCenterSqr(entity.getX(), box.minY, entity.getZ());
                    if (distance < nearestDistance) {
                        nearestDistance = distance;
                        nearest = giant;
                    }
                }
            }
            if (nearest != null) return Hold.of(nearest.size());
        }
        return null;
    }
}
