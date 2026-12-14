import com.yourname.radaraddon.limb.core.*;
public class WalkerPathTest {
	static double choose(CoreGround ground, double gap) {
		return WalkerPath.choose(ground,0,0,0,-20,2,gap,0);
	}
	public static void main(String[] args) {
		if (choose((x,z)->0,1)!=0) throw new AssertionError("flat");
		if (choose((x,z)->z==-5?-12:0,1)!=0) throw new AssertionError("gap");
		if (!(Math.abs(choose((x,z)->z==-5 && Math.abs(x)<3?10:0,1))>0)) throw new AssertionError("wall");
		if (!Double.isNaN(choose((x,z)->Double.NaN,1))) throw new AssertionError("unknown");
		if (choose((x,z)->z<-2 && z>-10?-15:0,1)==0) throw new AssertionError("ravine");
		System.out.println("5 routes passed");
	}
}
