package net.lostfromsleep.puhu.scale.building;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Config;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.lostfromsleep.puhu.registry.GameRuleRegistry;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import net.lostfromsleep.puhu.platform.PuhuPlatform;
import net.minecraft.core.Direction;

import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The other half of {@link ScaledBuilding}: a grown player places and mines at their own size.
 * Placing makes a giant block on the player's own lattice; mining takes out the whole lattice cube
 * they hit, whatever is in it - real blocks drop as usual, giant parts and mini replica cells pay
 * out their share of a block.
 */
public final class GiantBuilding {

    private GiantBuilding() {
    }

    // Blocks per edge a player builds and mines at, or 0 below giant size.
    public static int sizeFor(Player player) {
        if (!Compat.levelOf(player).getGameRules().getBoolean(GameRuleRegistry.GIANT_BUILDING)) return 0;
        float scale = ScaledPathing.bodyScale(player);
        if (scale < Config.giantBuildingThreshold) return 0;
        int size = 1 << Math.round(Math.log(scale) / Math.log(2.0));
        return Mth.clamp(size, 2, Math.min(Giants.MAX_SIZE, Integer.highestOneBit(Config.giantBuildingMaxSize)));
    }

    // The lattice cube half a giant block out from the face hit.
    public static BlockPos placeOrigin(BlockHitResult hit, int size) {
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        return Giants.origin(Compat.blockPos(hit.getLocation().add(normal.scale(size / 2.0))), size);
    }

    public static BlockPos mineOrigin(BlockPos hit, int size) {
        return Giants.origin(hit, size);
    }

