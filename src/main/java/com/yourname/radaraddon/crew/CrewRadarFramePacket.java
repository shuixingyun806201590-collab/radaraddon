package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

/** Bounded page; no fixed cap on vehicle antennas or observed contacts. */
public record CrewRadarFramePacket(long ship,long epoch,long revision,int state,String antenna,int antennaCount,
    int range,int phase,long selected,long locked,int total,int page,List<CrewRadarOption> entries) {
    public static final int PAGE_SIZE=7;
    public static final int NONE=0,OFF=1,BUSY=2,NO_FEED=3,ACTIVE=4,JAMMED=5,FLOODED=6,UNAVAILABLE=7;
    public CrewRadarFramePacket {
        entries=List.copyOf(entries);
        if(state<0 || state>UNAVAILABLE || phase<0 || phase>CrewRadarMemory.COASTING || antenna.length()>64
            || antennaCount<0 || range<0 || total<0 || page!=page(page,total) || entries.size()>PAGE_SIZE || entries.size()>total-page*PAGE_SIZE)
            throw new IllegalArgumentException("Invalid radar page");
    }
    public static int page(int requested,int total) { return Math.max(0,Math.min(requested,Math.max(0,(total-1)/PAGE_SIZE))); }
    public static void encode(CrewRadarFramePacket p,FriendlyByteBuf b) {
        b.writeLong(p.ship);b.writeLong(p.epoch);b.writeLong(p.revision);b.writeByte(p.state);b.writeUtf(p.antenna,64);
        b.writeVarInt(p.antennaCount);b.writeVarInt(p.range);b.writeByte(p.phase);b.writeLong(p.selected);b.writeLong(p.locked);
        b.writeVarInt(p.total);b.writeVarInt(p.page);b.writeVarInt(p.entries.size());
        for(var e:p.entries) { b.writeLong(e.id());b.writeFloat(e.distance());b.writeFloat(e.bearing());b.writeFloat(e.altitude());b.writeFloat(e.speed());b.writeVarInt(e.age());b.writeBoolean(e.friend()); }
    }
    public static CrewRadarFramePacket decode(FriendlyByteBuf b) {
        long ship=b.readLong(),epoch=b.readLong(),rev=b.readLong();int state=b.readUnsignedByte();String ant=b.readUtf(64);
        int ants=b.readVarInt(),range=b.readVarInt(),phase=b.readUnsignedByte();long selected=b.readLong(),locked=b.readLong();
        int total=b.readVarInt(),page=b.readVarInt(),n=b.readVarInt();
        if(n<0 || n>PAGE_SIZE) throw new IllegalArgumentException("Oversized radar page");
        var rows=new ArrayList<CrewRadarOption>(n);
        for(int i=0;i<n;i++) rows.add(new CrewRadarOption(b.readLong(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readVarInt(),b.readBoolean()));
        return new CrewRadarFramePacket(ship,epoch,rev,state,ant,ants,range,phase,selected,locked,total,page,rows);
    }
    public static void handle(CrewRadarFramePacket p,Supplier<NetworkEvent.Context> ctx) {
        var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewRadarClient.receive(p)));c.setPacketHandled(true);
    }
}
