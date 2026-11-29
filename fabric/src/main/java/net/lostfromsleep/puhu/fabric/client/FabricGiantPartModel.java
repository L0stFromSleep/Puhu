package net.lostfromsleep.puhu.fabric.client;

import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.lostfromsleep.puhu.client.renderer.GiantSlices;
import net.lostfromsleep.puhu.giant.ClientGiants;
import net.lostfromsleep.puhu.giant.Giant;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.util.TriState;

import java.util.List;
import java.util.function.Supplier;

/**
 * Fabric's view of a giant part. Where NeoForge carries the giant and the position into bake time
 * as model data, Fabric's renderer API hands the position straight to {@code emitBlockQuads}, so
 * the giant is looked up here and the shared geometry in {@link GiantSlices} does the rest.
 *
 * <p>A part draws in the giant's own render layer, not the part block's: that is what the per-quad
 * blend mode is for, since a Fabric block otherwise has one layer for every state.
 */
public final class FabricGiantPartModel extends ForwardingBakedModel {

    public FabricGiantPartModel(BakedModel wrapped) {
        this.wrapped = wrapped;
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    // BlendMode carries the layer it stands for, so match on that rather than guess by name.
    private static BlendMode blendOf(RenderType layer) {
        for (BlendMode mode : BlendMode.values()) {
            if (mode.blockRenderLayer == layer) return mode;
        }
        return BlendMode.DEFAULT;
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter level, BlockState state, BlockPos pos,
                               Supplier<RandomSource> random, RenderContext context) {
        Giant giant = ClientGiants.find(pos, state);
        if (giant == null) return;

        RenderType layer = ItemBlockRenderTypes.getChunkRenderType(giant.state());
        RenderMaterial material = RendererAccess.INSTANCE.getRenderer().materialFinder()
                .blendMode(0, blendOf(layer))
                //? if >=1.20 {
                .ambientOcclusion(GiantSlices.modelOf(giant).useAmbientOcclusion() ? TriState.TRUE : TriState.FALSE)
                //?}
                .find();

        List<BakedQuad>[] slices = GiantSlices.of(giant, pos, layer);
        QuadEmitter emitter = context.getEmitter();
        for (Direction side : Direction.values()) {
            for (BakedQuad quad : slices[side.ordinal()]) {
                emitter.fromVanilla(quad, material, side);
                emitter.emit();
            }
        }
        for (BakedQuad quad : slices[GiantSlices.UNCULLED]) {
            emitter.fromVanilla(quad, material, null);
            emitter.emit();
        }
    }
}
