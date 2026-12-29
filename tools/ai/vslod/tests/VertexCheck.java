package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.vessel.*;
import com.yourname.radaraddon.network.VesselSnapshot;
import java.nio.ByteOrder;
public final class VertexCheck {
    public static void main(String[] args) {
        var data=new VesselCells(new int[]{VesselCells.key(512,512,512)},new int[]{(7<<24)|0x204ad5},new byte[]{15});
        var snap=new VesselSnapshot(23,17,30000000,12,30000000,31,data.revision(),1,1,1,data);
        for(int j=0;j<12;j++) {
            var p=new VesselModel(snap,1);
            var b=VesselBake.build(data,1,512,1,null);
            var bytes=b.vertices().vertexBuffer().order(ByteOrder.nativeOrder());
            if (bytes.remaining()!=640) throw new AssertionError("stream "+bytes.remaining());
            for(int i=0;i<24;i++) {
                float x=bytes.getFloat(i*16), y=bytes.getFloat(i*16+4), z=bytes.getFloat(i*16+8);
                if (x<0||x>1||z<0||z>1||y<0||y>.1875f) throw new AssertionError("thin shape");
                if ((bytes.get(i*16+15)&255)!=i/4) throw new AssertionError("AO side");
            }
            int first=24*16;
            if(bytes.getFloat(first)!=.5f||bytes.getFloat(first+4)!=.5f||bytes.getFloat(first+8)!=.5f)
                throw new AssertionError("lamp centre");
            p.ready=b;
            VesselRenderer.jobs++;
            p.close();
            p.close();
            if(!p.closed||p.ready!=null||VesselRenderer.jobs!=0) throw new AssertionError("double release");
        }
        System.out.println("12 vertex stream, thin bounds, face tags, lamp centres and idempotent retirement cycles PASS");
    }
}
