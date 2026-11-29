package net.lostfromsleep.puhu.neoforge.client;

import net.lostfromsleep.puhu.client.renderer.CellLight;
import net.lostfromsleep.puhu.neoforge.client.renderer.GiantPartModel;
import net.lostfromsleep.puhu.client.PuhuClientPlatform;
import net.lostfromsleep.puhu.client.renderer.MiniReplicaSectionRenderer;
import net.lostfromsleep.puhu.client.renderer.ScaledBuildHighlight;
import net.lostfromsleep.puhu.giant.ClientGiants;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientBlockExtensions;
//? if >=1.20.5 {
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
//?}
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.Map;

public final class ClientModBusEvents {

    private ClientModBusEvents() {
    }

    public static void register(IEventBus modEventBus) {
        PuhuClientPlatform.onRenderAfterTranslucent(MiniReplicaSectionRenderer::onRenderLevel);
        PuhuClientPlatform.onBlockOutline(ScaledBuildHighlight::onHighlight);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) ClientGiants.dropChunk(event.getChunk().getPos());
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientGiants.clear());

        modEventBus.addListener(ClientModBusEvents::onBakingResult);
        modEventBus.addListener(ClientModBusEvents::onBlockColors);
        //? if >=1.20.5 {
        modEventBus.addListener(ClientModBusEvents::onClientExtensions);
        //?}
    }

    private static Block[] giantParts() {
        return new Block[]{BlockRegistry.GIANT_PART.get(), BlockRegistry.GIANT_PART_SOLID.get()};
    }

    private static void onBakingResult(ModelEvent.ModifyBakingResult event) {
        // The baked-model map is keyed by plain id before 1.20.5.
        //? if >=1.20.5 {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        //?} else
        /*Map<net.minecraft.resources.ResourceLocation, BakedModel> models = event.getModels();*/
        for (Block block : giantParts()) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                ModelResourceLocation location = BlockModelShaper.stateToModelLocation(state);
                BakedModel base = models.get(location);
                if (base != null) models.put(location, new GiantPartModel(base));
            }
        }
    }

    // Grass and leaves ask the biome for the giant's own block.
    private static void onBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (level == null || pos == null) return -1;
            Giant giant = ClientGiants.find(pos, state);
            return giant == null ? -1 : event.getBlockColors().getColor(giant.state(), level, pos, tint);
        }, giantParts());
    }

//? if >=1.20.5 {
    private static void onClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerBlock(new IClientBlockExtensions() {
            // Hit specks in the giant's block's own texture, not the part's placeholder.
            @Override
            public boolean addHitEffects(BlockState state, Level level, HitResult target, ParticleEngine manager) {
                if (!(target instanceof BlockHitResult hit) || !(level instanceof ClientLevel client)) return false;
                BlockPos pos = hit.getBlockPos();
                Giant giant = ClientGiants.find(pos, state);
                if (giant == null) return false;
                AABB box = state.getShape(level, pos).isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : state.getShape(level, pos).bounds();
                Direction side = hit.getDirection();
                double x = pos.getX() + level.random.nextDouble() * (box.maxX - box.minX - 0.2) + 0.1 + box.minX;
                double y = pos.getY() + level.random.nextDouble() * (box.maxY - box.minY - 0.2) + 0.1 + box.minY;
                double z = pos.getZ() + level.random.nextDouble() * (box.maxZ - box.minZ - 0.2) + 0.1 + box.minZ;
                if (side.getAxis() == Direction.Axis.X) x = pos.getX() + (side == Direction.EAST ? box.maxX + 0.1 : box.minX - 0.1);
                if (side.getAxis() == Direction.Axis.Y) y = pos.getY() + (side == Direction.UP ? box.maxY + 0.1 : box.minY - 0.1);
                if (side.getAxis() == Direction.Axis.Z) z = pos.getZ() + (side == Direction.SOUTH ? box.maxZ + 0.1 : box.minZ - 0.1);
                manager.add(new TerrainParticle(client, x, y, z, 0.0, 0.0, 0.0, giant.state(), pos).updateSprite(giant.state(), pos)
                        .setPower(0.2F).scale(0.6F));
                return true;
            }
        }, giantParts());
    }
//?}
}
