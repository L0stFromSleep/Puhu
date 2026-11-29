package net.lostfromsleep.puhu.scale.building;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Config;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.giant.Giant;
import net.lostfromsleep.puhu.giant.Giants;
import net.lostfromsleep.puhu.registry.BlockRegistry;
import net.lostfromsleep.puhu.registry.GameRuleRegistry;
import net.lostfromsleep.puhu.scale.path.ScaledPathing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;

import org.jetbrains.annotations.Nullable;

/**
 * A scaled player places and breaks blocks at their own size, as cells of a carrier.
 * <p>
 * Breaking a plain block for the first time chips it into cells at the player's own scale, so
 * mining as a 1/16-size player takes away one 1/16 pixel of the block rather than the whole thing.
 */
public final class ScaledBuilding {

    public record Target(BlockPos block, int edge, int x, int y, int z) {
        public AABB box() {
            double size = 1.0 / edge;
            return new AABB(block.getX() + x * size, block.getY() + y * size, block.getZ() + z * size,
                    block.getX() + (x + 1) * size, block.getY() + (y + 1) * size, block.getZ() + (z + 1) * size);
        }
    }

    private record Dominant(BlockState state, int span) {}

    private ScaledBuilding() {
    }

    // Cells per block a player builds and mines at, or 0 at full size.
    public static int edgeFor(Player player) {
        if (!Compat.levelOf(player).getGameRules().getBoolean(GameRuleRegistry.SCALED_BUILDING)) return 0;
        float scale = ScaledPathing.bodyScale(player);
        if (scale > Config.scaledPathfindingThreshold) return 0;
        int edge = 1 << Math.round(-Math.log(scale) / Math.log(2.0));
        return Mth.clamp(edge, 2, Config.scaledBuildingMaxEdge);
    }

    // The player-sized cube a hit points into (placing) or out of (breaking).
    public static Target target(BlockHitResult hit, int edge, boolean place) {
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        Vec3 at = hit.getLocation().add(normal.scale((place ? 0.5 : -0.5) / edge));
        BlockPos block = Compat.blockPos(at);
        return new Target(block, edge, Mth.clamp(Mth.floor((at.x - block.getX()) * edge), 0, edge - 1),
                Mth.clamp(Mth.floor((at.y - block.getY()) * edge), 0, edge - 1),
                Mth.clamp(Mth.floor((at.z - block.getZ()) * edge), 0, edge - 1));
    }

    public static void register() {
        InteractionEvent.RIGHT_CLICK_BLOCK.register(ScaledBuilding::onUse);
        InteractionEvent.LEFT_CLICK_BLOCK.register(ScaledBuilding::onAttack);
    }

