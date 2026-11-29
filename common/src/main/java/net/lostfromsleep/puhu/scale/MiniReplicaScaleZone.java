package net.lostfromsleep.puhu.scale;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Ids;
import net.lostfromsleep.puhu.Config;
import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.api.ScaleZone;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import org.jetbrains.annotations.Nullable;

// Standing on a mini replica holds a player at its scale.
final class MiniReplicaScaleZone implements ScaleZone {

    private static final ResourceLocation ID = Ids.puhu("mini_replica");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Nullable
    @Override
    public Hold check(Entity entity, boolean held) {
        if (!Config.miniReplicaShrinksPlayers) return null;
        Level level = Compat.levelOf(entity);

        // Entering takes a carrier underfoot; staying needs one within a few body sizes, not blocks:
        // a block is hundreds of steps to a 1/256 player, who could never walk out of reach.
        AABB box = entity.getBoundingBox();
        double reach = held ? Math.min(1.5, box.getXsize() * 3.0) : 0.0;
        double below = held ? Math.min(4.0, Math.max(box.getYsize() * 3.0, 0.05)) : 1.0;
        int x0 = Mth.floor(box.minX - reach);
        int x1 = Mth.floor(box.maxX + reach);
        int z0 = Mth.floor(box.minZ - reach);
        int z1 = Mth.floor(box.maxZ + reach);
        int y0 = Mth.floor(box.minY - below);
        int y1 = Mth.floor(held ? box.maxY + Math.min(2.0, box.getYsize()) : box.minY);

        double feetX = entity.getX();
        double feetY = box.minY;
        double feetZ = entity.getZ();
        MiniReplicaBlockEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = y1; y >= y0; y--) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    cursor.set(x, y, z);
                    if (!level.isLoaded(cursor)) continue;
                    if (!level.getBlockState(cursor).is(BlockRegistry.MINI_REPLICA.get())) continue;
                    if (!(level.getBlockEntity(cursor) instanceof MiniReplicaBlockEntity carrier)) continue;
                    if (carrier.cells().isEmpty()) continue;

                    double distance = cursor.distToCenterSqr(feetX, feetY, feetZ);
                    if (distance < nearestDistance) {
                        nearestDistance = distance;
                        nearest = carrier;
                    }
                }
            }
        }
        if (nearest == null) return null;

        int denominator = nearest.denominator();
        if (denominator <= 1) return null;
        ReplicaCells cells = nearest.cells();

        // A downsampled cell is coarser than the shrunk body; let it climb half a cell, a stair's step.
        float step = cells.group() > 1 ? 0.5f / cells.edge() + 0.002f : 0.0f;
        return new Hold(1.0f / denominator, step);
    }
}
