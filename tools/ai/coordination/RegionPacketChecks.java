package com.yourname.radaraddon.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import java.util.UUID;

public final class RegionPacketChecks {
    public static void main(String[] args) {
        FriendlyByteBuf buf=new FriendlyByteBuf(Unpooled.buffer());
        UUID screen=UUID.randomUUID();
        try {
            for(int source=0;source<=RegionRequest.CABIN;source++) {
                RegionRequest p=new RegionRequest(source,new BlockPos(-99,16,500),screen,source==RegionRequest.CABIN?"+unload":"enqueue",7,-9,UUID.randomUUID(),24,"T1");
                RegionRequest.encode(p,buf);
                if(!p.equals(RegionRequest.decode(buf)) || buf.isReadable())throw new AssertionError("request");
            }
            for(String op:new String[]{"fast","+fast","enter","+enter","lots"}){
                RegionRequest click=new RegionRequest(RegionRequest.RADIO,BlockPos.ZERO,screen,op,-41,5,UUID.randomUUID(),9,"F2");
                RegionRequest.encode(click,buf);
                if(!click.equals(RegionRequest.decode(buf)) || buf.isReadable())throw new AssertionError(op);
            }
            String roster=String.join(",",java.util.stream.IntStream.range(0,8).mapToObj(i->"T"+UUID.randomUUID()).toList());
            RegionRequest order=new RegionRequest(RegionRequest.RADIO,BlockPos.ZERO,screen,"advance",-50,2,UUID.randomUUID(),2,roster);
            RegionRequest.encode(order,buf);
            if(!order.equals(RegionRequest.decode(buf)) || buf.isReadable())throw new AssertionError("full selection");
            CompoundTag tag=new CompoundTag();
            tag.putUUID("task",screen);tag.putString("phase","等待区块");
            RegionSnapshot snap=new RegionSnapshot(screen,tag);
            RegionSnapshot.encode(snap,buf);
            if(!snap.equals(RegionSnapshot.decode(buf)) || buf.isReadable())throw new AssertionError("response");
            for(String op:new String[]{"survey","surveyStop"}){
                var q=new RegionRequest(RegionRequest.RADIO,BlockPos.ZERO,screen,op,-8000,7,RegionRequest.NEW,0,
                        op.equals("survey")?"4000,-233":"");
                RegionRequest.encode(q,buf);
                if(!q.equals(RegionRequest.decode(buf)) || buf.isReadable())throw new AssertionError(op);
            }
            var tiles=new net.minecraft.nbt.ListTag();
            for(int i=0;i<6;i++){
                var tile=new CompoundTag();
                tile.putInt("cx",-800+i);tile.putInt("cz",5);
                int[] surface=new int[512];
                java.util.Arrays.fill(surface,0,256,0xff447722);
                java.util.Arrays.fill(surface,256,512,-27);
                tile.putIntArray("surface",surface);
                tiles.add(tile);
            }
            var terrain=new CompoundTag();
            terrain.putString("survey","航测中");terrain.putInt("paid",859);
            terrain.putInt("count",6);terrain.putInt("total",6760);terrain.putInt("skip",0);terrain.put("tiles",tiles);
            snap=new RegionSnapshot(screen,terrain);
            RegionSnapshot.encode(snap,buf);
            int bytes=buf.readableBytes();
            if(bytes>=32768 || !snap.equals(RegionSnapshot.decode(buf)) || buf.isReadable())throw new AssertionError("survey batch");
            System.out.println("PASS survey roundtrip 6 chunks, "+bytes+" bytes");
            System.out.println("PASS request codecs including fast, enter and lots, 8-group selection and server status with UTF-8");
        } finally {buf.release();}
    }
}
