package net.lostfromsleep.puhu.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.lostfromsleep.puhu.scale.building.GiantBuilding;
import net.lostfromsleep.puhu.scale.building.ScaledBuilding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.lostfromsleep.puhu.client.LevelRenderPass;

// Outlines the one cube a scaled player would place or break, not every cell of a carrier.
public final class ScaledBuildHighlight {

    private ScaledBuildHighlight() {
    }

    private static volatile boolean drew;

    /** Test hook: whether the last outline pass was this mod's rather than vanilla's. */
    public static boolean drewLastFrame() {
        return drew;
    }

    /** Returns true when it drew an outline of its own, so the vanilla one is skipped. */
    public static boolean onHighlight(LevelRenderPass event) {
        drew = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        if (!(mc.hitResult instanceof BlockHitResult hit)) return false;
        int giant = GiantBuilding.sizeFor(mc.player);
        if (giant > 0) {
            boolean placing = mc.player.getMainHandItem().getItem() instanceof BlockItem;
            AABB cube = GiantBuilding.box(placing ? GiantBuilding.placeOrigin(hit, giant) : GiantBuilding.mineOrigin(hit.getBlockPos(), giant), giant);
            Vec3 camera = event.cameraPos();
            AABB local = cube.move(-camera.x, -camera.y, -camera.z);
            LevelRenderer.renderLineBox(event.pose(), event.buffers().getBuffer(RenderType.lines()),
                    local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ, 0.0F, 0.0F, 0.0F, 0.4F);
            drew = true;
            return true;
        }
        boolean carrier =mc.level.getBlockState(hit.getBlockPos()).is(BlockRegistry.MINI_REPLICA.get());
        int edge = ScaledBuilding.edgeFor(mc.player);
        if (!carrier && edge <= 0) return false;

        AABB box;
        if (edge > 0) {
            boolean placing = mc.player.getMainHandItem().getItem() instanceof BlockItem;
            box = ScaledBuilding.target(hit, edge, placing).box();
        } else if (mc.level.getBlockEntity(hit.getBlockPos()) instanceof MiniReplicaBlockEntity replica) {
            box = ScaledBuilding.target(hit, replica.cells().edge(), false).box();
        } else {
            return false;
        }

        Vec3 camera = event.cameraPos();
        PoseStack pose = event.pose();
        AABB local = box.move(-camera.x, -camera.y, -camera.z);
        LevelRenderer.renderLineBox(pose, event.buffers().getBuffer(RenderType.lines()),
                local.minX, local.minY, local.minZ, local.maxX, local.maxY, local.maxZ, 0.0F, 0.0F, 0.0F, 0.4F);
        drew = true;
        return true;
    }
}
