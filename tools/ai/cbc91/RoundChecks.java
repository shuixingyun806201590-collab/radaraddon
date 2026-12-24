import com.yourname.radaraddon.rounds.RoundBatch;
import com.yourname.radaraddon.rounds.RoundMotion;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class RoundChecks {
    private static void check(boolean b) {
        if (!b) throw new AssertionError();
    }
    private static void invalid(FriendlyByteBuf b) {
        try { RoundBatch.decode(b); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { /* rejected */ }
        finally { b.release(); }
    }
    public static void main(String[] args) {
        var dim=new ResourceLocation("minecraft","overworld");
        for (int n:new int[]{1,2,17,RoundBatch.MAX}) {
            var b=new RoundBatch(dim,n);
            for (int i=0;i<n;i++) b.add(2000000000+i,i&7,29999990.125+i,-48,-27999999.875,0.25,-1,2);
            var wire=new FriendlyByteBuf(Unpooled.buffer());
            b.encode(wire);
            int bytes=wire.readableBytes();
            var d=RoundBatch.decode(wire);
            check(wire.readableBytes()==0 && d.count==n && d.dimension.equals(dim));
            check(java.util.Arrays.equals(d.ids,b.ids) && java.util.Arrays.equals(d.flags,b.flags));
            check(java.util.Arrays.equals(d.xyz,b.xyz) && java.util.Arrays.equals(d.step,b.step));
            wire.release();
            System.out.println(n+" records -> "+bytes+" bytes");
        }
        for (int n:new int[]{-1,0,257,Integer.MAX_VALUE}) {
            var wire=new FriendlyByteBuf(Unpooled.buffer());
            wire.writeResourceLocation(dim);
            wire.writeVarInt(n);
            invalid(wire);
        }
        for (int c=0;c<3;c++) {
            var wire=new FriendlyByteBuf(Unpooled.buffer());
            var b=new RoundBatch(dim,1);
            b.add(1,c==0?8:1,c==1?Double.NaN:1,1,1,c==2?Float.POSITIVE_INFINITY:1,1,1);
            b.encode(wire);
            invalid(wire);
        }
        var m=new RoundMotion();
        m.reset(10,20,30,3,-1,4);
        for(int i=1;i<=RoundMotion.REFRESH;i++){
            m.advance();
            check(m.needsUpdate(10+3*i,20-i,30+4*i,3,-1,4)==(i==RoundMotion.REFRESH));
        }
        m.reset(0,0,0,20,0,0);
        m.advance();
        check(m.needsUpdate(20,0,0,-20,0,0));
        check(m.needsUpdate(20,0,0,0,0,0));
        check(m.needsUpdate(19,0,0,20,0,0));
        check(!m.needsUpdate(20.1,0,0,20,0,0));
        check(RoundMotion.REFRESH<RoundMotion.EXPIRE);
        System.out.println("PASS segment precision, bounds, finite inputs, correction, reversal, stop and refresh");
    }
}
