package net.lostfromsleep.puhu.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;

// One real block of a giant: the giant's block, looked up by lattice, decides everything about it.
// The solid variant is for opaque full cubes and occludes like one; the other is for everything else.
public class GiantPartBlock extends Block {

    /** The giant whose block a part should answer as, or {@code null} if its giant is gone. */
    @Nullable
    public static Giant giantOf(BlockState state, BlockGetter level, BlockPos pos) {
        return Giants.find(level, pos, state);
    }


    //? if >=1.20.5 {
    public static final com.mojang.serialization.MapCodec<GiantPartBlock> CODEC = simpleCodec(GiantPartBlock::new);
    //?}
    // log2 of the giant's size: 1 is 2x2x2, 4 is 16x16x16.
    public static final IntegerProperty SIZE = IntegerProperty.create("size", 1, 4);
    // The giant's own light, carried per part so vanilla lights, saves and syncs it everywhere.
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    public GiantPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SIZE, 1).setValue(LIGHT, 0));
    }

    //? if >=1.20.5 {
    @Override
    protected com.mojang.serialization.MapCodec<? extends Block> codec() {
        return CODEC;
    }
    //?}

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, LIGHT);
    }

    public static int size(BlockState state) {
        return 1 << state.getValue(SIZE);
    }

    protected boolean solid() {
        return defaultBlockState().canOcclude();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (solid()) return Shapes.block();
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? Shapes.block() : Giants.slice(giant, pos, false);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (solid()) return Shapes.block();
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? Shapes.block() : Giants.slice(giant, pos, true);
    }

    // Faces between parts of one see-through giant would show as panes inside it.
    @Override
    public boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
        return adjacent.is(this) && adjacent.getValue(SIZE).equals(state.getValue(SIZE));
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !solid();
    }

    public static int lightLevel(BlockState state) {
        return state.getValue(LIGHT);
    }

    // Ambient occlusion: a giant glass block must not shade what is under it like stone would.
    @Override
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        if (solid()) return 0.2F;
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? 1.0F : giant.state().getShadeBrightness(level, pos);
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? super.getDestroyProgress(state, player, level, pos) : giant.state().getDestroyProgress(player, level, pos);
    }

    //? if >=1.20.2 {
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? ItemStack.EMPTY : new ItemStack(giant.state().getBlock());
    }
    //?} else {
    /*@Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        Giant giant = Giants.find(level, pos, state);
        return giant == null ? ItemStack.EMPTY : new ItemStack(giant.state().getBlock());
    }
    *///?}

    // Vanilla judges pathability from the state alone, which knows nothing of the giant's shape.
    // Only NeoForge lets a block answer this per position; see PuhuPlatform.giantPart.
    @Nullable
    //? if >=1.20.5 {
    public PathType puhu$pathType(BlockState state, BlockGetter level, BlockPos pos) {
        if (solid()) return PathType.BLOCKED;
        return getCollisionShape(state, level, pos, CollisionContext.empty()).isEmpty() ? PathType.OPEN : PathType.BLOCKED;
    }
    //?} else {
    /*public BlockPathTypes puhu$pathType(BlockState state, BlockGetter level, BlockPos pos) {
        if (solid()) return BlockPathTypes.BLOCKED;
        return getCollisionShape(state, level, pos, CollisionContext.empty()).isEmpty() ? BlockPathTypes.OPEN : BlockPathTypes.BLOCKED;
    }
    *///?}

    //? if >=1.20.2 {
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        Giants.creditBreak(player, level, pos, state);
        return super.playerWillDestroy(level, pos, state, player);
    }
    //?} else {
    /*@Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        Giants.creditBreak(player, level, pos, state);
        super.playerWillDestroy(level, pos, state, player);
    }
    *///?}

    @Override
    public void spawnDestroyParticles(Level level, Player player, BlockPos pos, BlockState state) {
        Giant giant = Giants.find(level, pos, state);
        level.levelEvent(player, 2001, pos, getId(giant == null ? state : giant.state()));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock())) Giants.partRemoved(level, pos, state);
        super.onRemove(state, level, pos, newState, moving);
    }
}
