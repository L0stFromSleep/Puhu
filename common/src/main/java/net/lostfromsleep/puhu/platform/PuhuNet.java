package net.lostfromsleep.puhu.platform;

import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Packets as an id and a buffer. 1.20.5 introduced {@code CustomPacketPayload} and
 * {@code StreamCodec} and made the buffer registry-aware, none of which exists on 1.20.1, so this
 * is the shape both versions of Architectury share. Writers and readers see a plain
 * {@code FriendlyByteBuf}, which the registry-aware one extends.
 */
public final class PuhuNet {

    private PuhuNet() {
    }

    /**
     * Declares a packet this side only ever sends. From 1.20.5 Architectury wraps a raw buffer in a
     * payload type and will not send one it has never been told about; before that, sending by id
     * needs no declaration.
     */
    public static void declareS2C(ResourceLocation id) {
        //? if >=1.20.5 {
        NetworkManager.registerS2CPayloadType(id);
        //?}
    }

    public static void registerS2C(ResourceLocation id,
                                   BiConsumer<FriendlyByteBuf, NetworkManager.PacketContext> handler) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, id, (buf, context) -> handler.accept(buf, context));
    }

    public static void sendToPlayer(ServerPlayer player, ResourceLocation id, Consumer<FriendlyByteBuf> writer) {
        //? if >=1.20.5 {
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        //?} else
        /*var buf = new FriendlyByteBuf(Unpooled.buffer());*/
        writer.accept(buf);
        NetworkManager.sendToPlayer(player, id, buf);
    }

    public static void sendToPlayers(List<ServerPlayer> players, ServerLevel level, ResourceLocation id,
                                     Consumer<FriendlyByteBuf> writer) {
        if (players.isEmpty()) return;
        //? if >=1.20.5 {
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        //?} else
        /*var buf = new FriendlyByteBuf(Unpooled.buffer());*/
        writer.accept(buf);
        NetworkManager.sendToPlayers(players, id, buf);
    }
}
