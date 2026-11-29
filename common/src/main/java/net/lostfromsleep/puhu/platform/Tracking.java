package net.lostfromsleep.puhu.platform;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * "Everyone who can see this chunk", without a loader's packet distributor. Vanilla keeps the real
 * tracking set private, so this is the view-distance test it amounts to.
 */
public final class Tracking {

    private Tracking() {
    }

    public static List<ServerPlayer> watching(ServerLevel level, ChunkPos chunk) {
        int view = level.getServer().getPlayerList().getViewDistance() + 1;
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (player.chunkPosition().getChessboardDistance(chunk) <= view) out.add(player);
        }
        return out;
    }

    public static void send(ServerLevel level, ChunkPos chunk, ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        PuhuNet.sendToPlayers(watching(level, chunk), level, id, writer);
    }
}
