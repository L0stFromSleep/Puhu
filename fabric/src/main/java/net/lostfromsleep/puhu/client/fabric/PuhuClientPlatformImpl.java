package net.lostfromsleep.puhu.client.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.lostfromsleep.puhu.client.LevelRenderPass;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
//? if >=1.19.4 {
import org.joml.Matrix4f;
//?} else
/*import com.mojang.math.Matrix4f;*/

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class PuhuClientPlatformImpl {

    private PuhuClientPlatformImpl() {
    }

    /**
     * A vanilla model holds one layer's worth of quads, and which layer that is comes from the
     * state rather than the model, so a request for any other layer has nothing to give.
     */
    public static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side,
                                        RandomSource random, @Nullable RenderType layer) {
        if (layer != null && layer != ItemBlockRenderTypes.getChunkRenderType(state)) return List.of();
        return model.getQuads(state, side, random);
    }

    public static TextureAtlasSprite particleIcon(BakedModel model, BlockState state) {
        return model.getParticleIcon();
    }

    public static void onRenderAfterTranslucent(Consumer<LevelRenderPass> listener) {
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> listener.accept(new ContextPass(context)));
    }

    public static void onBlockOutline(Predicate<LevelRenderPass> listener) {
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hit) -> !listener.test(new ContextPass(context)));
    }

    private record ContextPass(WorldRenderContext context) implements LevelRenderPass {
        @Override
        public Vec3 cameraPos() {
            return context.camera().getPosition();
        }

        @Override
        public Frustum frustum() {
            return context.frustum();
        }

        @Override
        public PoseStack pose() {
            return context.matrixStack();
        }

        @Override
        public Matrix4f modelView() {
            return context.matrixStack().last().pose();
        }

        @Override
        public Matrix4f projection() {
            return context.projectionMatrix();
        }

        @Override
        public float partialTick() {
            //? if >=1.20.5 {
            return context.tickCounter().getGameTimeDeltaPartialTick(false);
            //?} else
            /*return context.tickDelta();*/
        }

        @Override
        public MultiBufferSource buffers() {
            return context.consumers();
        }
    }
}
