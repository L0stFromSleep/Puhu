package net.lostfromsleep.puhu.commands;

import net.lostfromsleep.puhu.Compat;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.lostfromsleep.puhu.api.GiantAPI;
import net.lostfromsleep.puhu.api.ReplicaAPI;
import net.lostfromsleep.puhu.giant.Giants;
import net.lostfromsleep.puhu.scale.building.GiantBuilding;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.lostfromsleep.puhu.api.ScaleAPI;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.scale.ScaleSystem;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import dev.architectury.event.events.common.CommandRegistrationEvent;

import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.List;

// Puts every reachable piece of this mod (scale, backend, replica carriers) behind /puhu,
// for players and server admins who want it without going through gameplay triggers at all.
public final class PuhuCommand {

    private PuhuCommand() {
    }

    public static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, context, selection) -> build(dispatcher, context));
    }

    private static void build(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(Commands.literal("puhu")
                .then(Commands.literal("scale")
                        .then(Commands.literal("backend").executes(PuhuCommand::backend))
                        .then(Commands.literal("get")
                                .executes(ctx -> getSelf(ctx))
                                .then(Commands.literal("target")
                                        .requires(source -> source.hasPermission(2))
                                        .then(Commands.argument("targets", EntityArgument.entities())
                                                .executes(ctx -> getTargets(ctx, EntityArgument.getEntities(ctx, "targets"))))))
                        .then(Commands.literal("set")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("factor", FloatArgumentType.floatArg(0.0001F, 100000.0F))
                                        .executes(ctx -> setSelf(ctx, FloatArgumentType.getFloat(ctx, "factor"), 0))
                                        .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                                .executes(ctx -> setSelf(ctx, FloatArgumentType.getFloat(ctx, "factor"),
                                                        IntegerArgumentType.getInteger(ctx, "ticks")))))
                                .then(Commands.literal("target")
                                        .then(Commands.argument("targets", EntityArgument.entities())
                                                .then(Commands.argument("factor", FloatArgumentType.floatArg(0.0001F, 100000.0F))
                                                        .executes(ctx -> setTargets(ctx, EntityArgument.getEntities(ctx, "targets"),
                                                                FloatArgumentType.getFloat(ctx, "factor"), 0))
                                                        .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                                                .executes(ctx -> setTargets(ctx, EntityArgument.getEntities(ctx, "targets"),
                                                                        FloatArgumentType.getFloat(ctx, "factor"),
                                                                        IntegerArgumentType.getInteger(ctx, "ticks"))))))))
                        .then(Commands.literal("reset")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> resetSelf(ctx, 0))
                                .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                        .executes(ctx -> resetSelf(ctx, IntegerArgumentType.getInteger(ctx, "ticks"))))
                                .then(Commands.literal("target")
                                        .then(Commands.argument("targets", EntityArgument.entities())
                                                .executes(ctx -> resetTargets(ctx, EntityArgument.getEntities(ctx, "targets"), 0))
                                                .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                                        .executes(ctx -> resetTargets(ctx, EntityArgument.getEntities(ctx, "targets"),
                                                                IntegerArgumentType.getInteger(ctx, "ticks"))))))))
                .then(Commands.literal("replica")
                        .then(Commands.literal("info").executes(PuhuCommand::info))
                        .then(Commands.literal("create")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("edge", IntegerArgumentType.integer(2, 256))
                                        .executes(PuhuCommand::create))))
                .then(Commands.literal("giant")
                        .then(Commands.literal("info").executes(PuhuCommand::giantInfo))
                        .then(Commands.literal("grow")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("size", IntegerArgumentType.integer(2, Giants.MAX_SIZE))
                                        .executes(PuhuCommand::giantGrow)))
                        .then(Commands.literal("place")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("size", IntegerArgumentType.integer(2, Giants.MAX_SIZE))
                                        .then(Commands.argument("block", BlockStateArgument.block(context))
                                                .executes(PuhuCommand::giantPlace))))
                        .then(Commands.literal("remove")
                                .requires(source -> source.hasPermission(2))
                                .executes(PuhuCommand::giantRemove))));
    }

    private static int giantInfo(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockHitResult hit = lookedAt(player);
        if (hit == null) {
            ctx.getSource().sendFailure(Compat.text("Not looking at a block."));
            return 0;
        }
        GiantAPI.Info giant = GiantAPI.find(Compat.levelOf(player), hit.getBlockPos());
        if (giant == null) {
            Compat.tell(ctx.getSource(), "Not a giant block.");
            return 0;
        }
        Compat.tell(ctx.getSource(), String.format("Giant %s at %s, %dx%dx%d",
                giant.state(), giant.origin().toShortString(), giant.size(), giant.size(), giant.size()));
        return 1;
    }

    // The block looked at grows to fill its lattice cube, around anything solid already there.
    private static int giantGrow(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int size = IntegerArgumentType.getInteger(ctx, "size");
        BlockHitResult hit = lookedAt(player);
        if (!GiantAPI.isValidSize(size)) return fail(ctx, "Size must be 2, 4, 8 or 16.");
        if (hit == null || !(Compat.levelOf(player) instanceof ServerLevel level)) return fail(ctx, "Not looking at a block.");
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!GiantAPI.canBeGiant(state)) return fail(ctx, "That block can't be made giant.");
        int parts = GiantAPI.place(level, pos, size, state, spot -> spot.equals(pos) || Compat.canBeReplaced(level.getBlockState(spot)));
        if (parts == 0) return fail(ctx, "No room for a giant there.");
        Compat.tell(ctx.getSource(), "Grew " + state.getBlock().getName().getString() + " to "
                + size + "x" + size + "x" + size + " (" + parts + " blocks)");
        return parts;
    }

    private static int giantPlace(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int size = IntegerArgumentType.getInteger(ctx, "size");
        BlockState state = BlockStateArgument.getBlock(ctx, "block").getState();
        BlockHitResult hit = lookedAt(player);
        if (!GiantAPI.isValidSize(size)) return fail(ctx, "Size must be 2, 4, 8 or 16.");
        if (!GiantAPI.canBeGiant(state)) return fail(ctx, "That block can't be made giant.");
        if (hit == null || !(Compat.levelOf(player) instanceof ServerLevel level)) return fail(ctx, "Not looking at a block.");
        int parts = GiantAPI.place(level, GiantBuilding.placeOrigin(hit, size), size, state);
        if (parts == 0) return fail(ctx, "No room for a giant there.");
        Compat.tell(ctx.getSource(), "Placed a " + size + "x" + size + "x" + size + " "
                + state.getBlock().getName().getString() + " (" + parts + " blocks)");
        return parts;
    }

    private static int giantRemove(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockHitResult hit = lookedAt(player);
        if (hit == null || !(Compat.levelOf(player) instanceof ServerLevel level)) return fail(ctx, "Not looking at a block.");
        if (GiantAPI.find(level, hit.getBlockPos()) == null) return fail(ctx, "Not a giant block.");
        GiantAPI.remove(level, hit.getBlockPos());
        Compat.tell(ctx.getSource(), "Giant removed.");
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFailure(Compat.text(message));
        return 0;
    }

    private static int backend(CommandContext<CommandSourceStack> ctx) {
        Compat.tell(ctx.getSource(), "Scaling through " + ScaleAPI.backendName());
        return 1;
    }

    private static int getSelf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return getTargets(ctx, List.of(ctx.getSource().getEntityOrException()));
    }

    private static int getTargets(CommandContext<CommandSourceStack> ctx, Collection<? extends Entity> targets) {
        for (Entity entity : targets) {
            for (String line : describe(entity)) Compat.tell(ctx.getSource(), line);
        }
        return targets.size();
    }

    private static List<String> describe(Entity entity) {
        if (entity instanceof ServerPlayer player) return ScaleSystem.describe(player);
        return List.of(entity.getName().getString() + ": scale " + ScaleAPI.getCurrent(entity)
                + " (target " + ScaleAPI.getTarget(entity) + ") through " + ScaleAPI.backendName());
    }

    private static int setSelf(CommandContext<CommandSourceStack> ctx, float factor, int ticks) throws CommandSyntaxException {
        return setTargets(ctx, List.of(ctx.getSource().getEntityOrException()), factor, ticks);
    }

    private static int setTargets(CommandContext<CommandSourceStack> ctx, Collection<? extends Entity> targets, float factor, int ticks) {
        for (Entity entity : targets) ScaleAPI.setSource(entity, ScaleSystem.COMMAND, factor, ticks);
        int count = targets.size();
        Compat.tell(ctx.getSource(), "Set scale to " + factor + " for " + count + " entities");
        return count;
    }

    private static int resetSelf(CommandContext<CommandSourceStack> ctx, int ticks) throws CommandSyntaxException {
        return resetTargets(ctx, List.of(ctx.getSource().getEntityOrException()), ticks);
    }

    private static int resetTargets(CommandContext<CommandSourceStack> ctx, Collection<? extends Entity> targets, int ticks) {
        for (Entity entity : targets) ScaleAPI.clearSource(entity, ScaleSystem.COMMAND, ticks);
        int count = targets.size();
        Compat.tell(ctx.getSource(), "Reset scale for " + count + " entities");
        return count;
    }

    private static int info(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockHitResult hit = lookedAt(player);
        if (hit == null) {
            ctx.getSource().sendFailure(Compat.text("Not looking at a block."));
            return 0;
        }
        BlockPos pos = hit.getBlockPos();
        MiniReplicaBlockEntity carrier = ReplicaAPI.getCarrier(Compat.levelOf(player), pos);
        if (carrier == null) {
            Compat.tell(ctx.getSource(), "Not a mini replica.");
            return 0;
        }
        long cells = (long) carrier.cells().edge() * carrier.cells().edge() * carrier.cells().edge();
        Compat.tell(ctx.getSource(), String.format(
                "Replica at %s: edge %d, 1/%d scale, %d/%d cells filled, %s", pos.toShortString(), carrier.cells().edge(),
                carrier.denominator(), carrier.cells().filledCount(), cells, carrier.isEditable() ? "editable" : "locked"));
        return 1;
    }

    private static int create(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int edge = IntegerArgumentType.getInteger(ctx, "edge");
        BlockHitResult hit = lookedAt(player);
        if (hit == null || !(Compat.levelOf(player) instanceof ServerLevel level)) {
            ctx.getSource().sendFailure(Compat.text("Not looking at a block."));
            return 0;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState fill = level.getBlockState(pos);
        if (!GiantAPI.canBeGiant(fill)) return fail(ctx, "That block can't be made into a replica.");
        // The block looked at becomes the carrier, so it has to make way for it first.
        level.removeBlock(pos, false);
        if (ReplicaAPI.createFilled(level, pos, edge, fill) == null) {
            level.setBlock(pos, fill, 3);
            ctx.getSource().sendFailure(Compat.text("Can't make a replica there."));
            return 0;
        }
        Compat.tell(ctx.getSource(), "Replica created at " + pos.toShortString() + " (edge " + edge + ")");
        return 1;
    }

    @Nullable
    private static BlockHitResult lookedAt(ServerPlayer player) {
        HitResult hit = player.pick(Compat.reach(player), 1.0F, false);
        return hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK ? blockHit : null;
    }
}
