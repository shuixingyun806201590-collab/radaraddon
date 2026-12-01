package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Only ids from a current server radar page may be selected. No client positions/ranges are accepted. */
public record CrewRadarActionPacket(long ship,long epoch,long revision,int action,long target,int page) {
    public static final int QUERY=0,SELECT=1,NEXT=2,LOCK=3,UNLOCK=4,NEXT_ANTENNA=5;
    public static void encode(CrewRadarActionPacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeLong(p.epoch);b.writeLong(p.revision);b.writeByte(p.action);b.writeLong(p.target);b.writeVarInt(p.page);
    }
    public static CrewRadarActionPacket decode(FriendlyByteBuf b) {
        return new CrewRadarActionPacket(b.readLong(),b.readLong(),b.readLong(),b.readUnsignedByte(),b.readLong(),b.readVarInt());
    }
    public static void handle(CrewRadarActionPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->{if(c.getSender()!=null) CrewRadar.action(c.getSender(),p);});c.setPacketHandled(true);
    }
}
