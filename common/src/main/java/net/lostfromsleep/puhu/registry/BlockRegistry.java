package net.lostfromsleep.puhu.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.lostfromsleep.puhu.platform.PuhuPlatform;
import net.lostfromsleep.puhu.scale.path.ScaledPathProxyBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class BlockRegistry {

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Puhu.MOD_ID,
            //? if >=1.19.3 {
            net.minecraft.core.registries.Registries.BLOCK
            //?} else
            /*net.minecraft.core.Registry.BLOCK_REGISTRY*/
            );

    // No BlockItem: raised only by scaled mining or building, never hand-placed.
    public static final RegistrySupplier<Block> MINI_REPLICA = BLOCKS.register("mini_replica",
            () -> PuhuPlatform.miniReplica(
                    BlockBehaviour.Properties.of(
                            //? if >=1.20 {
                            //?} else
                            /*net.minecraft.world.level.material.Material.STONE*/
                            )
                            .strength(-1.0F, 3600000.0F)
                            .noOcclusion()
                            .noLootTable()));

    // Never placed: a scaled mob's pathfinder sees it where a cube is only part-filled.
    public static final RegistrySupplier<Block> SCALED_PATH_PROXY = BLOCKS.register("scaled_path_proxy",
            () -> new ScaledPathProxyBlock(
                    BlockBehaviour.Properties.of(
                            //? if >=1.20 {
                            //?} else
                            /*net.minecraft.world.level.material.Material.STONE*/
                            )
                            .strength(-1.0F, 3600000.0F)
                            .noOcclusion()
                            .dynamicShape()
                            .noLootTable()));

    // No BlockItems: one real block each of a giant, placed and removed by the giant as a whole.
    public static final RegistrySupplier<Block> GIANT_PART_SOLID = BLOCKS.register("giant_part_solid",
            () -> PuhuPlatform.giantPart(
                    BlockBehaviour.Properties.of(
                            //? if >=1.20 {
                            //?} else
                            /*net.minecraft.world.level.material.Material.STONE*/
                            )
                            .strength(1.5F, 6.0F)
                            .noLootTable()
                            .lightLevel(GiantPartBlock::lightLevel)
                            //? if >=1.20 {
                            .pushReaction(PushReaction.BLOCK)
                            //?}
                            ));

    public static final RegistrySupplier<Block> GIANT_PART = BLOCKS.register("giant_part",
            () -> PuhuPlatform.giantPart(
                    BlockBehaviour.Properties.of(
                            //? if >=1.20 {
                            //?} else
                            /*net.minecraft.world.level.material.Material.STONE*/
                            )
                            .strength(1.5F, 6.0F)
                            .noOcclusion()
                            .dynamicShape()
                            .noLootTable()
                            .lightLevel(GiantPartBlock::lightLevel)
                            //? if >=1.20 {
                            .pushReaction(PushReaction.BLOCK)
                            //?}
                            .isSuffocating((state, level, pos) -> false)
                            .isViewBlocking((state, level, pos) -> false)));

    private BlockRegistry() {
    }

    public static void register() {
        BLOCKS.register();
    }
}
