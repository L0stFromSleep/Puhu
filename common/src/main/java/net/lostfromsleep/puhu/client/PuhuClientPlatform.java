package net.lostfromsleep.puhu.client;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The client-side half of {@link net.lostfromsleep.puhu.platform.PuhuPlatform}. Only three things
 * differ between loaders here: which event a world-render pass arrives on, and the two model calls
 * NeoForge extends with a render layer and model data.
 */
public final class PuhuClientPlatform {

    private PuhuClientPlatform() {
    }

    /**
     * A model's quads for one render layer. NeoForge models can hold quads for several layers at
     * once and are asked per layer; a vanilla model has one layer, so elsewhere this returns the
     * model's quads when {@code layer} is the state's own chunk layer and nothing otherwise.
     */
    @ExpectPlatform
    public static List<BakedQuad> quads(BakedModel model, BlockState state, @Nullable Direction side,
                                        RandomSource random, @Nullable RenderType layer) {
        throw new AssertionError();
    }

    /** The sprite to break particles off, asked of the model the way that loader asks it. */
    @ExpectPlatform
    public static TextureAtlasSprite particleIcon(BakedModel model, BlockState state) {
        throw new AssertionError();
    }

    /** Calls back once per frame, after translucent terrain has been drawn. */
    @ExpectPlatform
    public static void onRenderAfterTranslucent(Consumer<LevelRenderPass> listener) {
        throw new AssertionError();
    }

    /**
     * Calls back when vanilla is about to outline the block the player is looking at. The listener
     * returns {@code true} if it drew an outline of its own, and vanilla's is then skipped.
     */
    @ExpectPlatform
    public static void onBlockOutline(Predicate<LevelRenderPass> listener) {
        throw new AssertionError();
    }
}
