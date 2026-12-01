package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Member IDs come from the server's actual held inventory; clients send no source or target coordinates. */
public record CrewWeaponMemberPacket(long ship,long epoch,int action,String id,int page) {
    public static final int QUERY=0,IR=1,ARM_CYCLE=2,ARM_CLEAR=3;
    public static void encode(CrewWeaponMemberPacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeLong(p.epoch);b.writeByte(p.action);b.writeUtf(p.id,CrewWeaponPacket.MAX_ID);b.writeVarInt(p.page);
    }
    public static CrewWeaponMemberPacket decode(FriendlyByteBuf b) {
        return new CrewWeaponMemberPacket(b.readLong(),b.readLong(),b.readUnsignedByte(),b.readUtf(CrewWeaponPacket.MAX_ID),b.readVarInt());
    }
    public static void handle(CrewWeaponMemberPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->{if(c.getSender()!=null)CrewGun.weaponMember(c.getSender(),p);});c.setPacketHandled(true);
    }
}
