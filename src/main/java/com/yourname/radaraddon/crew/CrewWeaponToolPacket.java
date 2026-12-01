package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Selected-weapon operation; the server resolves the actual mount and refuses an old weapon epoch. */
public record CrewWeaponToolPacket(long ship,long epoch,int action) {
    public static void encode(CrewWeaponToolPacket p,FriendlyByteBuf b) { b.writeLong(p.ship);b.writeLong(p.epoch);b.writeByte(p.action); }
    public static CrewWeaponToolPacket decode(FriendlyByteBuf b) { return new CrewWeaponToolPacket(b.readLong(),b.readLong(),b.readUnsignedByte()); }
    public static void handle(CrewWeaponToolPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->{if(c.getSender()!=null) CrewGun.weaponTool(c.getSender(),p);});c.setPacketHandled(true);
    }
}
