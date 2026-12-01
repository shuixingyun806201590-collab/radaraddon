package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Crew weapon selection intent, checked against the current server-side inventory and seat. */
public record CrewWeaponPacket(long ship, int action, String id, int page,String group,long revision) {
    public static final int QUERY=0, SELECT=1, NEXT=2, TOGGLE_GROUP=3, USE_GROUP=4;
    public static final int CREATE_GROUP=5, DELETE_GROUP=6, RENAME_GROUP=7, PREV_GROUP=8, NEXT_GROUP=9, TOGGLE_MODE=10, CLEAR_GROUP=11;
    public static final int MAX_ID=160;
    public CrewWeaponPacket(long ship,int action,String id,int page) { this(ship,action,id,page,"",0); }
    public static void encode(CrewWeaponPacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship); b.writeByte(p.action); b.writeUtf(p.id,MAX_ID); b.writeVarInt(p.page);
        b.writeUtf(p.group,64);b.writeLong(p.revision);
    }
    public static CrewWeaponPacket decode(FriendlyByteBuf b) {
        return new CrewWeaponPacket(b.readLong(),b.readUnsignedByte(),b.readUtf(MAX_ID),b.readVarInt(),b.readUtf(64),b.readLong());
    }
    public static void handle(CrewWeaponPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();
        c.enqueueWork(()->{ if(c.getSender()!=null) CrewGun.weapon(c.getSender(),p); });
        c.setPacketHandled(true);
    }
}
