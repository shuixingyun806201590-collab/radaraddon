package com.yourname.radaraddon.weaponecho;

import com.yourname.radaraddon.munition.runtime.net.MunitionClientBridge;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

public record WeaponEchoPacket(ResourceLocation dimension,long tick,List<? extends WeaponEchoPose> rows,List<UUID> removed) {
    public WeaponEchoPacket{
        rows=List.copyOf(rows);removed=List.copyOf(removed);
        if(rows.size()>WeaponEchoPolicy.MAX_BATCH||removed.size()>WeaponEchoPolicy.MAX_BATCH||dimension==null||tick<0)
            throw new IllegalArgumentException("invalid echo batch");
    }
    public static void encode(WeaponEchoPacket p,FriendlyByteBuf b){
        b.writeResourceLocation(p.dimension);b.writeLong(p.tick);b.writeVarInt(p.rows.size());
        for(var row:p.rows){
            if(!row.valid())throw new IllegalArgumentException("invalid echo row");
            b.writeUUID(row.id());b.writeVarInt(row.typeId());b.writeDouble(row.x());b.writeDouble(row.y());b.writeDouble(row.z());
            b.writeFloat(row.vx());b.writeFloat(row.vy());b.writeFloat(row.vz());b.writeFloat(row.yRot());b.writeFloat(row.xRot());b.writeByte(row.flags());
            b.writeByte(row.whistleTier());
        }
        b.writeVarInt(p.removed.size());for(UUID id:p.removed)b.writeUUID(id);
    }
    private static int count(FriendlyByteBuf b){int n=b.readVarInt();if(n<0||n>WeaponEchoPolicy.MAX_BATCH)throw new DecoderException("echo count");return n;}
    public static WeaponEchoPacket decode(FriendlyByteBuf b){
        var dimension=b.readResourceLocation();long tick=b.readLong();
        int n=count(b);ArrayList<WeaponEchoRow> rows=new ArrayList<>(n);HashSet<UUID> ids=new HashSet<>();
        for(int i=0;i<n;i++){
            var row=new WeaponEchoRow(b.readUUID(),b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble(),
                    b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),(byte)b.readUnsignedByte(),(byte)b.readUnsignedByte());
            if(!row.valid()||!ids.add(row.id()))throw new DecoderException("invalid echo row");rows.add(row);
        }
        int m=count(b);ArrayList<UUID> removed=new ArrayList<>(m);
        for(int i=0;i<m;i++){UUID id=b.readUUID();if(!ids.add(id))throw new DecoderException("duplicate echo id");removed.add(id);}
        if(tick<0)throw new DecoderException("invalid echo tick");
        return new WeaponEchoPacket(dimension,tick,rows,removed);
    }
    public static void handle(WeaponEchoPacket p,Supplier<NetworkEvent.Context> context){
        var c=context.get();c.enqueueWork(()->MunitionClientBridge.acceptEcho(p));c.setPacketHandled(true);
    }
}
