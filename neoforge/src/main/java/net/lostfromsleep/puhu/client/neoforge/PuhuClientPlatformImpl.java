package net.lostfromsleep.puhu.client.neoforge;

import com.mojang.blaze3d.vertex.PoseStack;
import net.lostfromsleep.puhu.client.LevelRenderPass;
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
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class PuhuClientPlatformImpl {

    private PuhuClientPlatformImpl() {
    }

    public static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side,
                                        RandomSource random, @Nullable RenderType layer) {
        return model.getQuads(state, side, random, ModelData.EMPTY, layer);
    }

    public static TextureAtlasSprite particleIcon(BakedModel model, BlockState state) {
        return model.getParticleIcon(ModelData.EMPTY);
    }

    public static void onRenderAfterTranslucent(Consumer<LevelRenderPass> listener) {
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
            listener.accept(new StagePass(event));
        });
    }

    public static void onBlockOutline(Predicate<LevelRenderPass> listener) {
        NeoForge.EVENT_BUS.addListener((RenderHighlightEvent.Block event) -> {
            if (listener.test(new HighlightPass(event))) event.setCanceled(true);
        });
    }

    private record StagePass(RenderLevelStageEvent event) implements LevelRenderPass {
        @Override
        public Vec3 cameraPos() {
            return event.getCamera().getPosition();
        }

        @Override
        public Frustum frustum() {
            return event.getFrustum();
        }

        @Override
        public PoseStack pose() {
            return event.getPoseStack();
        }

        @Override
        public Matrix4f modelView() {
            //? if >=1.20.5 {
            return event.getModelViewMatrix();
            //?} else
            /*return event.getPoseStack().last().pose();*/
        }

        @Override
        public Matrix4f projection() {
            return event.getProjectionMatrix();
        }

        @Override
        public float partialTick() {
            //? if >=1.20.5 {
            return event.getPartialTick().getGameTimeDeltaPartialTick(false);
            //?} else
            /*return event.getPartialTick();*/
        }

        @Override
        public MultiBufferSource buffers() {
            return net.minecraft.client.Minecraft.getInstance().renderBuffers().bufferSource();
        }
    }

    private record HighlightPass(RenderHighlightEvent.Block event) implements LevelRenderPass {
        @Override
        public Vec3 cameraPos() {
            return event.getCamera().getPosition();
        }

        @Override
        public Frustum frustum() {
            throw new UnsupportedOperationException("no frustum while outlining a block");
        }

        @Override
        public PoseStack pose() {
            return event.getPoseStack();
        }

        @Override
        public Matrix4f modelView() {
            throw new UnsupportedOperationException("no matrices while outlining a block");
        }

        @Override
        public Matrix4f projection() {
            throw new UnsupportedOperationException("no matrices while outlining a block");
        }

        @Override
        public float partialTick() {
            //? if >=1.20.5 {
            return event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            //?} else
            /*return event.getPartialTick();*/
        }

        @Override
        public MultiBufferSource buffers() {
            return event.getMultiBufferSource();
        }
    }
}
