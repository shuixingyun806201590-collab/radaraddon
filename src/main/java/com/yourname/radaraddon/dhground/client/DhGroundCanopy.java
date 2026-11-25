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
		return t.corners[k]==DhGroundTile.NONE || DhGroundColours.water(t.corners[k],t.sea) ||
			t.cornerWater!=null && t.cornerWater[k]!=DhGroundTile.NO_WATER ||
			t.cornerCanopy!=null && t.cornerCanopy[k]!=DhGroundTile.NONE ? 1 : 0;
	}
	private static double knownMiddle(DhGroundTile t,int i,int j) {
		int k=DhGroundTile.at(i,j);
		return t.heights[k]==DhGroundTile.NONE || DhGroundColours.water(t.heights[k],t.sea) ||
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

	/** Half-cell lattice: even/even corners, odd/odd centers. NaN = absent
	 * evidence, zero = measured clear/wet. The one-cell halo is shared by
	 * adjacent tiles, so each stencil uses identical world samples at edges.
	 */
	private static double sample(DhGroundTile t,int x,int z) {
		if ((x&1)!=(z&1)) return Double.NaN;
		int i=Math.floorDiv(x,2),j=Math.floorDiv(z,2);
		boolean center=(x&1)!=0;
		if(i < -1 || j < -1 || i > DhGroundTile.N+(center?0:1) || j > DhGroundTile.N+(center?0:1)) return Double.NaN;
		if(!center && t.corners==null) return Double.NaN;
		int k=center?DhGroundTile.at(i,j):(i+1)*DhGroundTile.CORNERS+j+1;
		int ground=center?t.heights[k]:t.corners[k];
		if(ground==DhGroundTile.NONE) return 0;
		if(DhGroundColours.water(ground,t.sea) || !center && t.cornerWater!=null && t.cornerWater[k]!=DhGroundTile.NO_WATER) return 0;
		short[] crowns=center?t.heightCanopy:t.cornerCanopy;
		if(crowns==null || crowns[k]==DhGroundTile.NONE) return Double.NaN;
		return lift(t,ground,crowns[k]);
	}

	/** Reconstruct an aggregate roof from nearby measured foliage, rather than
	 * treating missing columns as holes. Explicitly clear/wet nodes are hard
	 * constraints. A lone positive measurement cannot expand into unknown
	 * neighbors. Positive heights are smoothed only with local corroboration.
	 * No biome-derived or random height; no reads outside the one-cell halo.
	 */
	// Tiles are immutable snapshots. Cache only reconstructed nodes on the
	// calling mesh worker, not a global mutable world-coordinate cache.
	// Bounded to avoid retaining obsolete tile snapshots across long flights.
	private static final int ROOF_SIDE=2*DhGroundTile.N+1;
	private static final int ROOF_CACHE_LIMIT=16;
	private static final ThreadLocal<java.util.IdentityHashMap<DhGroundTile,double[]>> ROOFS =
		ThreadLocal.withInitial(java.util.IdentityHashMap::new);

	private static double roof(DhGroundTile t,int x,int z) {
		java.util.IdentityHashMap<DhGroundTile,double[]> cache=ROOFS.get();
		double[] values=cache.get(t);
		if(values==null) {
			if(cache.size()>=ROOF_CACHE_LIMIT) cache.clear();
			values=new double[ROOF_SIDE*ROOF_SIDE];
			java.util.Arrays.fill(values,Double.NaN);
			cache.put(t,values);
		}
		int k=x*ROOF_SIDE+z;
		double v=values[k];
		if(Double.isNaN(v)) values[k]=v=reconstruct(t,x,z);
		return v;
	}

	private static double reconstruct(DhGroundTile t,int x,int z) {
		double own=sample(t,x,z);
		if(own==0) return 0;
		double positive=0,known=0,sum=0;
		int count=0;
		for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++) {
			int d=dx*dx+dz*dz;
			if(d==0 || d>4) continue;
			double h=sample(t,x+dx,z+dz);
			if(!Double.isFinite(h)) continue;
			double w=1.0/d;
			known+=w;
			if(h>0) { positive+=w; sum+=w*h; count++; }
		}
		if(Double.isFinite(own)) {
			if(count<2 || positive*3<known*2) return own;
			return (2*own+sum)/(2+positive);
		}
		if(count<2 || positive*3<known*2) return 0;
		return sum/positive;
	}

	/** Reconstructed crown surface, interpolated with the same triangle
	 * topology as the emitted roof. Known-clear vertices remain zero.
	 */
	static double at(DhGroundTile t, double fx, double fz) {
		if (!has(t) || fx < 0 || fz < 0 || fx > DhGroundTile.N || fz > DhGroundTile.N) return 0;
		int i = Math.min(DhGroundTile.N-1,(int)Math.floor(fx)), j = Math.min(DhGroundTile.N-1,(int)Math.floor(fz));
		double u=fx-i,v=fz-j;
		int x=2*i,z=2*j;
		// Evaluate only the needed nodes on shared edges and exact vertices.
		if(u==0 && v==0) return roof(t,x,z);
		if(u==1 && v==0) return roof(t,x+2,z);
		if(u==0 && v==1) return roof(t,x,z+2);
		if(u==1 && v==1) return roof(t,x+2,z+2);
		if(u==0) { double a=roof(t,x,z); return a+v*(roof(t,x,z+2)-a); }
		if(u==1) { double b=roof(t,x+2,z); return b+v*(roof(t,x+2,z+2)-b); }
		if(v==0) { double a=roof(t,x,z); return a+u*(roof(t,x+2,z)-a); }
		if(v==1) { double d=roof(t,x,z+2); return d+u*(roof(t,x+2,z+2)-d); }
		if(u==0.5 && v==0.5) return roof(t,x+1,z+1);
		double a=roof(t,x,z), b=roof(t,x+2,z), d=roof(t,x,z+2), e=roof(t,x+2,z+2);
		return Math.max(0,DhGroundMeshMath.fan(u,v,a,b,d,e,roof(t,x+1,z+1)));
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
		double x=(wx-tx*size)/cell,z=(wz-tz*size)/cell;
		double h=at(ct,x,z);
		return h>0 || coverage(ct,x,z)>0 ? h : Double.NaN;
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
		// Reconstructed fine evidence and coarse fallback describe the same roof;
		// adding them would double-count foliage where fine samples are sparse.
		own = Math.max(own,(1-coverage(t,fx,fz))*coarse);
		return own+(coarse-own)*Math.max(0,Math.min(1,weight));
	}

	/** Current and prior lifts are packed as quarter blocks in vertex G/B.
	 * The marked UV2.x carries only the original bare-surface morph delta.
	 */
	/** Match the GPU byte encoding exactly: a zero-quantized primitive
	 * cannot become visible even while its two snapshots morph. */
	static boolean visibleTriangle(double[] now,double[] old,int a,int b,int c) {
		return (encode(now[a])|encode(now[b])|encode(now[c])|encode(old[a])|encode(old[b])|encode(old[c]))!=0;
	}
	static boolean diagonal(double[] now,double[] old) {
		return 2*encode(now[4])==encode(now[0])+encode(now[2])
			&& 2*encode(old[4])==encode(old[0])+encode(old[2]);
	}

	/** The CPU's light steps depend on bare geometry, not canopy arrays.
	 * Keep the morph (GPU crown lift still needs it), but avoid rebuilding
	 * a whole tier eight times when only the independent crown changed.
	 * Be conservative for all other fields and adaptive topology.
	 */
	static boolean needsRelight(DhGroundTile a,DhGroundTile b) {
		return a==null || b==null || a.tier!=b.tier || a.tx!=b.tx || a.tz!=b.tz ||
			a.sea!=b.sea || a.floor!=b.floor || a.fine!=b.fine ||
			!java.util.Arrays.equals(a.heights,b.heights) ||
			!java.util.Arrays.equals(a.corners,b.corners) ||
			!java.util.Arrays.equals(a.cornerWater,b.cornerWater) ||
			!java.util.Arrays.equals(a.cornerFrom,b.cornerFrom) ||
			!java.util.Arrays.equals(a.heightFrom,b.heightFrom) ||
			a.colours!=b.colours || a.truth!=b.truth || a.biomes!=b.biomes || a.palette!=b.palette;
	}

	static int encode(double lift) { return (int)Math.round(Math.max(0,Math.min(63.75,lift))*4); }
	static int markedDelta(double dh) { return MARKER+(int)Math.max(-8000,Math.min(8000,Math.round(dh*4))); }
}
