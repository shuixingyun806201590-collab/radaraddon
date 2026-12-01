package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

/** Bounded wire page, independent of the total number of mounts on the vehicle. */
public record CrewWeaponListPacket(long ship,int total,int page,String selected,Component selectedName,
                                   boolean grouped,int groupCount,List<CrewWeaponOption> entries,CrewWeaponGroupInfo groupInfo,long epoch,CrewWeaponTools tools) {
    public static final int PAGE_SIZE=8;
    public CrewWeaponListPacket(long ship,int total,int page,String selected,Component name,boolean grouped,int count,List<CrewWeaponOption> entries) {
        this(ship,total,page,selected,name,grouped,count,entries,CrewWeaponGroupInfo.EMPTY,0,CrewWeaponTools.NONE);
    }
    public CrewWeaponListPacket(long ship,int total,int page,String selected,Component name,boolean grouped,int count,List<CrewWeaponOption> entries,CrewWeaponGroupInfo groupInfo) {
        this(ship,total,page,selected,name,grouped,count,entries,groupInfo,0,CrewWeaponTools.NONE);
    }
    public CrewWeaponListPacket {
        entries=List.copyOf(entries);
        if(total<0 || page<0 || page!=page(page,total) || groupCount<0 || groupCount>total || entries.size()>PAGE_SIZE
            || entries.size()>total-page*PAGE_SIZE)
            throw new IllegalArgumentException("Invalid weapon page");
    }
    public static int page(int requested,int total) {
        return Math.max(0,Math.min(requested,Math.max(0,(total-1)/PAGE_SIZE)));
    }
    public static void encode(CrewWeaponListPacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeVarInt(p.total);b.writeVarInt(p.page);
        b.writeUtf(p.selected,CrewWeaponPacket.MAX_ID);b.writeComponent(p.selectedName);
        b.writeBoolean(p.grouped);b.writeVarInt(p.groupCount);b.writeVarInt(p.entries.size());
        for(var e:p.entries) {
            b.writeUtf(e.id(),CrewWeaponPacket.MAX_ID);b.writeComponent(e.name());b.writeBlockPos(e.offset());
            b.writeBoolean(e.active());b.writeBoolean(e.grouped());
        }
        var g=p.groupInfo;b.writeUtf(g.id(),64);b.writeUtf(g.name(),64);b.writeVarInt(g.index());b.writeVarInt(g.total());
        b.writeVarInt(g.members());b.writeVarInt(g.available());b.writeBoolean(g.sequential());b.writeLong(g.revision());
        b.writeLong(p.epoch);b.writeByte(p.tools.supported());b.writeByte(p.tools.enabled());
    }
    public static CrewWeaponListPacket decode(FriendlyByteBuf b) {
        long ship=b.readLong();int total=b.readVarInt(),page=b.readVarInt();
        String selected=b.readUtf(CrewWeaponPacket.MAX_ID);var name=b.readComponent();
        boolean grouped=b.readBoolean();int groupCount=b.readVarInt(),n=b.readVarInt();
        if(n<0 || n>PAGE_SIZE) throw new IllegalArgumentException("Oversized weapon page");
        var entries=new ArrayList<CrewWeaponOption>(n);
        for(int i=0;i<n;i++) entries.add(new CrewWeaponOption(b.readUtf(CrewWeaponPacket.MAX_ID),b.readComponent(),b.readBlockPos(),b.readBoolean(),b.readBoolean()));
        var group=new CrewWeaponGroupInfo(b.readUtf(64),b.readUtf(64),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readLong());
        return new CrewWeaponListPacket(ship,total,page,selected,name,grouped,groupCount,entries,group,b.readLong(),new CrewWeaponTools(b.readUnsignedByte(),b.readUnsignedByte()));
    }
    public static void handle(CrewWeaponListPacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();
        c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewWeaponsClient.receive(p)));
        c.setPacketHandled(true);
    }
}
