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
            System.out.println("PASS request codecs including fast, enter and lots, 8-group selection and server status with UTF-8");
        } finally {buf.release();}
    }
}
