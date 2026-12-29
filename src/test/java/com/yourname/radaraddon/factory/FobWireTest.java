package com.yourname.radaraddon.factory;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;
import static org.junit.Assert.*;

public class FobWireTest {
    @Test public void replyPreservesCapacityAndChineseReceipt(){
        var tag=new CompoundTag();
        tag.putInt("storageCap",65536);tag.putInt("zoneMask",31);
        tag.putString("status","缺补给");tag.putBoolean("autoDeploy",true);
        var reply=new FactoryNetwork.Reply(FactoryNetwork.Kind.FOB,new BlockPos(-624,72,148),tag,"已入库：燃料补给 ×2",false);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            reply.write(buf);
            assertEquals(reply,FactoryNetwork.Reply.read(buf));
            assertEquals(0,buf.readableBytes());
        }finally{buf.release();}
    }
}
