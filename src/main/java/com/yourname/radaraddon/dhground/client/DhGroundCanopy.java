package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundColours;

/** Pure visual lift field. Never changes the ground, water or network data. */
final class DhGroundCanopy {
	static final boolean ENABLED = !Boolean.getBoolean("radar.farmesh.noCanopy");
	static final int MARKER = 20000;
	private DhGroundCanopy() {}

	static boolean has(DhGroundTile t) {
		return t != null && (t.cornerCanopy != null || t.heightCanopy != null);
	}

	static double corner(DhGroundTile t, int i, int j) {
		if (t == null || t.corners == null || t.cornerCanopy == null || i < -1 || j < -1 || i > DhGroundTile.N+1 || j > DhGroundTile.N+1) return 0;
		int k = (i+1)*DhGroundTile.CORNERS+j+1;
		return lift(t, t.corners[k], t.cornerCanopy[k]);
	}

	static double middle(DhGroundTile t, int i, int j) {
		if (t == null || t.heightCanopy == null || i < -1 || j < -1 || i > DhGroundTile.N || j > DhGroundTile.N) return 0;
		int k = DhGroundTile.at(i,j);
		return lift(t, t.heights[k], t.heightCanopy[k]);
	}

	private static double lift(DhGroundTile t, int ground, int crown) {
		if (ground == DhGroundTile.NONE || crown <= DhGroundTile.NO_CROWN || DhGroundColours.water(ground,t.sea)) return 0;
		return Math.max(0, Math.min(63.75, crown-ground));
	}

	/** Cheap per-tile guard: metadata arrays can exist on completely treeless tiles. */
	static boolean actual(DhGroundTile t) {
		if (!has(t)) return false;
		if (t.cornerCanopy != null) for(short v:t.cornerCanopy) if(v>DhGroundTile.NO_CROWN) return true;
		if (t.heightCanopy != null) for(short v:t.heightCanopy) if(v>DhGroundTile.NO_CROWN) return true;
		return false;
	}

