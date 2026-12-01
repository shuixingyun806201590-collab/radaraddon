package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

/** Bounded transfer, unlimited total members. No sensor is enabled by requesting a page. */
public record CrewWeaponMemberPagePacket(long ship,long epoch,int total,int page,List<CrewWeaponMember> entries) {
    public static final int PAGE_SIZE=4;
    public CrewWeaponMemberPagePacket { entries=List.copyOf(entries);if(entries.size()>PAGE_SIZE)throw new IllegalArgumentException("member page"); }
    public static int page(int requested,int total) { return Math.max(0,Math.min(requested,Math.max(0,total-1)/PAGE_SIZE)); }
    public static void encode(CrewWeaponMemberPagePacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeLong(p.epoch);b.writeVarInt(p.total);b.writeVarInt(p.page);b.writeVarInt(p.entries.size());
        for(var m:p.entries) {
            b.writeUtf(m.id(),CrewWeaponPacket.MAX_ID);b.writeComponent(m.name());b.writeVarInt(m.flags());b.writeVarInt(m.reason());
            b.writeVarInt(m.ap());b.writeVarInt(m.he());b.writeVarInt(m.cartridges());var s=m.sensor();
            b.writeByte(s.family());b.writeBoolean(s.enabled());b.writeVarInt(s.state());b.writeFloat(s.signal());b.writeVarInt(s.contacts());
        }
    }
    public static CrewWeaponMemberPagePacket decode(FriendlyByteBuf b) {
        long ship=b.readLong(),epoch=b.readLong();int total=b.readVarInt(),page=b.readVarInt(),count=b.readVarInt();
        if(total<0 || page!=page(page,total) || count<0 || count>PAGE_SIZE || count>total-(long)page*PAGE_SIZE)throw new IllegalArgumentException("member page");
        var entries=new ArrayList<CrewWeaponMember>(count);
        for(int i=0;i<count;i++)entries.add(new CrewWeaponMember(b.readUtf(CrewWeaponPacket.MAX_ID),b.readComponent(),b.readVarInt(),b.readVarInt(),
            b.readVarInt(),b.readVarInt(),b.readVarInt(),new CrewWeaponSensorState(b.readUnsignedByte(),b.readBoolean(),b.readVarInt(),b.readFloat(),b.readVarInt())));
        return new CrewWeaponMemberPagePacket(ship,epoch,total,page,entries);
    }
    public static void handle(CrewWeaponMemberPagePacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->com.yourname.radaraddon.network.SafeClientDispatch.run(
            "com.yourname.radaraddon.crew.client.CrewWeaponMembersScreen","receive",CrewWeaponMemberPagePacket.class,p));c.setPacketHandled(true);
    }
}
