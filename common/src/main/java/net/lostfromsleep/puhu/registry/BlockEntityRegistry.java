package net.lostfromsleep.puhu.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class BlockEntityRegistry {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Puhu.MOD_ID,
            //? if >=1.19.3 {
            net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE
            //?} else
            /*net.minecraft.core.Registry.BLOCK_ENTITY_TYPE_REGISTRY*/
            );

    public static final RegistrySupplier<BlockEntityType<MiniReplicaBlockEntity>> MINI_REPLICA =
            BLOCK_ENTITIES.register("mini_replica", () -> BlockEntityType.Builder.of(
                    MiniReplicaBlockEntity::new, BlockRegistry.MINI_REPLICA.get()).build(null));

    private BlockEntityRegistry() {
    }

    public static void register() {
        BLOCK_ENTITIES.register();
    }
}
