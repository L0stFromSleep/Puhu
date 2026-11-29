package net.lostfromsleep.puhu.fabric.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
//? if >=1.20 {
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
//?}
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.client.PuhuClientPlatform;
import net.lostfromsleep.puhu.client.renderer.GiantSlices;
import net.lostfromsleep.puhu.client.renderer.MiniReplicaSectionRenderer;
import net.lostfromsleep.puhu.client.renderer.ScaledBuildHighlight;
import net.lostfromsleep.puhu.giant.ClientGiants;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.world.level.block.Block;

public final class PuhuFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        PuhuRenderProbe.register();
        PuhuClientPlatform.onRenderAfterTranslucent(MiniReplicaSectionRenderer::onRenderLevel);
        PuhuClientPlatform.onBlockOutline(ScaledBuildHighlight::onHighlight);

        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> ClientGiants.dropChunk(chunk.getPos()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientGiants.clear();
            GiantSlices.clear();
        });

//? if >=1.20 {
        // Only the giant parts get the wrapper; every other model is left alone.
        ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) -> {
            // The bake context names the model differently, and ModelResourceLocation became a
            // record wrapping an id in 1.21 where before it was one.
            //? if >=1.20.5 {
            var id = context.topLevelId();
            if (id == null) return model;
            net.minecraft.resources.ResourceLocation name = id.id();
            //?} else {
            /*net.minecraft.resources.ResourceLocation name = context.id();
            if (name == null) return model;
            *///?}
            if (!name.getNamespace().equals(Puhu.MOD_ID)) return model;
            return name.getPath().startsWith("giant_part") ? new FabricGiantPartModel(model) : model;
        }));
//?} else {
/*        // On 1.19.2 fabric-api has no model-loading API; GiantModelMixin swaps them instead.
*///?}

        // Grass and leaves ask the biome for the giant's own block.
        for (Block block : new Block[]{BlockRegistry.GIANT_PART.get(), BlockRegistry.GIANT_PART_SOLID.get()}) {
            ColorProviderRegistry.BLOCK.register((state, level, pos, tint) -> {
                if (level == null || pos == null) return -1;
                Giant giant = ClientGiants.find(pos, state);
                if (giant == null) return -1;
                BlockColors colors = Minecraft.getInstance().getBlockColors();
                return colors.getColor(giant.state(), level, pos, tint);
            }, block);
        }
    }
}
