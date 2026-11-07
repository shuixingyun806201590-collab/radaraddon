package com.yourname.radaraddon.observer.net;

import com.yourname.radaraddon.observer.ReplayCombatBatch;
import com.yourname.radaraddon.observer.ReplayCombatEvent;
import io.netty.handler.codec.DecoderException;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Authorized 8 km observer feed. The same bounded event encoding is used in saved files. */
public record ObserverCombatPacket(String dimension,ReplayCombatBatch batch){
    private static final int MAX_BYTES=96*1024;
    public ObserverCombatPacket{
        if(dimension==null||dimension.isEmpty()||dimension.length()>128||batch==null)throw new IllegalArgumentException("invalid combat feed");
    }
    public static void encode(ObserverCombatPacket p,FriendlyByteBuf b){
        b.writeUtf(p.dimension,128);
        try{
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(DataOutputStream out=new DataOutputStream(bytes)){
                out.writeLong(p.batch.cursor());out.writeLong(p.batch.serverMillis());
                write(out,p.batch.changes());write(out,p.batch.locks());
            }
            if(bytes.size()>MAX_BYTES)throw new IllegalArgumentException("combat feed too large");
            b.writeByteArray(bytes.toByteArray());
        }catch(IOException impossible){throw new UncheckedIOException(impossible);}
    }
    private static void write(DataOutputStream out,List<ReplayCombatEvent> list)throws IOException{
        out.writeShort(list.size());for(ReplayCombatEvent event:list)event.write(out);
    }
    private static List<ReplayCombatEvent> read(DataInputStream in,int limit)throws IOException{
        int count=in.readUnsignedShort();if(count>limit)throw new IOException("event count");
        List<ReplayCombatEvent> list=new ArrayList<>(count);
        for(int i=0;i<count;i++)list.add(ReplayCombatEvent.read(in));return list;
    }
    public static ObserverCombatPacket decode(FriendlyByteBuf b){
        try{
            String dim=b.readUtf(128);
            try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(b.readByteArray(MAX_BYTES)))){
                var batch=new ReplayCombatBatch(in.readLong(),in.readLong(),read(in,ReplayCombatBatch.MAX_CHANGES),read(in,ReplayCombatBatch.MAX_LOCKS));
                if(in.read()!=-1||b.readableBytes()!=0)throw new IOException("trailing combat data");
                return new ObserverCombatPacket(dim,batch);
            }
        }catch(IOException|IllegalArgumentException|IndexOutOfBoundsException invalid){throw new DecoderException("invalid combat feed",invalid);}
    }
    public static void handle(ObserverCombatPacket p,Supplier<NetworkEvent.Context> context){
        var ctx=context.get();var connection=ctx.getNetworkManager();
        ctx.enqueueWork(()->ObserverClientBridge.acceptCombat(connection,p));ctx.setPacketHandled(true);
    }
}
