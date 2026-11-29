package net.lostfromsleep.puhu;

import net.minecraft.nbt.NbtAccounter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The handful of vanilla methods that were renamed or introduced in 1.20 and 1.20.5. */
public final class Compat {

    private Compat() {
    }

    /** How far a player can reach a block. 1.20.1 has no attribute for it; these are its constants. */
    public static double reach(Player player) {
        //? if >=1.20.5 {
        return player.blockInteractionRange();
        //?} else
        /*return player.getAbilities().instabuild ? 5.0 : 4.5;*/
    }

    public static boolean sameItem(ItemStack a, ItemStack b) {
        //? if >=1.20.5 {
        return ItemStack.isSameItemSameComponents(a, b);
        //?} else
        /*return ItemStack.isSameItemSameTags(a, b);*/
    }

    /** {@code Entity.level} became a method in 1.20. */
    public static net.minecraft.world.level.Level levelOf(net.minecraft.world.entity.Entity entity) {
        //? if >=1.20 {
        return entity.level();
        //?} else
        /*return entity.level;*/
    }

    public static boolean onGround(net.minecraft.world.entity.Entity entity) {
        //? if >=1.20 {
        return entity.onGround();
        //?} else
        /*return entity.isOnGround();*/
    }

    public static float stepHeight(net.minecraft.world.entity.Entity entity) {
        //? if >=1.19.4 {
        return entity.maxUpStep();
        //?} else
        /*return entity.maxUpStep;*/
    }

    public static void setStepHeight(net.minecraft.world.entity.LivingEntity living, float height) {
        //? if >=1.20.5 {
        return; // from 1.20.5 step height is an attribute, which ScaleSystem modifies instead
        //?} elif >=1.19.4 {
        /*living.setMaxUpStep(height);*/
        //?} else {
        /*living.maxUpStep = height;*/
        //?}
    }

    /** {@code BlockPos.containing} replaced the constructor that rounded a position in 1.20. */
    public static net.minecraft.core.BlockPos blockPos(net.minecraft.world.phys.Vec3 at) {
        //? if >=1.19.4 {
        return net.minecraft.core.BlockPos.containing(at);
        //?} else
        /*return new net.minecraft.core.BlockPos(at);*/
    }

    public static net.minecraft.core.BlockPos blockPos(double x, double y, double z) {
        //? if >=1.19.4 {
        return net.minecraft.core.BlockPos.containing(x, y, z);
        //?} else
        /*return new net.minecraft.core.BlockPos(x, y, z);*/
    }

    public static net.minecraft.network.chat.Component text(String message) {
        return net.minecraft.network.chat.Component.literal(message);
    }

    /** {@code sendSuccess} started taking a supplier in 1.20. */
    public static void tell(net.minecraft.commands.CommandSourceStack source, String message) {
        //? if >=1.20 {
        source.sendSuccess(() -> text(message), false);
        //?} else
        /*source.sendSuccess(text(message), false);*/
    }

    /** Grass tint with nothing to ask: {@code GrassColor.getDefaultColor} arrived in 1.20. */
    public static int defaultGrass() {
        //? if >=1.20 {
        return net.minecraft.world.level.GrassColor.getDefaultColor();
        //?} else
        /*return net.minecraft.world.level.GrassColor.get(0.5D, 1.0D);*/
    }

    /** Blocks lost their Material in 1.20; before that replaceability came from it. */
    public static boolean canBeReplaced(net.minecraft.world.level.block.state.BlockState state) {
        //? if >=1.20 {
        return state.canBeReplaced();
        //?} else
        /*return state.getMaterial().isReplaceable();*/
    }

    /** Reading a block state started needing a registry lookup in 1.19.3. */
    public static net.minecraft.world.level.block.state.BlockState readBlockState(net.minecraft.nbt.CompoundTag tag) {
        //? if >=1.19.3 {
        return net.minecraft.nbt.NbtUtils.readBlockState(
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), tag);
        //?} else
        /*return net.minecraft.nbt.NbtUtils.readBlockState(tag);*/
    }

    public static net.minecraft.resources.ResourceLocation blockId(net.minecraft.world.level.block.Block block) {
        //? if >=1.19.3 {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        //?} else
        /*return net.minecraft.core.Registry.BLOCK.getKey(block);*/
    }

    public static NbtAccounter unlimitedNbt() {
        //? if >=1.20.2 {
        return NbtAccounter.unlimitedHeap();
        //?} else
        /*return NbtAccounter.UNLIMITED;*/
    }
}
