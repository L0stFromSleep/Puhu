package net.lostfromsleep.puhu.fabric;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.lostfromsleep.puhu.api.ReplicaAPI;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.replica.ReplicaCells;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A screenshot harness, not a feature: with {@code -Dpuhu.scenes=true} it adds /puhuscene, which
 * carves a carrier's cells straight through {@link ReplicaAPI} so a staged interior can be built
 * without a player mining it by hand. Does nothing without that property.
 */
public final class PuhuSceneBuilder {

    private PuhuSceneBuilder() {
    }

    public static void register() {
        if (!Boolean.getBoolean("puhu.scenes")) return;
        CommandRegistrationEvent.EVENT.register((dispatcher, context, selection) ->
                dispatcher.register(Commands.literal("puhuscene")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("hollow")
                                .then(Commands.argument("at", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                        .then(Commands.argument("edge", IntegerArgumentType.integer(8, 64))
                                                .executes(ctx -> build(ctx.getSource(),
                                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(ctx, "at"),
                                                        IntegerArgumentType.getInteger(ctx, "edge"), false)))))
                        .then(Commands.literal("stairs")
                                .then(Commands.argument("at", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                        .then(Commands.argument("edge", IntegerArgumentType.integer(8, 64))
                                                .executes(ctx -> build(ctx.getSource(),
                                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(ctx, "at"),
                                                        IntegerArgumentType.getInteger(ctx, "edge"), true)))))));
    }

    private static int build(net.minecraft.commands.CommandSourceStack source, BlockPos pos, int edge, boolean stairs) {
        ServerLevel level = source.getLevel();
        // A carrier only replaces a replaceable block, so clear the spot first.
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        MiniReplicaBlockEntity carrier = ReplicaAPI.createFilled(level, pos, edge, Blocks.STONE_BRICKS.defaultBlockState());
        if (carrier == null) {
            System.out.println("[PuhuScene] no carrier at " + pos);
            return 0;
        }

        ReplicaCells cells = carrier.cells();
        int before = cells.filledCount();
        if (stairs) carveStairs(cells, edge);
        else carveRoom(cells, edge);
        carrier.resync();
        int after = cells.filledCount();
        System.out.println("[PuhuScene] " + (stairs ? "stairs" : "hollow") + " at " + pos
                + " edge=" + edge + " filled " + before + " -> " + after
                + " (of " + ((long) edge * edge * edge) + ")");
        return 1;
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState LAMP = Blocks.SEA_LANTERN.defaultBlockState();
    private static final BlockState FLOOR = Blocks.POLISHED_ANDESITE.defaultBlockState();

    /** A room with a doorway, a window and a lit ceiling, inside one block. */
    private static void carveRoom(ReplicaCells cells, int edge) {
        int wall = Math.max(1, edge / 8);
        for (int y = wall; y < edge - wall; y++) {
            for (int z = wall; z < edge - wall; z++) {
                for (int x = wall; x < edge - wall; x++) cells.set(x, y, z, AIR);
            }
        }
        // floor, and lamps set into the ceiling
        for (int z = wall; z < edge - wall; z++) {
            for (int x = wall; x < edge - wall; x++) cells.set(x, wall, z, FLOOR);
        }
        int mid = edge / 2;
        cells.set(mid, edge - wall - 1, mid, LAMP);
        cells.set(mid - 3, edge - wall - 1, mid - 3, LAMP);
        cells.set(mid + 3, edge - wall - 1, mid + 3, LAMP);

        // a doorway out of the -Z face and a window on +X
        int doorW = Math.max(2, edge / 8);
        for (int y = wall; y < wall + edge / 3; y++) {
            for (int x = mid - doorW / 2; x <= mid + doorW / 2; x++) {
                for (int z = 0; z <= wall; z++) cells.set(x, y, z, AIR);
            }
        }
        for (int y = mid - 2; y <= mid + 2; y++) {
            for (int z = mid - 3; z <= mid + 3; z++) {
                for (int x = edge - wall - 1; x < edge; x++) cells.set(x, y, z, AIR);
            }
        }
    }

    /** A stairwell carved down through one block, with a quarter cut away so it reads from outside. */
    private static void carveStairs(ReplicaCells cells, int edge) {
        int half = edge / 2;
        // take out the near quarter, top to bottom: a cutaway through the block
        for (int y = 1; y < edge; y++) {
            for (int z = 0; z < half; z++) {
                for (int x = half; x < edge; x++) cells.set(x, y, z, AIR);
            }
        }
        // hollow the rest of the interior so the stair has somewhere to wind
        for (int y = 1; y < edge - 1; y++) {
            for (int z = 1; z < edge - 1; z++) {
                for (int x = 1; x < edge - 1; x++) cells.set(x, y, z, AIR);
            }
        }
        // a square spiral of treads hugging the walls, two cells deep
        int ring = edge - 2;
        int y = edge - 2;
        int side = 0;
        int along = 1;
        while (y > 1) {
            for (int w = 0; w < 2 && y > 1; w++) {
                int a = Math.min(ring, along + w);
                switch (side) {
                    case 0 -> { cells.set(a, y, 1, FLOOR); cells.set(a, y, 2, FLOOR); }
                    case 1 -> { cells.set(ring, y, a, FLOOR); cells.set(ring - 1, y, a, FLOOR); }
                    case 2 -> { cells.set(ring + 1 - a, y, ring, FLOOR); cells.set(ring + 1 - a, y, ring - 1, FLOOR); }
                    default -> { cells.set(1, y, ring + 1 - a, FLOOR); cells.set(2, y, ring + 1 - a, FLOOR); }
                }
            }
            along += 2;
            if (along >= ring) { along = 1; side = (side + 1) % 4; }
            y--;
        }
        for (int z = 1; z < edge - 1; z++) {
            for (int x = 1; x < edge - 1; x++) cells.set(x, 1, z, FLOOR);
        }
        cells.set(2, 3, edge - 3, LAMP);
        cells.set(edge - 3, edge / 2, edge - 3, LAMP);
    }
}
