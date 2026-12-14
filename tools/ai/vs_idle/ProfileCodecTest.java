import com.yourname.radaraddon.network.IslandProfilePacket;
import com.yourname.radaraddon.vs2.IslandProfileRow;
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
    }
}
