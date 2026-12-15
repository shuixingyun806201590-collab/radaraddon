import com.yourname.radaraddon.limb.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

public class ClawPacketTest {
	public static void main(String[] args) {
		for (int n : new int[]{0,1,16}) {
			var m=new LimbStationStatePacket(1,(byte)0,(byte)0,(byte)0,0,0,new byte[n],new byte[n]);
			if(n>0){
				m.focus=n-1;
				m.roles[n-1]=(byte)(ClawGuide.DIRECT|ClawGuide.HEAVY);
				m.tipX=500000.3125; m.tipY=71.45; m.tipZ=-120000.21;
				m.error=4.5f; m.extension=5.25f; m.reach=7.0f;
			}
			var b=new FriendlyByteBuf(Unpooled.buffer());
			LimbStationStatePacket.encode(m,b);
			int bytes=b.readableBytes();
			var q=LimbStationStatePacket.decode(b);
			assert b.readableBytes()==0 && q.focus==n-1 && q.tasks.length==n;
			if(n>0) assert q.tipX==m.tipX && q.tipY==m.tipY && q.tipZ==m.tipZ && q.error==m.error
					&& q.reach==m.reach && q.extension==m.extension && q.roles[n-1]==m.roles[n-1];
			System.out.println("PASS arm count "+n+" bytes "+bytes);
			if(n>0) {
				b.setByte(bytes-37,n);
				b.readerIndex(0);
				try {LimbStationStatePacket.decode(b);throw new AssertionError("index");}
				catch(IllegalArgumentException expected){}
				b.clear();
				m.tipY=Double.NaN;
				LimbStationStatePacket.encode(m,b);
				try {LimbStationStatePacket.decode(b);throw new AssertionError("NaN");}
				catch(IllegalArgumentException expected){}
			}
			b.release();
		}
	}
}
