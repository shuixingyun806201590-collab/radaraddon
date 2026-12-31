package com.yourname.radaraddon.network;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SoldierFlashPacketTest {
    @Test void boundedEnvelopeRoundTripsAndRejectsGarbage() {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (float strength : new float[]{.01f,.18f,.65f,1f}) {
                var packet = new SoldierFlashPacket(strength,120);
                buf.clear();
                SoldierFlashPacket.encode(packet,buf);
                assertEquals(5,buf.readableBytes());
                assertEquals(packet,SoldierFlashPacket.decode(buf));
            }
            assertThrows(DecoderException.class,()->SoldierFlashPacket.decode(buf));
            buf.writeLong(0);
            assertThrows(DecoderException.class,()->SoldierFlashPacket.decode(buf));
            for(float bad : new float[]{Float.NaN,Float.POSITIVE_INFINITY,0,-1,1.01f})
                assertThrows(IllegalArgumentException.class,()->new SoldierFlashPacket(bad,90));
            for(int bad : new int[]{0,-1,121,255})
                assertThrows(IllegalArgumentException.class,()->new SoldierFlashPacket(.5f,bad));
        } finally {
            buf.release();
        }
    }
}
