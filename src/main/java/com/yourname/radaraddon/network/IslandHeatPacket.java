package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vs2.IslandHotspot;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

public record IslandHeatPacket(long shipId,long token,int ticks,boolean limited,List<IslandHotspot> spots) {
    public IslandHeatPacket {
        if(shipId<=0 || token<=0 || ticks<1 || ticks>100 || spots.size()>IslandHotspot.MAX)
            throw new IllegalArgumentException("Invalid heat snapshot");
        spots=List.copyOf(spots);
    }

    public boolean send(ServerPlayer player) { return IslandProfileChannel.send(player,this); }

    public static void encode(IslandHeatPacket packet,FriendlyByteBuf b) {
        b.writeVarLong(packet.shipId);
        b.writeVarLong(packet.token);
        b.writeByte(packet.ticks);
        b.writeBoolean(packet.limited);
        b.writeByte(packet.spots.size());
        for(var h:packet.spots) {
            // Shipyard coordinates can exceed the packed BlockPos range.
            b.writeInt(h.pos().getX()).writeInt(h.pos().getY()).writeInt(h.pos().getZ());
            b.writeVarInt(h.blockId());
            b.writeVarLong(h.totalNs());
            b.writeByte(h.tier());
        }
    }

    public static IslandHeatPacket decode(FriendlyByteBuf b) {
        long id=b.readVarLong(),token=b.readVarLong();
        int ticks=b.readUnsignedByte();
        boolean limited=b.readBoolean();
        int count=b.readUnsignedByte();
        if(count>IslandHotspot.MAX) throw new IllegalArgumentException("Too many hotspots");
        List<IslandHotspot> spots=new ArrayList<>(count);
        for(int i=0;i<count;i++) {
            var pos=new BlockPos(b.readInt(),b.readInt(),b.readInt());
            int block=b.readVarInt();
            long ns=b.readVarLong();
            int tier=b.readUnsignedByte();
            if(block<0 || ns<=0 || tier<1 || tier>3) throw new IllegalArgumentException("Invalid hotspot");
            spots.add(new IslandHotspot(pos,block,ns,tier));
        }
        return new IslandHeatPacket(id,token,ticks,limited,spots);
    }
}
