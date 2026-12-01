package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** No block address: the server resolves the selected lane from the current weapon epoch. */
public record CrewWeaponTargetPacket(long ship,long epoch,int action,Vec3 point) {
    public static final int QUERY=0,SET=1,CLEAR=2;
    public static void encode(CrewWeaponTargetPacket p,FriendlyByteBuf b) { b.writeLong(p.ship);b.writeLong(p.epoch);b.writeByte(p.action);writePoint(b,p.point); }
    public static CrewWeaponTargetPacket decode(FriendlyByteBuf b) { return new CrewWeaponTargetPacket(b.readLong(),b.readLong(),b.readUnsignedByte(),readPoint(b)); }
    static void writePoint(FriendlyByteBuf b,Vec3 p) { b.writeBoolean(p!=null);if(p!=null) { b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z); } }
    static Vec3 readPoint(FriendlyByteBuf b) { return b.readBoolean()?new Vec3(b.readDouble(),b.readDouble(),b.readDouble()):null; }
    public static void handle(CrewWeaponTargetPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->{if(c.getSender()!=null) CrewGun.weaponTarget(c.getSender(),p);});c.setPacketHandled(true);
    }
}
