package com.yourname.radaraddon.limb;

/**
 * Short-horizon steering in the mount frame. The servo follows a compliant
 * reference, never a teleport. The existing whole-chain collision solver is
 * still authoritative, including when the tip is clear but the elbow is not.
 */
public final class ClawGuide {
	public static final int DIRECT=1, DETOUR=2, BLOCKED=4, LIMIT=8, ASSIST=16, BRACE=32, OTHER=64, HEAVY=128;
	private static final int[][] AXES={{0,1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1},{0,-1,0}};
	private final double[] ref=new double[3], velocity=new double[3], via=new double[3], delta=new double[3];
	private boolean started;
	private int side=-1, keep, retry;
	private final double[] forward=new double[3], exit=new double[3];
	private int spans;
	public int flags;

	public void reset() {
		started=false; spans=0;
		side=-1;
		keep=retry=flags=0;
	}

	/** Prefer a comfortable reach, then the shorter tip transit. Switch only a free hand. */
	static double score(double reach, double baseDistance, double tipDistance, boolean current) {
		if (!(reach>0) || !Double.isFinite(reach+baseDistance+tipDistance)) return Double.POSITIVE_INFINITY;
		double stretch=baseDistance/reach;
		return stretch+3*Math.max(0,stretch-0.92)+0.18*tipDistance/reach-(current?0.32:0);
	}

	private static double distance(double[] a,double[] b) {
		double x=a[0]-b[0],y=a[1]-b[1],z=a[2]-b[2];
		return Math.sqrt(x*x+y*y+z*z);
	}

	// Only local probes. No volume scan or path search while the user drags.
	private static double clear(double[] a,double[] b,double limit,LimbTentacleSolid shape,double[][] others) {
		double length=distance(a,b);
		if (length<1e-6) return length;
		double check=Math.min(length,limit);
		int steps=(int)Math.ceil(check/0.38);
		for (int i=1;i<=steps;i++) {
			double u=i*check/(steps*length);
			double x=a[0]+u*(b[0]-a[0]), y=a[1]+u*(b[1]-a[1]), z=a[2]+u*(b[2]-a[2]);
			if (shape!=null && (shape.out(x,y,z)!=null || shape.out(x,y+0.26,z)!=null || shape.out(x,y-0.26,z)!=null
					|| shape.out(x+0.26,y,z)!=null || shape.out(x-0.26,y,z)!=null
					|| shape.out(x,y,z+0.26)!=null || shape.out(x,y,z-0.26)!=null)) return check*(i-1)/steps;
			if (others!=null) for (int j=0;j<Math.min(others.length,48);j++) {
				double[] p=others[j];
				double dx=x-p[0],dy=y-p[1],dz=z-p[2];
				if (dx*dx+dy*dy+dz*dz<0.64 && distance(a,p)>0.8) return check*(i-1)/steps;
			}
		}
		return check;
	}

	private double[] route(double[] tip,double[] goal,LimbTentacleSolid shape,double[][] others) {
		double len=distance(tip,goal);
		double free=clear(tip,goal,3.25,shape,others);
		if (free+0.01>=Math.min(3.25,len)) { keep=retry=0; side=-1; spans=0; return goal; }
		if (keep>0 && (forward[0]*(goal[0]-tip[0])+forward[1]*(goal[1]-tip[1])+forward[2]*(goal[2]-tip[2]))<0.5*len) keep=0;
		if (keep>0 && spans<3 && distance(via,tip)<=0.38) {
			// Advance through the opening before turning back toward the cursor.
			// Otherwise the diagonal to the target cuts the far jamb.
			for (int j=0;j<3;j++) exit[j]=via[j]+forward[j]*2.7;
			double room=clear(via,exit,2.7,shape,others);
			if (room>0.5) {
				for(int j=0;j<3;j++) via[j]+=forward[j]*room;
				spans++;
				keep=8;
			}
		}
		if (keep>0 && distance(via,tip)>0.38 && clear(tip,via,3,shape,others)+0.01>=distance(tip,via)) {
			keep--; flags|=DETOUR; return via;
		}
		if (retry>0) { retry--; flags|=BLOCKED; return tip; }
		double best=Double.NEGATIVE_INFINITY;
		int choice=-1;
		for (int i=0;i<AXES.length;i++) {
			int[] axis=AXES[i];
			double dot=0;
			for (int j=0;j<3;j++) dot+=axis[j]*(goal[j]-tip[j]);
			if (Math.abs(dot)>0.85*len) continue;
			for (int j=0;j<3;j++) delta[j]=tip[j]+axis[j]*1.45;
			if (clear(tip,delta,1.5,shape,others)<1.44) continue;
			for(int j=0;j<3;j++) exit[j]=delta[j]+(goal[j]-tip[j])*3.25/len;
			double onward=clear(delta,exit,3.25,shape,others);
			double cost=onward+0.3*(len-distance(delta,goal))+(side==i?0.48:0);
			if (onward>free+0.22 && cost>best) {
				best=cost; choice=i;
				System.arraycopy(delta,0,via,0,3);
			}
		}
		if (choice>=0) {
			for(int j=0;j<3;j++) forward[j]=(goal[j]-tip[j])/len;
			spans=0;
			side=choice; keep=8; flags|=DETOUR; return via;
		}
		flags|=BLOCKED;
		retry=3;
		// Approach a broad wall only up to the last clear sample.
		for (int j=0;j<3;j++) via[j]=tip[j]+(goal[j]-tip[j])*Math.max(0,free-0.18)/len;
		return via;
	}

	/** Input/output goal is relative to the mount. Two damped spring substeps per game tick. */
	public void step(double[] tip,double[] goal,double agility,LimbTentacleSolid shape,double[][] others,boolean touching) {
		flags=DIRECT;
		if (!started || distance(ref,tip)>3.5) {
			System.arraycopy(tip,0,ref,0,3);
			java.util.Arrays.fill(velocity,0);
			started=true;
		}
		double[] next=route(tip,goal,shape,others);
		double k=Math.max(0.28,Math.min(1,agility));
		double cap=0.98*k;
		if ((flags&BLOCKED)!=0 || touching) cap*=0.42;
		for(int sub=0;sub<2;sub++) {
			double speed2=0;
			for(int j=0;j<3;j++) {
				velocity[j]+=0.5*(0.54*k*(next[j]-ref[j])-1.04*Math.sqrt(k)*velocity[j]);
				speed2+=velocity[j]*velocity[j];
			}
			double scale=Math.min(1,cap/Math.sqrt(speed2+1e-12));
			for(int j=0;j<3;j++) ref[j]+=0.5*(velocity[j]*=scale);
		}
		double lead=distance(tip,ref);
		double allowed=Math.min(lead,touching?0.62:1.85);
		if (lead>0.01) {
			double open=clear(tip,ref,allowed,shape,others);
			if (open+0.01<allowed) {
				allowed=open;
				flags|=BLOCKED;
				java.util.Arrays.fill(velocity,0);
			}
			for(int j=0;j<3;j++) ref[j]=tip[j]+(ref[j]-tip[j])*(allowed/lead);
		}
		if (touching) flags|=BLOCKED;
		System.arraycopy(ref,0,goal,0,3);
	}
}
