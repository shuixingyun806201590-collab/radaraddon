import com.yourname.radaraddon.limb.*;
public class SlideTest {
	public static void main(String[] args) {
		if (LimbSlide.legTravel(3,4,5,7,0)!=0 || LimbSlide.legTravel(5,4,6,7,0)<0.5) throw new AssertionError("terrain");
		int count=0;
		for (int f=0;f<4;f++) for (int joint=0;joint<3;joint++) for (int mm:new int[]{100,750,1750,2000}) {
			LimbSlide slide=new LimbSlide();slide.configure(joint==0?new byte[]{2,0}:joint==1?new byte[]{0,2}:new byte[]{1,1});slide.mm=mm;
			int[][] h={{1,0,0,1},{4,0,0,1},{7,0,0,1}};
			int[][] ext=slide.geometry(h);
			if(joint==2 && (ext[1][5]!=mm/2 || ext[2][5]!=mm)) throw new AssertionError("cumulative");
			int[] foot={10,0,0};
			double[] q={34,13,-40,0,20,0};
			double[] tip=LimbTentacleIK.gripRest(f,foot), axis=LimbKinematics.forward(f);
			double[] at=LimbKinematics.carry(LimbKinematics.solve(f,ext,q),ext,f,2,tip[0],tip[1],tip[2]);
			for(int i=0;i<3;i++)tip[i]+=axis[i]*slide.extension();
			double[] fk=LimbTentacleIK.forward(f,ext,q,tip,null,null);
			for(int i=0;i<3;i++)if(Math.abs(at[i]-fk[i])>1e-7)throw new AssertionError("pose");
			if(Math.abs(LimbLeg.of(f,ext,foot).length()-9-slide.extension())>1e-7)throw new AssertionError("leg length");
			if(h[2].length!=4 || slide.approach(99)>2000 || slide.approach(0)!=mm-100)throw new AssertionError();
			count++;
		}
		System.out.println(count+" slide geometries passed");
	}
}
