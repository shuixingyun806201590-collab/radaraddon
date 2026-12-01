package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** An operation on the server-selected weapon, never a client emitter/ship/address. */
public record CrewArmActionPacket(long ship,long epoch,int action) {
    public static final int QUERY=0,CYCLE=1,CLEAR=2;
    public static void encode(CrewArmActionPacket p,FriendlyByteBuf b){b.writeLong(p.ship);b.writeLong(p.epoch);b.writeVarInt(p.action);}
    public static CrewArmActionPacket decode(FriendlyByteBuf b){return new CrewArmActionPacket(b.readLong(),b.readLong(),b.readVarInt());}
    public static void handle(CrewArmActionPacket p,Supplier<NetworkEvent.Context> ctx){var c=ctx.get();c.enqueueWork(()->{if(c.getSender()!=null)CrewGun.armAction(c.getSender(),p);});c.setPacketHandled(true);}
}
