package net.lostfromsleep.puhu.neoforge.client.renderer;

import net.lostfromsleep.puhu.client.renderer.GiantSlices;
import net.lostfromsleep.puhu.giant.ClientGiants;
import net.lostfromsleep.puhu.giant.Giant;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * NeoForge's view of a giant part: the shared geometry in {@link GiantSlices}, with the giant and
 * the block position carried to bake time as model data, which is how NeoForge passes per-position
 * state into a baked model.
 */
public final class GiantPartModel implements BakedModel {

    private static final ModelProperty<Giant> GIANT = new ModelProperty<>();
    private static final ModelProperty<BlockPos> POS = new ModelProperty<>();

    private final BakedModel base;

    public GiantPartModel(BakedModel base) {
        this.base = base;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData.Builder builder = ModelData.builder().with(POS, pos.immutable());
        Giant giant = ClientGiants.find(pos, state);
        if (giant != null) builder.with(GIANT, giant);
        return builder.build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        Giant giant = data.get(GIANT);
        return giant == null ? ChunkRenderTypeSet.none()
                : GiantSlices.modelOf(giant).getRenderTypes(giant.state(), rand, ModelData.EMPTY);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                    @Nullable RenderType layer) {
        BlockPos pos = data.get(POS);
        // No model data at all is the breaking overlay, which only needs a surface to crack.
        if (pos == null) return GiantSlices.cube(base.getParticleIcon())[GiantSlices.index(side)];
        Giant giant = data.get(GIANT);
        if (giant == null) return List.of();
        return GiantSlices.of(giant, pos, layer)[GiantSlices.index(side)];
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        return getQuads(state, side, rand, ModelData.EMPTY, null);
    }

    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType layer) {
        Giant giant = data.get(GIANT);
        return giant == null ? TriState.DEFAULT
                : GiantSlices.modelOf(giant).useAmbientOcclusion(giant.state(), ModelData.EMPTY, layer);
    }

    @Override
    public boolean useAmbientOcclusion() {
        return base.useAmbientOcclusion();
    }

    @Override
    public boolean isGui3d() {
        return base.isGui3d();
    }

    @Override
    public boolean usesBlockLight() {
        return base.usesBlockLight();
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return base.getParticleIcon();
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        Giant giant = data.get(GIANT);
        return giant == null ? base.getParticleIcon() : GiantSlices.modelOf(giant).getParticleIcon(ModelData.EMPTY);
    }

    @Override
    public ItemOverrides getOverrides() {
        return base.getOverrides();
    }

    @Override
    public ItemTransforms getTransforms() {
        return base.getTransforms();
    }
}
