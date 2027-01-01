package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhPoiDemandPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.*;

public class DhRoadDemandTest {
    private static DhPoiDemandPacket wire(DhPoiDemandPacket packet) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhPoiDemandPacket.encode(packet,buffer);
            assertEquals(7,buffer.readableBytes());
            var decoded=DhPoiDemandPacket.decode(buffer);
            assertEquals(0,buffer.readableBytes());
            assertEquals(packet,decoded);
            return decoded;
        } finally {
            buffer.release();
        }
    }

    @Test public void switchingTerrainModesUpdatesTheLeaseImmediatelyAndPreservesHeartbeat() {
        var lease=new DhPoiClientLease();
        Object connection=new Object(), world=new Object();
        assertEquals(new DhPoiDemandPacket(true,2048,false),wire(lease.tick(connection,world,true,true,2048)));
        assertNull(lease.tick(connection,world,true,true,2048,false));
        var roads=new DhPoiDemandPacket(true,2048,true);
        assertEquals(roads,wire(lease.tick(connection,world,true,true,2048,true)));
        for(int i=1;i<DhPoiClientLease.HEARTBEAT_TICKS;i++)
            assertNull(lease.tick(connection,world,true,true,2048,true));
        assertEquals(roads,wire(lease.tick(connection,world,true,true,2048,true)));
        assertEquals(new DhPoiDemandPacket(true,2048,false),wire(lease.tick(connection,world,true,true,2048,false)));
        assertEquals(new DhPoiDemandPacket(false,2048),wire(lease.tick(connection,world,true,false,2048,false)));
        assertFalse(lease.advertised());
        assertNull(lease.tick(connection,world,true,false,2048,false));
    }

    @Test public void disconnectWorldChangeAndBadRadiusNeverRetainAnOldSubscription() {
        var lease=new DhPoiClientLease();
        Object connection=new Object(), world=new Object();
        assertNull(lease.tick(connection,world,false,true,4096,true));
        assertTrue(lease.tick(connection,world,true,true,4096,true).roadsOnly());
        assertTrue(lease.tick(connection,new Object(),true,true,4096,true).roadsOnly());
        assertEquals(new DhPoiDemandPacket(false,4096),lease.tick(connection,world,true,true,511,true));
        assertNull(lease.tick(connection,world,true,true,DhPoiDemandPacket.MAX_RADIUS+1,true));
        assertTrue(lease.tick(connection,world,true,true,4096,true).enabled());
        assertNull(lease.tick(null,null,false,false,4096,true));
        assertFalse(lease.advertised());
        assertFalse(lease.tick(new Object(),world,true,true,4096,false).roadsOnly());
        lease.clear();
        assertFalse(lease.advertised());
    }

    @Test public void oldShortDemandDoesNotCancelOrRenewAValidatedLease() {
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeByte(17).writeBoolean(true).writeInt(4096);
            assertEquals(new DhPoiDemandPacket(false,0),DhPoiDemandPacket.decode(buffer));
            assertEquals(0,buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
