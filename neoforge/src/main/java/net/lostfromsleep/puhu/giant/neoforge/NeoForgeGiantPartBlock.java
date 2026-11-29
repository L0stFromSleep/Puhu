package net.lostfromsleep.puhu.giant.neoforge;

import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
//? if >=1.20.5 {
import net.minecraft.world.level.pathfinder.PathType;
//?} else
/*import net.minecraft.world.level.pathfinder.BlockPathTypes;*/
import org.jetbrains.annotations.Nullable;

/**
 * Everything a giant part can only answer per position, which on NeoForge means its block
 * extensions: a giant glass part sounds and resists like glass, not like the part block.
 */
public final class NeoForgeGiantPartBlock extends GiantPartBlock {

    public NeoForgeGiantPartBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
        Giant giant = giantOf(state, level, pos);
        return giant != null && giant.state().canHarvestBlock(level, pos, player);
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        Giant giant = giantOf(state, level, pos);
        return giant == null ? super.getSoundType(state, level, pos, entity) : giant.state().getSoundType(level, pos, entity);
    }

    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
        Giant giant = giantOf(state, level, pos);
        return giant == null ? super.getExplosionResistance(state, level, pos, explosion)
                : giant.state().getExplosionResistance(level, pos, explosion);
    }

    @Nullable
    @Override
    //? if >=1.20.5 {
    public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return puhu$pathType(state, level, pos);
    }
    //?} else {
    /*public BlockPathTypes getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return puhu$pathType(state, level, pos);
    }
    *///?}
}