	static boolean possible(DhGroundTile t,DhGroundTile old,DhGroundMeshBand band) {
		if (!ENABLED) return false;
		if (actual(t) || actual(old)) return true;
		if (band == null || t.tier+1 >= DhGroundTile.TIERS) return false;
		int tx=Math.floorDiv(t.tx,2),tz=Math.floorDiv(t.tz,2);
		for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++)
			if(actual(band.coarse.get(DhGroundTile.key(t.tier+1,tx+i,tz+j)))) return true;
		return false;
	}

	private static double knownCorner(DhGroundTile t,int i,int j) {
		if(t.corners==null) return 0;
		int k=(i+1)*DhGroundTile.CORNERS+j+1;
		return t.corners[k]!=DhGroundTile.NONE && DhGroundColours.water(t.corners[k],t.sea) ||
			t.cornerCanopy!=null && t.cornerCanopy[k]!=DhGroundTile.NONE ? 1 : 0;
	}
	private static double knownMiddle(DhGroundTile t,int i,int j) {
		int k=DhGroundTile.at(i,j);
		return t.heights[k]!=DhGroundTile.NONE && DhGroundColours.water(t.heights[k],t.sea) ||
			t.heightCanopy!=null && t.heightCanopy[k]!=DhGroundTile.NONE ? 1 : 0;
	}

	static double coverage(DhGroundTile t,double fx,double fz) {
		if(t==null || fx<0 || fz<0 || fx>DhGroundTile.N || fz>DhGroundTile.N) return 0;
		int i=Math.min(DhGroundTile.N-1,(int)Math.floor(fx)),j=Math.min(DhGroundTile.N-1,(int)Math.floor(fz));
		double u=fx-i,v=fz-j;
		double a=knownCorner(t,i,j),b=knownCorner(t,i+1,j),d=knownCorner(t,i,j+1),e=knownCorner(t,i+1,j+1);
		if(u==0) return a+v*(d-a);
		if(u==1) return b+v*(e-b);
		if(v==0) return a+u*(b-a);
		if(v==1) return d+u*(e-d);
		return Math.max(0,Math.min(1,DhGroundMeshMath.fan(u,v,a,b,d,e,knownMiddle(t,i,j))));
	}

	/** Same piecewise-linear field in every tile; exact corner, edge and center samples.
	 * Missing crown is conservatively zero, not a fabricated biome height.
	 */
	static double at(DhGroundTile t, double fx, double fz) {
		if (!has(t) || fx < 0 || fz < 0 || fx > DhGroundTile.N || fz > DhGroundTile.N) return 0;
		int i = Math.min(DhGroundTile.N-1,(int)Math.floor(fx)), j = Math.min(DhGroundTile.N-1,(int)Math.floor(fz));
		double u=fx-i,v=fz-j;
		double a=corner(t,i,j), b=corner(t,i+1,j), d=corner(t,i,j+1), e=corner(t,i+1,j+1);
		// Explicit edge interpolation ensures shared points are evaluated identically.
		if (u==0) return a+v*(d-a);
		if (u==1) return b+v*(e-b);
		if (v==0) return a+u*(b-a);
		if (v==1) return d+u*(e-d);
		return Math.max(0,DhGroundMeshMath.fan(u,v,a,b,d,e,middle(t,i,j)));
	}

	/** Sample the actual coarser tile on the ring's outside, not a separately
	 * guessed forest height. A missing tile returns zero for arrival fade only; final blend retains measured fine evidence.
	 */
	static double coarse(DhGroundTile t, DhGroundMeshBand band, double fx, double fz) {
		double v=coarseOrMissing(t,band,fx,fz);
		return Double.isFinite(v)?v:0;
	}
	private static double coarseOrMissing(DhGroundTile t, DhGroundMeshBand band, double fx, double fz) {
		if (band == null || t.tier+1 >= DhGroundTile.TIERS) return Double.NaN;
		double wx=(double)t.tx*t.size()+fx*t.cell(), wz=(double)t.tz*t.size()+fz*t.cell();
		double size=DhGroundTile.size(t.tier+1), cell=DhGroundTile.cell(t.tier+1);
		double epsilon=t.cell()*1e-5;
		double sx=Math.abs(wx-band.x0)<epsilon ? wx-epsilon : wx;
		double sz=Math.abs(wz-band.z0)<epsilon ? wz-epsilon : wz;
		int tx=(int)Math.floor(sx/size), tz=(int)Math.floor(sz/size);
		DhGroundTile ct=band.coarse.get(DhGroundTile.key(t.tier+1,tx,tz));
		if(ct==null) return Double.NaN;
		return at(ct,(wx-tx*size)/cell,(wz-tz*size)/cell);
	}

	static double blended(DhGroundTile t, DhGroundMeshBand band, double fx, double fz, double weight) {
		double own=at(t,fx,fz);
		if (band==null) return own;
		double coarse=coarseOrMissing(t,band,fx,fz);
		// No actual adjacent coarse tile: do not erase a measured crown.
		if (!Double.isFinite(coarse)) return own;
		// Explicitly measured treeless points stay zero; only missing
		// evidence may inherit measured coarser foliage. At the ring edge
		// the coarse field itself remains authoritative.
		own += (1-coverage(t,fx,fz))*coarse;
		return own+(coarse-own)*Math.max(0,Math.min(1,weight));
	}

	/** Current and prior lifts are packed as quarter blocks in vertex G/B.
	 * The marked UV2.x carries only the original bare-surface morph delta.
	 */
	static int encode(double lift) { return (int)Math.round(Math.max(0,Math.min(63.75,lift))*4); }
	static int markedDelta(double dh) { return MARKER+(int)Math.max(-8000,Math.min(8000,Math.round(dh*4))); }
}