    public static AABB box(BlockPos origin, int size) {
        return new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + size, origin.getY() + size, origin.getZ() + size);
    }

    public static void register() {
        InteractionEvent.RIGHT_CLICK_BLOCK.register(GiantBuilding::onUse);
        InteractionEvent.LEFT_CLICK_BLOCK.register(GiantBuilding::onAttack);
    }

    private static EventResult onUse(Player player, InteractionHand hand, BlockPos pos, Direction face) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BlockItem item)) return EventResult.pass();
        int size = sizeFor(player);
        if (size <= 0) return EventResult.pass();

        if (player instanceof ServerPlayer server && Compat.levelOf(server) instanceof ServerLevel level) {
            // The interaction event carries no hit point; look again from the player's eyes.
            HitResult look = server.pick(Compat.reach(server), 1.0F, false);
            if (look instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
                String refused = place(server, level, hand, stack, item, hit, size);
                if (refused != null) server.displayClientMessage(Compat.text(refused), true);
            }
        }
        return EventResult.interruptTrue();
    }

    private static EventResult onAttack(Player player, InteractionHand hand, BlockPos pos, Direction face) {
        int size = sizeFor(player);
        if (size <= 0) return EventResult.pass();

        if (player instanceof ServerPlayer server && Compat.levelOf(server) instanceof ServerLevel level) {
            mine(server, level, mineOrigin(pos, size), size);
        }
        return EventResult.interruptTrue();
    }

    @Nullable
    public static String place(ServerPlayer player, ServerLevel level, InteractionHand hand, ItemStack stack, BlockItem item,
                               BlockHitResult hit, int size) {
        BlockState state = item.getBlock().getStateForPlacement(new BlockPlaceContext(player, hand, stack, hit));
        if (state == null) state = item.getBlock().defaultBlockState();
        if (!Giants.canBeGiant(state)) return "That block can't be placed at this scale yet.";

        BlockPos origin = placeOrigin(hit, size);
        if (!level.getEntities((Entity) null, box(origin, size).deflate(1.0e-6),
                entity -> entity.blocksBuilding && !entity.isSpectator()).isEmpty()) return "Something is in the way.";

        // Natural ground is rough at this scale: fill round small bumps, but not half a hillside.
        int free = 0;
        for (BlockPos pos : Giants.cube(origin, size)) {
            if (freeFor(player, level, pos)) free++;
        }
        if (free * 2 < size * size * size) return "No room there at your scale.";
        if (Giants.place(level, origin, size, state, pos -> freeFor(player, level, pos)) == 0) return "No room there at your scale.";

        if (!player.getAbilities().instabuild) stack.shrink(1);
        SoundType sound = state.getSoundType();
        Vec3 centre = box(origin, size).getCenter();
        level.playSound(null, centre.x, centre.y, centre.z, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) / 2.0F * Math.min(4.0F, size / 2.0F), sound.getPitch() * 0.5F);
        return null;
    }

    private static boolean freeFor(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return Compat.canBeReplaced(level.getBlockState(pos)) && level.mayInteract(player, pos);
    }

    // Everything in the lattice cube goes, each kind of thing paying out the way it should.
    public static void mine(ServerPlayer player, ServerLevel level, BlockPos origin, int size) {
        GameType mode = player.gameMode.getGameModeForPlayer();
        boolean creative = player.getAbilities().instabuild;
        ItemStack tool = player.getMainHandItem();
        List<ItemStack> drops = new ArrayList<>();
        Map<BlockState, Double> credits = new HashMap<>();
        Set<Long> wholeGiants = new HashSet<>();
        BlockState loudest = null;
        int removed = 0;

        for (BlockPos cursor : Giants.cube(origin, size)) {
            BlockPos pos = cursor.immutable();
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof LiquidBlock) continue;
            if (player.blockActionRestricted(level, pos, mode) || !level.mayInteract(player, pos)) continue;
            Giant giant = Giants.find(level, pos, state);
            if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity carrier) {
                if (!carrier.isEditable()) continue;
            } else if ((giant == null ? state : giant.state()).getDestroySpeed(level, pos) < 0) {
                continue;
            }
            if (!PuhuPlatform.postBlockBreak(level, pos, state, player)) continue;

            if (Giants.isPart(state)) {
                if (giant != null) {
                    loudest = giant.state();
                    if (!creative && Giants.divisible(giant.state())) {
                        credits.merge(giant.state(), 1.0 / Math.pow(giant.size(), 3), Double::sum);
                    } else if (!creative && wholeGiants.add(Giants.origin(pos, giant.size()).asLong())) {
                        credits.merge(giant.state(), 1.0, Double::sum);
                    }
                }
            } else if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity carrier) {
                if (!creative) creditCells(carrier.cells(), credits);
            } else {
                loudest = state;
                if (!creative && player.hasCorrectToolForDrops(state)) {
                    drops.addAll(Block.getDrops(state, level, pos, level.getBlockEntity(pos), player, tool));
                }
            }
            if (level.removeBlock(pos, false)) removed++;
        }
        if (removed == 0) return;

        if (!creative && loudest != null) tool.mineBlock(level, loudest, origin, player);
        credits.forEach((state, fraction) -> MiningCredit.credit(player, state, fraction));
        for (ItemStack stack : merge(drops)) MiningCredit.give(player, stack);

        if (loudest == null) return;
        SoundType sound = loudest.getSoundType();
        Vec3 centre = box(origin, size).getCenter();
        level.playSound(null, centre.x, centre.y, centre.z, sound.getBreakSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) / 2.0F * Math.min(4.0F, size / 2.0F), sound.getPitch() * 0.5F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, loudest), centre.x, centre.y, centre.z,
                Math.min(200, 8 * size), size * 0.3, size * 0.3, size * 0.3, 0.1);
    }

    // Each cell is its share of the block it was cut from: span cells to an edge of that block.
    private static void creditCells(ReplicaCells cells, Map<BlockState, Double> credits) {
        int edge = cells.edge();
        int section = cells.sectionEdge();
        for (int sy = 0; sy < edge; sy += section) {
            for (int sz = 0; sz < edge; sz += section) {
                for (int sx = 0; sx < edge; sx += section) {
                    if (cells.sectionEmpty(sx, sy, sz)) continue;
                    BlockState uniform = cells.sectionUniform(sx, sy, sz);
                    if (uniform != null) {
                        credits.merge(uniform, Math.pow((double) section / cells.span(sx, sy, sz), 3), Double::sum);
                        continue;
                    }
                    for (int y = sy; y < sy + section; y++) {
                        for (int z = sz; z < sz + section; z++) {
                            for (int x = sx; x < sx + section; x++) {
                                BlockState state = cells.get(x, y, z);
                                if (!state.isAir()) credits.merge(state, 1.0 / Math.pow(cells.span(x, y, z), 3), Double::sum);
                            }
                        }
                    }
                }
            }
        }
    }

    private static List<ItemStack> merge(List<ItemStack> drops) {
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack drop : drops) {
            for (ItemStack into : merged) {
                if (drop.isEmpty()) break;
                if (!Compat.sameItem(into, drop)) continue;
                int moved = Math.min(drop.getCount(), into.getMaxStackSize() - into.getCount());
                into.grow(moved);
                drop.shrink(moved);
            }
            if (!drop.isEmpty()) merged.add(drop);
        }
        return merged;
    }
}