    private static EventResult onUse(Player player, InteractionHand hand, BlockPos pos, Direction face) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BlockItem item)) return EventResult.pass();
        int edge = edgeFor(player);
        if (edge <= 0) return EventResult.pass();

        if (player instanceof ServerPlayer server && Compat.levelOf(server) instanceof ServerLevel level) {
            // The interaction event carries no hit point; look again from the player's eyes.
            HitResult look = server.pick(Compat.reach(server), 1.0F, false);
            if (look instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
                String refused = place(server, level, hand, stack, item, hit, edge);
                if (refused != null) server.displayClientMessage(Compat.text(refused), true);
            }
        }
        return EventResult.interruptTrue();
    }

    private static EventResult onAttack(Player player, InteractionHand hand, BlockPos pos, Direction face) {
        Level level = Compat.levelOf(player);
        int edge = edgeFor(player);
        if (edge <= 0) return EventResult.pass();

        boolean carrier = level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity;
        if (!carrier && !minable(level, pos, level.getBlockState(pos))) return EventResult.pass();

        if (player instanceof ServerPlayer server && level instanceof ServerLevel serverLevel) {
            // The break packet carries no hit point; look again from the player's eyes.
            HitResult hit = server.pick(Compat.reach(server), 1.0F, false);
            if (hit instanceof BlockHitResult blockHit && blockHit.getBlockPos().equals(pos)) {
                String refused = minePixel(server, serverLevel, blockHit, edge);
                if (refused != null) server.displayClientMessage(Compat.text(refused), true);
            }
        }
        return EventResult.interruptTrue();
    }

    @Nullable
    public static String place(ServerPlayer player, ServerLevel level, InteractionHand hand, ItemStack stack,
                               BlockItem item, BlockHitResult hit, int edge) {
        if (item.getBlock() instanceof EntityBlock) return "That block can't be placed at this scale yet.";

        Target target = target(hit, edge, true);
        MiniReplicaBlockEntity carrier = carrierFor(level, target.block(), edge);
        if (carrier == null) return "No room there at your scale.";
        if (!carrier.isEditable()) return "That replica is locked; it can't be built on.";
        if (!level.getEntities((net.minecraft.world.entity.Entity) null, target.box().deflate(1.0e-6),
                entity -> entity.blocksBuilding && !entity.isSpectator()).isEmpty()) return null;

        BlockPlaceContext context = new BlockPlaceContext(player, hand, stack, hit);
        BlockState state = item.getBlock().getStateForPlacement(context);
        if (state == null) state = item.getBlock().defaultBlockState();

        if (!fill(carrier, target, state, true)) return null;
        if (!player.getAbilities().instabuild) stack.shrink(1);
        SoundType sound = state.getSoundType();
        Vec3 centre = target.box().getCenter();
        level.playSound(null, centre.x, centre.y, centre.z, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        return null;
    }

    // Removes one cell's worth from whatever the hit targets, sized to the player's own scale.
    // A plain block is chipped into cells the first time it is hit, rather than broken whole.
    @Nullable
    public static String minePixel(ServerPlayer player, ServerLevel level, BlockHitResult hit, int edge) {
        Target target = target(hit, edge, false);
        MiniReplicaBlockEntity carrier = carrierForMining(level, target.block(), edge);
        if (carrier == null) return null;
        if (!carrier.isEditable()) return "That replica is locked; it can't be mined.";
        if (carrier.cells().edge() < target.edge()) carrier.upsample(target.edge());

        int k = Math.max(1, carrier.cells().edge() / target.edge());
        Dominant removed = dominant(carrier, target, k);
        if (removed == null || !fill(carrier, target, Blocks.AIR.defaultBlockState(), false)) return null;

        if (!player.getAbilities().instabuild) {
            MiningCredit.credit(player, removed.state(), Math.pow(k, 3) / Math.pow(removed.span(), 3));
        }
        SoundType sound = removed.state().getSoundType();
        Vec3 centre = target.box().getCenter();
        double size = target.box().getXsize();
        level.playSound(null, centre.x, centre.y, centre.z, sound.getHitSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) / 4.0F, sound.getPitch() * 1.2F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, removed.state()), centre.x, centre.y, centre.z,
                3, size * 0.3, size * 0.3, size * 0.3, 0.0);
        if (carrier.cells().isEmpty()) level.removeBlock(target.block(), false);
        return null;
    }

    @Nullable
    private static MiniReplicaBlockEntity carrierFor(ServerLevel level, BlockPos pos, int edge) {
        BlockState there = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity existing) {
            if (existing.isEditable() && existing.cells().edge() < edge) existing.upsample(edge);
            return existing;
        }
        if (!Compat.canBeReplaced(there)) return null;

        level.setBlock(pos, BlockRegistry.MINI_REPLICA.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity created)) return null;
        created.beginBuild(edge, 1);
        created.setEditable(true);
        created.setDenominator(edge);
        return created;
    }

    // Converts a plain mineable block into a carrier uniformly filled with its own look, if it
    // is not one already.
    @Nullable
    private static MiniReplicaBlockEntity carrierForMining(ServerLevel level, BlockPos pos, int edge) {
        if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity existing) {
            if (existing.isEditable() && existing.cells().edge() < edge) existing.upsample(edge);
            return existing;
        }
        BlockState state = level.getBlockState(pos);
        if (!minable(level, pos, state)) return null;

        // A giant's part keeps its giant's look: its texture spans the whole giant, not one block.
        Giant giant = Giants.find(level, pos, state);
        BlockState look = giant == null ? state : giant.state();
        int span = giant == null ? edge : edge * giant.size();

        level.setBlock(pos, BlockRegistry.MINI_REPLICA.get().defaultBlockState(), 3);
        if (!(level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity created)) return null;
        created.beginBuild(edge, level.random.nextInt() | 1);
        created.setEditable(true);
        // Still one full-size block: standing on it shrinks no one.
        created.setDenominator(1);
        created.cells().fillAll(look, span);
        created.resync();
        return created;
    }

    // Plain full cubes only, the same shape a normal break already assumes. A giant's part
    // counts when its giant is a full cube; any other giant breaks whole.
    private static boolean minable(BlockGetter level, BlockPos pos, BlockState state) {
        if (Giants.isPart(state)) {
            Giant giant = Giants.find(level, pos, state);
            return giant != null && Giants.divisible(giant.state()) && giant.state().getDestroySpeed(level, pos) >= 0;
        }
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        if (state.getDestroySpeed(level, pos) < 0) return false;
        return Block.isShapeFullBlock(state.getShape(level, pos));
    }

    // Writes the target cube across however many of the carrier's cells it covers.
    private static boolean fill(MiniReplicaBlockEntity carrier, Target target, BlockState state, boolean place) {
        int k = Math.max(1, carrier.cells().edge() / target.edge());
        int count = k * k * k;
        int[] positions = new int[count * 3];
        BlockState[] states = new BlockState[count];
        // One texture across the builder-sized block's cells.
        int[] spans = new int[count];
        java.util.Arrays.fill(spans, k);
        int n = 0;
        for (int dy = 0; dy < k; dy++) {
            for (int dz = 0; dz < k; dz++) {
                for (int dx = 0; dx < k; dx++) {
                    int x = target.x() * k + dx;
                    int y = target.y() * k + dy;
                    int z = target.z() * k + dz;
                    if (place && carrier.cells().isSolid(x, y, z)) return false;
                    positions[n * 3] = x;
                    positions[n * 3 + 1] = y;
                    positions[n * 3 + 2] = z;
                    states[n++] = state;
                }
            }
        }
        carrier.editCells(positions, states, spans);
        return true;
    }

    // The state (and its span, for crediting a fair fraction of a whole block) of the first
    // non-air sub-cell found at the target, top row first.
    @Nullable
    private static Dominant dominant(MiniReplicaBlockEntity carrier, Target target, int k) {
        for (int dy = k - 1; dy >= 0; dy--) {
            for (int dz = 0; dz < k; dz++) {
                for (int dx = 0; dx < k; dx++) {
                    int x = target.x() * k + dx;
                    int y = target.y() * k + dy;
                    int z = target.z() * k + dz;
                    BlockState state = carrier.cells().get(x, y, z);
                    if (!state.isAir()) return new Dominant(state, carrier.cells().span(x, y, z));
                }
            }
        }
        return null;
    }
}
