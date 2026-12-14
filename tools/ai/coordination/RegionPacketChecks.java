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
            for(int source=0;source<=2;source++) {
                RegionRequest p=new RegionRequest(source,new BlockPos(-99,16,500),screen,"enqueue",7,-9,UUID.randomUUID(),24,"T1");
                RegionRequest.encode(p,buf);
                if(!p.equals(RegionRequest.decode(buf)) || buf.isReadable())throw new AssertionError("request");
            }
            CompoundTag tag=new CompoundTag();
            tag.putUUID("task",screen);tag.putString("phase","等待区块");
            RegionSnapshot snap=new RegionSnapshot(screen,tag);
            RegionSnapshot.encode(snap,buf);
            if(!snap.equals(RegionSnapshot.decode(buf)) || buf.isReadable())throw new AssertionError("response");
            System.out.println("PASS 3 client request codecs and server status with UTF-8");
        } finally {buf.release();}
    }
}
