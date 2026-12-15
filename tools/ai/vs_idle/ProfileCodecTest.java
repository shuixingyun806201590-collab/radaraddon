import com.yourname.radaraddon.network.IslandProfilePacket;
import com.yourname.radaraddon.vs2.IslandProfileRow;
import com.yourname.radaraddon.network.IslandHeatPacket;
import com.yourname.radaraddon.vs2.IslandHotspot;
import net.minecraft.core.BlockPos;
import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
public class ProfileCodecTest {
    public static void main(String[] args) {
        var b=new FriendlyByteBuf(Unpooled.buffer());
        var row=new IslandProfileRow(125L,"大结构","坐标","结构","成员","变化","控制器",new long[]{123,124},new float[]{-1,2.6f},
            1.2f,2.6f,1,5,6,7,8,3);
        var p=new IslandProfilePacket(true,125L,"海猴","自动","未运行",Collections.nCopies(48,row),125L,"测量".repeat(1025));
        IslandProfilePacket.encode(p,b);
        int n=b.readableBytes();
        var q=IslandProfilePacket.decode(b);
        var r=q.rows().get(47);
        assert q.traceId()==125 && q.trace().length()==2048;
        assert q.focus()==125 && q.open() && q.summary().equals("海猴");
        assert r.name().equals("大结构") && r.samples()==8 && r.group()[1]==124 && r.history()[1]==2.6f && r.solo()==3;
        assert b.readableBytes()==0;
        System.out.println("PASS packet bytes="+n+" rows="+q.rows().size());
        IslandProfilePacket.encode(new IslandProfilePacket(false,0,"","","",Collections.nCopies(49,row)),b);
        try { IslandProfilePacket.decode(b); throw new AssertionError(); } catch(IllegalArgumentException expected) {}
        System.out.println("PASS oversized list rejected");
        assert IslandHotspot.severity(499999,499999,100)==0;
        assert IslandHotspot.severity(500000,10000000,100)==1;
        assert IslandHotspot.severity(500000,10000001,100)==0;
        assert IslandHotspot.severity(2500000,10000000,100)==2;
        assert IslandHotspot.severity(7000000,10000000,100)==3;
        assert IslandHotspot.severity(5000000,200000000,100)==2;
        assert IslandHotspot.severity(25000000,200000000,100)==3;
        assert IslandHotspot.severity(100000,100000,20)==3;
        var hot=new IslandHotspot(new BlockPos(-50000000,85,60000000),932,7000000,3);
        var heat=new IslandHeatPacket(125,Long.MAX_VALUE,100,true,Collections.nCopies(48,hot));
        b.clear();
        IslandHeatPacket.encode(heat,b);
        int bytes=b.readableBytes();
        assert IslandHeatPacket.decode(b).equals(heat) && b.readableBytes()==0;
        b.clear();
        var empty=new IslandHeatPacket(1,1,20,false,List.of());
        IslandHeatPacket.encode(empty,b);
        assert IslandHeatPacket.decode(b).equals(empty);
        b.setByte(b.writerIndex()-1,49).readerIndex(0);
        try { IslandHeatPacket.decode(b); throw new AssertionError(); } catch(IllegalArgumentException expected) {}
        b.clear();
        IslandHeatPacket.encode(heat,b);
        b.setByte(b.writerIndex()-1,4);
        try { IslandHeatPacket.decode(b); throw new AssertionError(); } catch(IllegalArgumentException expected) {}
        System.out.println("PASS severity, large ship coordinates, empty and 48 hotspots, invalid count/tier, bytes="+bytes);
    }
}
