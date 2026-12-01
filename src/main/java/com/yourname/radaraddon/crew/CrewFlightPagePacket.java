package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

public record CrewFlightPagePacket(long ship,long request,int page,int total,List<CrewFlightOption> entries) {
    public static final int PAGE_SIZE=6;
    public CrewFlightPagePacket { entries=List.copyOf(entries);if(total<0||page<0||page>lastPage(total)||entries.size()>PAGE_SIZE||entries.size()>total-page*PAGE_SIZE)throw new IllegalArgumentException("Invalid flight page"); }
    public static int lastPage(int total){return total<=0?0:(total-1)/PAGE_SIZE;}
    public static void encode(CrewFlightPagePacket p,FriendlyByteBuf b){
        b.writeLong(p.ship);b.writeLong(p.request);b.writeVarInt(p.page);b.writeVarInt(p.total);b.writeVarInt(p.entries.size());
        for(var v:p.entries){b.writeUUID(v.id());b.writeComponent(v.name());b.writeDouble(v.distance());b.writeDouble(v.speed());b.writeByte(v.status());}
    }
    public static CrewFlightPagePacket decode(FriendlyByteBuf b){
        long ship=b.readLong(),request=b.readLong();int page=b.readVarInt(),total=b.readVarInt(),size=b.readVarInt();
        if(size<0||size>PAGE_SIZE)throw new IllegalArgumentException("Invalid flight page size");
        var rows=new ArrayList<CrewFlightOption>();for(int i=0;i<size;i++)rows.add(new CrewFlightOption(b.readUUID(),b.readComponent(),b.readDouble(),b.readDouble(),b.readUnsignedByte()));
        return new CrewFlightPagePacket(ship,request,page,total,rows);
    }
    public static void handle(CrewFlightPagePacket p,Supplier<NetworkEvent.Context> ctx){var c=ctx.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.crew.client.CrewFlightClient.receive(p)));c.setPacketHandled(true);}
}
