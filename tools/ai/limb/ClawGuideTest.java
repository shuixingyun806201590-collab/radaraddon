package com.yourname.radaraddon.limb;

public final class ClawGuideTest {
	private static double[] goal() {return new double[]{8,0,0};}
	private static double diff(double[] a,double[] b) {
		return Math.hypot(Math.hypot(a[0]-b[0],a[1]-b[1]),a[2]-b[2]);
	}

	private static void course(String name,LimbTentacleSolid scene,boolean closed) {
		ClawGuide arm=new ClawGuide();
		double[] tip={0,0,0};
		int[] calls={0};
		boolean avoided=false;
		int max=0;
		for(int t=0;t<65;t++) {
			double[] request=goal();
			calls[0]=0;
			arm.step(tip,request,1,(x,y,z)->{calls[0]++;return scene.out(x,y,z);},null,false);
			assert diff(request,tip)<=1.86;
			max=Math.max(max,calls[0]);
			assert max<512;
			avoided|=(arm.flags&ClawGuide.DETOUR)!=0;
			for(int i=0;i<3;i++) tip[i]+=0.68*(request[i]-tip[i]);
			assert scene.out(tip[0],tip[1],tip[2])==null;
		}
		System.out.println(name+" tip "+java.util.Arrays.toString(tip)+" probes "+max);
		if(closed) {
			assert tip[0]<=2.75 && (arm.flags&ClawGuide.BLOCKED)!=0;
			for(int t=0;t<25;t++){double[] g=goal();arm.step(tip,g,1,null,null,false);tip=g;}
			assert diff(tip,goal())<0.03;
		} else assert avoided && diff(tip,goal())<0.05;
	}

	public static void main(String[] args) {
		double[] solid={1,0,0,1};
		course("low wall",(x,y,z)-> x>=3 && x<=4 && y<1 ? solid : null,false);
		course("side gap",(x,y,z)-> x>=3 && x<=4 && (z<1 || z>2.5) ? solid : null,false);
		course("solid wall",(x,y,z)->x>=3 && x<=4 ? solid : null,true);
		ClawGuide light=new ClawGuide(), heavy=new ClawGuide();
		double[] l=goal(),h=goal(),origin={0,0,0};
		light.step(origin,l,1,null,null,false);
		heavy.step(origin,h,0.45,null,null,false);
		assert l[0]>h[0] && h[0]>0;
		for(int i=0;i<40;i++) {
			double[] g={i<5?8:-2,0,0};
			light.step(l,g,1,null,null,false);
			assert diff(l,g)<1.0;
			l=g;
		}
		assert Math.abs(l[0]+2)<0.01;
		light.reset();
		double[] turn=goal();
		light.step(origin,turn,1,null,new double[][]{{2,0,0}},false);
		assert (light.flags&ClawGuide.DETOUR)!=0;
		assert ClawGuide.score(10,9.5,2,true)<ClawGuide.score(10,9,2,false);
		assert ClawGuide.score(10,12,2,true)>ClawGuide.score(10,9,2,false);
		assert !Double.isFinite(ClawGuide.score(0,1,1,false));
		System.out.println("PASS grip inertia, stop, separation, handoff thresholds");
	}
}
