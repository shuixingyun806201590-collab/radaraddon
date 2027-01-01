package com.yourname.radaraddon.parachute;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;
import static org.junit.Assert.*;

public class EjectionReservePacketTest {
    @Test public void privateSeatAndOrdinaryPackRemainDistinct(){
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            for(int id:new int[]{0,1,127,128,99999,Integer.MAX_VALUE}){
                EjectionReservePacket.encode(new EjectionReservePacket(id),buf);
                var notification=EjectionReservePacket.decode(buf);
                assertEquals(id,notification.seatId());
                ParachutePullPacket.encode(new ParachutePullPacket(notification.seatId()),buf);
                assertEquals(id,ParachutePullPacket.decode(buf).seatId());
                assertEquals(0,buf.readableBytes());
            }
        }finally{buf.release();}
    }
}
