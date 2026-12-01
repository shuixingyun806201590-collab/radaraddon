package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Intent only; no client-provided weapon address, seeker type or target. */
public record CrewWeaponProfilePacket(long ship,long epoch,int action,int choice) {
    public static final int QUERY=0,SET=1;
    public static void encode(CrewWeaponProfilePacket p,FriendlyByteBuf b) { b.writeLong(p.ship);b.writeLong(p.epoch);b.writeByte(p.action);b.writeByte(p.choice); }
    public static CrewWeaponProfilePacket decode(FriendlyByteBuf b) { return new CrewWeaponProfilePacket(b.readLong(),b.readLong(),b.readUnsignedByte(),b.readUnsignedByte()); }
    public static void handle(CrewWeaponProfilePacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->{if(c.getSender()!=null) CrewGun.weaponProfile(c.getSender(),p);});c.setPacketHandled(true);
    }
}
