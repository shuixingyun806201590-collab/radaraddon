package com.yourname.radaraddon.parachute;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

/** Only the separated pilot receives the seat id. Zero ends the current free fall. */
public record EjectionReservePacket(int seatId) {
    static void send(ServerPlayer pilot,int seatId){
        ParachuteNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->pilot),new EjectionReservePacket(seatId));
    }
    static void encode(EjectionReservePacket p,FriendlyByteBuf b){b.writeVarInt(p.seatId);}
    static EjectionReservePacket decode(FriendlyByteBuf b){return new EjectionReservePacket(b.readVarInt());}

    static void handle(EjectionReservePacket p,Supplier<NetworkEvent.Context> ctx){
        ctx.get().enqueueWork(()->com.yourname.radaraddon.client.ParachuteClientEvents.reserve(p.seatId));
        ctx.get().setPacketHandled(true);
    }
}
