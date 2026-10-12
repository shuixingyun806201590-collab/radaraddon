package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：进游戏 / 远距时请求服务端下发附近船占用快照。 */
public final class RequestShipLodOccupancyPacket {

    public RequestShipLodOccupancyPacket() {}

    public static void encode(RequestShipLodOccupancyPacket p, FriendlyByteBuf buf) {}

    public static RequestShipLodOccupancyPacket decode(FriendlyByteBuf buf) {
        return new RequestShipLodOccupancyPacket();
    }

    public static void handle(RequestShipLodOccupancyPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp != null) {
                com.yourname.radaraddon.server.ShipLodOccupancyServer.syncToPlayer(sp, true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
