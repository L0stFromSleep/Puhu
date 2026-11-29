package net.lostfromsleep.puhu.scale.building;

import net.lostfromsleep.puhu.Compat;
import dev.architectury.platform.Platform;
import dev.architectury.utils.Env;
import net.lostfromsleep.puhu.Ids;
import net.lostfromsleep.puhu.blocks.entity.MiniReplicaBlockEntity;
import net.lostfromsleep.puhu.platform.PuhuNet;
import net.lostfromsleep.puhu.platform.PuhuPlatform;
import net.lostfromsleep.puhu.platform.Tracking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.function.Consumer;

// A handful of edited cells, instead of resending a carrier's whole grid.
public final class ReplicaCellSync {

    private static final ResourceLocation CELLS = Ids.puhu("replica_cells");
    private static final ResourceLocation BULK = Ids.puhu("replica_cells_bulk");

    // A big carrier's whole grid, compressed and split: too big for a chunk packet's 2 MB cap.
    private record Bulk(BlockPos pos, int part, int parts, byte[] data) {
        void write(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);
            buf.writeVarInt(part);
            buf.writeVarInt(parts);
            buf.writeByteArray(data);
        }

        static Bulk read(FriendlyByteBuf buf) {
            return new Bulk(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(PART_BYTES + 64));
        }
    }

    private static final int PART_BYTES = 512 * 1024;
    private static final java.util.Map<BlockPos, byte[][]> ASSEMBLING = new java.util.HashMap<>();

    private ReplicaCellSync() {
    }

    // Carriers this fine send their cells beside the chunk, not inside it.
    public static boolean sentSeparately(MiniReplicaBlockEntity carrier) {
        return carrier.cells().edge() > net.lostfromsleep.puhu.replica.CarrierShapes.EXACT_EDGE;
    }

    private static void sendBulk(MiniReplicaBlockEntity carrier, Consumer<Bulk> send) {
        if (carrier.getLevel() == null) return;
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        carrier.cells().save(tag);
        byte[] bytes;
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            net.minecraft.nbt.NbtIo.writeCompressed(tag, out);
            bytes = out.toByteArray();
        } catch (java.io.IOException error) {
            return;
        }
        int parts = Math.max(1, (bytes.length + PART_BYTES - 1) / PART_BYTES);
        for (int part = 0; part < parts; part++) {
            int from = part * PART_BYTES;
            int to = Math.min(bytes.length, from + PART_BYTES);
            send.accept(new Bulk(carrier.getBlockPos(), part, parts, java.util.Arrays.copyOfRange(bytes, from, to)));
        }
    }

    public static void sendBulkToTrackers(ServerLevel level, MiniReplicaBlockEntity carrier) {
        sendBulk(carrier, bulk -> Tracking.send(level, new ChunkPos(carrier.getBlockPos()), BULK, bulk::write));
    }

    private static final java.util.Map<net.minecraft.core.BlockPos, net.lostfromsleep.puhu.replica.ReplicaCells> WAITING =
            new java.util.concurrent.ConcurrentHashMap<>();

    // Cells that arrived before their carrier did, if any.
    public static net.lostfromsleep.puhu.replica.ReplicaCells claimWaiting(net.minecraft.core.BlockPos pos) {
        return WAITING.remove(pos);
    }

    private static void receiveBulk(Bulk bulk, net.minecraft.world.level.Level level) {
        byte[][] parts = ASSEMBLING.computeIfAbsent(bulk.pos(), pos -> new byte[bulk.parts()][]);
        if (parts.length != bulk.parts()) {
            parts = new byte[bulk.parts()][];
            ASSEMBLING.put(bulk.pos(), parts);
        }
        parts[bulk.part()] = bulk.data();
        for (byte[] part : parts) {
            if (part == null) return;
        }
        ASSEMBLING.remove(bulk.pos());
        java.io.ByteArrayOutputStream whole = new java.io.ByteArrayOutputStream();
        for (byte[] part : parts) whole.writeBytes(part);
        try {
            //? if >=1.20.2 {
            net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(
                    new java.io.ByteArrayInputStream(whole.toByteArray()), net.lostfromsleep.puhu.Compat.unlimitedNbt());
            //?} else {
            /*net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(
                    new java.io.ByteArrayInputStream(whole.toByteArray()));
            *///?}
            var cells = net.lostfromsleep.puhu.replica.ReplicaCells.load(tag);
            if (level.getBlockEntity(bulk.pos()) instanceof MiniReplicaBlockEntity carrier) {
                carrier.replaceCells(cells);
            } else {
                // The cells can beat the block itself to the client; hold them until it arrives.
                if (WAITING.size() > 64) WAITING.clear();
                WAITING.put(bulk.pos().immutable(), cells);
            }
        } catch (java.io.IOException ignored) {
        }
    }

    public static void register() {
        // Only a client ever receives these; a server just has to be able to send them.
        if (Platform.getEnvironment() != Env.CLIENT) {
            PuhuNet.declareS2C(CELLS);
            PuhuNet.declareS2C(BULK);
        } else {
            PuhuNet.registerS2C(CELLS, (buf, context) -> {
                BlockPos pos = buf.readBlockPos();
                int edge = buf.readVarInt();
                int[] cells = buf.readVarIntArray();
                context.queue(() -> {
                    var level = Compat.levelOf(context.getPlayer());
                    if (level.getBlockEntity(pos) instanceof MiniReplicaBlockEntity carrier) {
                        carrier.applyRemoteEdits(edge, cells);
                    }
                });
            });
            PuhuNet.registerS2C(BULK, (buf, context) -> {
                Bulk bulk = Bulk.read(buf);
                context.queue(() -> receiveBulk(bulk, Compat.levelOf(context.getPlayer())));
            });
        }
        PuhuPlatform.onChunkSentToPlayer(ReplicaCellSync::onChunkSent);
    }

    private static void onChunkSent(ServerPlayer player, LevelChunk chunk) {
        for (var blockEntity : chunk.getBlockEntities().values()) {
            if (blockEntity instanceof MiniReplicaBlockEntity carrier && sentSeparately(carrier) && !carrier.cells().isEmpty()) {
                sendBulk(carrier, bulk -> PuhuNet.sendToPlayer(player, BULK, bulk::write));
            }
        }
    }

    public static void send(ServerLevel level, BlockPos pos, int edge, int[] cells) {
        Tracking.send(level, new ChunkPos(pos), CELLS, buf -> {
            buf.writeBlockPos(pos);
            buf.writeVarInt(edge);
            buf.writeVarIntArray(cells);
        });
    }
}
