package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

public record CrewFlightPacket(long ship,long request,int action,int page,UUID selected) {
    public static final int QUERY=0,WATCH=1,NEXT=2,PREVIOUS=3,PULSE=4,STOP=5;
    public static void encode(CrewFlightPacket p,FriendlyByteBuf b){b.writeLong(p.ship);b.writeLong(p.request);b.writeByte(p.action);b.writeVarInt(p.page);b.writeUUID(p.selected);}
    public static CrewFlightPacket decode(FriendlyByteBuf b){return new CrewFlightPacket(b.readLong(),b.readLong(),b.readUnsignedByte(),b.readVarInt(),b.readUUID());}
    public static void handle(CrewFlightPacket p,Supplier<NetworkEvent.Context> ctx){var c=ctx.get();c.enqueueWork(()->CrewFlights.handle(c.getSender(),p));c.setPacketHandled(true);}
}
