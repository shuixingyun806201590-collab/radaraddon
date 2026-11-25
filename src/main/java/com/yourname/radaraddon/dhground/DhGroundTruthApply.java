package com.yourname.radaraddon.dhground;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongFunction;

/**
 * FM2-1b (11-25): true columns (the ground and water of world column (x, z), from the loaded world (L0) or Distant Horizons
 * (L1), DhGroundSurfaceRule) laid into the tiles that have that column as a sample: a cell's corner (its ring too) or a cell's
 * middle, at every tier and in every tile that has it, so tiles that share a sample keep sharing it bit for bit. A sample
 * takes a column from as good a source as its own or better (0 best); tiles are not changed, new ones are made. No game types
 * (tools/ai/test_dh_ground.py runs it as it is); the client and the server both use it.
 */
public final class DhGroundTruthApply {
	private DhGroundTruthApply() {
	}

	/** Sources, best first. */
	public static final byte L0 = 0, L1 = 1, L2 = 2;

	/** One column: where, its ground (the top block's y), its water's top (DhGroundSurfaceRule.NO_WATER: none) and its source. */
	public static final int CROWN_UNKNOWN = Integer.MIN_VALUE + 1;
	/** L0 flags confirm foliage presence, but the packet has no crown height. */
	public static final int CROWN_PRESENT_UNKNOWN = Integer.MIN_VALUE + 2;
	public record Column(int x, int z, int ground, int water, byte from, int canopy, short crownProfile) {
		public Column(int x,int z,int ground,int water,byte from,int canopy) {
			this(x,z,ground,water,from,canopy,(short)0);
		}
		/** Existing L0/network/disk callers remain source compatible. */
		public Column(int x, int z, int ground, int water, byte from) {
			this(x, z, ground, water, from, CROWN_UNKNOWN);
		}
	}

	/** Pack only a physically possible measured profile. Relative bottom
	 * and occupancy each fit in 7 bits; zero denotes unavailable evidence. */
	public static short packCrownProfile(int ground,int top,int bottom,int occupied) {
		long hi=(long)top-ground,lo=(long)bottom-ground;
		if(hi<1 || hi>64 || lo<1 || lo>hi || occupied<1 || occupied>hi-lo+1) return 0;
		return (short)((lo<<7)|occupied);
	}
	public static int crownBottom(short profile) { return (profile&0xffff)>>>7; }
	public static int crownOccupied(short profile) { return profile&127; }

	/** The tiles changed by `columns` among those `had` gives (null: not had), tiers 0 to `top`: key to the new tile. */
	public static Map<Long, DhGroundTile> apply(Iterable<Column> columns, LongFunction<DhGroundTile> had, int top) {
		Map<Long, Work> work = new HashMap<>();
		for (Column c : columns) {
			if (c.ground() == DhGroundSurfaceRule.NO_WATER) continue;
			for (int t = 0; t <= Math.min(top, DhGroundTile.TIERS - 1); t++) {
				int cell = DhGroundTile.cell(t), n = DhGroundTile.N;
				// a corner: x and z multiples of the cell; in tile tx it is corner gx - tx n, -1 to n + 1
				if (Math.floorMod(c.x(), cell) == 0 && Math.floorMod(c.z(), cell) == 0) {
					int gx = Math.floorDiv(c.x(), cell), gz = Math.floorDiv(c.z(), cell);
					for (int tx = Math.floorDiv(gx - n - 1 + n - 1, n); tx <= Math.floorDiv(gx + 1, n); tx++) {
						int i = gx - tx * n;
						if (i < -1 || i > n + 1) continue;
						for (int tz = Math.floorDiv(gz - n - 1 + n - 1, n); tz <= Math.floorDiv(gz + 1, n); tz++) {
							int j = gz - tz * n;
							if (j < -1 || j > n + 1) continue;
							Work w = work(work, had, t, tx, tz);
							if (w != null && w.corners != null) w.corner(i, j, c);
						}
					}
				}
				// a cell's middle: x and z half a cell off the multiples; in tile tx it is cell gx - tx n, -1 to n
				int half = cell / 2;
				if (Math.floorMod(c.x() - half, cell) == 0 && Math.floorMod(c.z() - half, cell) == 0) {
					int gx = Math.floorDiv(c.x() - half, cell), gz = Math.floorDiv(c.z() - half, cell);
					for (int tx = Math.floorDiv(gx - n + n - 1, n); tx <= Math.floorDiv(gx + 1, n); tx++) {
						int i = gx - tx * n;
						if (i < -1 || i > n) continue;
						for (int tz = Math.floorDiv(gz - n + n - 1, n); tz <= Math.floorDiv(gz + 1, n); tz++) {
							int j = gz - tz * n;
							if (j < -1 || j > n) continue;
							Work w = work(work, had, t, tx, tz);
							if (w != null) w.middle(i, j, c);
						}
					}
				}
			}
		}
		Map<Long, DhGroundTile> out = new HashMap<>();
		for (Map.Entry<Long, Work> e : work.entrySet()) if (e.getValue().changed) out.put(e.getKey(), e.getValue().build());
		return out;
	}

	private static Work work(Map<Long, Work> work, LongFunction<DhGroundTile> had, int t, int tx, int tz) {
		long key = DhGroundTile.key(t, tx, tz);
		Work w = work.get(key);
		if (w != null) return w;
		DhGroundTile tile = had.apply(key);
		if (tile == null) return null;
		w = new Work(tile);
		work.put(key, w);
		return w;
	}

	/** A tile's samples copied once, changed, made into a new tile. */
	private static final class Work {
		final DhGroundTile tile;
		final short[] heights, corners, cornerWater;
		short[] cornerCanopy, heightCanopy, cornerCrownProfile, heightCrownProfile;
		final byte[] heightFrom, cornerFrom;
		boolean changed;

		Work(DhGroundTile t) {
			tile = t;
			heights = t.heights.clone();
			heightFrom = t.heightFrom != null ? t.heightFrom.clone() : filled(heights.length);
			corners = t.corners == null ? null : t.corners.clone();
			cornerFrom = corners == null ? null : t.cornerFrom != null ? t.cornerFrom.clone() : filled(corners.length);
			short[] w = corners == null ? null : t.cornerWater != null ? t.cornerWater.clone() : new short[corners.length];
			if (w != null && t.cornerWater == null) java.util.Arrays.fill(w, DhGroundTile.NO_WATER);
			cornerWater = w;
			cornerCanopy = t.cornerCanopy == null ? null : t.cornerCanopy.clone();
			heightCanopy = t.heightCanopy == null ? null : t.heightCanopy.clone();
			cornerCrownProfile=t.cornerCrownProfile==null?null:t.cornerCrownProfile.clone();
			heightCrownProfile=t.heightCrownProfile==null?null:t.heightCrownProfile.clone();
		}

		/** No invented vegetation, no wet surface or unsupported height. */
		private static short canopy(Column c) {
			if (c.from() == L0) return c.water()!=DhGroundSurfaceRule.NO_WATER || c.canopy()==DhGroundSurfaceRule.NO_WATER ? DhGroundTile.NO_CROWN : DhGroundTile.NONE;
			if (c.from() != L1 || c.canopy() == CROWN_UNKNOWN || c.canopy() == CROWN_PRESENT_UNKNOWN) return DhGroundTile.NONE;
			long lift = (long)c.canopy() - c.ground();
			return c.water() == DhGroundSurfaceRule.NO_WATER && lift >= 1 && lift <= 64
				&& c.canopy() > DhGroundTile.NO_CROWN && c.canopy() <= Short.MAX_VALUE ? (short)c.canopy() : DhGroundTile.NO_CROWN;
		}

		private static short[] crowns(short[] a, int n, int k, short value) {
			if (a == null) {
				if (value == DhGroundTile.NONE) return null;
				a = new short[n];
				java.util.Arrays.fill(a, DhGroundTile.NONE);
			}
			a[k] = value;
			return a;
		}

		private static short profileAt(short[] a,int k) { return a==null?0:a[k]; }
		private static short[] profilePut(short[] a,int n,int k,short v) {
			if(a==null) { if(v==0) return null; a=new short[n]; }
			a[k]=v;
			return a;
		}
		private static short nextProfile(Column c,short crown,short previous,int oldGround,short oldTop) {
			if(crown<=DhGroundTile.NO_CROWN) return 0;
			short p=c.crownProfile();
			if(c.from()==L1 && p!=0) {
				return packCrownProfile(c.ground(),crown,c.ground()+crownBottom(p),crownOccupied(p));
			}
			return c.ground()==oldGround && crown==oldTop?previous:0;
		}

		static byte[] filled(int n) {
			byte[] b = new byte[n];
			java.util.Arrays.fill(b, L2);
			return b;
		}

		void corner(int i, int j, Column c) {
			int k = (i + 1) * DhGroundTile.CORNERS + j + 1;
			if (c.from() > cornerFrom[k]) {
				// L0 ground is authoritative. Only attach independent L1 foliage
				// evidence if the exact ground and dry classification agree.
				if (cornerFrom[k] == L0 && c.from() == L1 && c.ground() == corners[k] &&
					cornerWater[k] == DhGroundTile.NO_WATER && c.water() == DhGroundSurfaceRule.NO_WATER &&
					c.canopy() != CROWN_UNKNOWN && (cornerCanopy == null || cornerCanopy[k] != DhGroundTile.NO_CROWN)) {
					short value = canopy(c);
					short oldTop=cornerCanopy==null?DhGroundTile.NONE:cornerCanopy[k];
					short oldProfile=profileAt(cornerCrownProfile,k);
					short p=nextProfile(c,value,oldProfile,corners[k],oldTop);
					if(oldTop!=value || oldProfile!=p) {
						if(oldTop!=value) cornerCanopy=crowns(cornerCanopy,corners.length,k,value);
						if(oldProfile!=p) cornerCrownProfile=profilePut(cornerCrownProfile,corners.length,k,p);
						changed=true;
					}
				}
				return;
			}
			boolean keep = c.from()==L0 && c.canopy()==CROWN_PRESENT_UNKNOWN && c.ground()==corners[k] && c.water()==DhGroundSurfaceRule.NO_WATER
				&& cornerWater[k]==DhGroundTile.NO_WATER && cornerCanopy!=null && cornerCanopy[k]>DhGroundTile.NO_CROWN;
			short water=c.water()==DhGroundSurfaceRule.NO_WATER?DhGroundTile.NO_WATER:(short)c.water();
			short previous=cornerCanopy==null?DhGroundTile.NONE:cornerCanopy[k];
			short next=keep?previous:canopy(c);
			short oldProfile=profileAt(cornerCrownProfile,k);
			short p=nextProfile(c,next,oldProfile,corners[k],previous);
			if(corners[k]==c.ground() && cornerFrom[k]==c.from() && cornerWater[k]==water && previous==next && oldProfile==p) return;
			corners[k] = (short) c.ground();
			cornerFrom[k] = c.from();
			cornerWater[k] = water;
			if (previous!=next) cornerCanopy = crowns(cornerCanopy, corners.length, k, next);
			if(oldProfile!=p) cornerCrownProfile=profilePut(cornerCrownProfile,corners.length,k,p);
			changed = true;
		}

		void middle(int i, int j, Column c) {
			int k = DhGroundTile.at(i, j);
			if (c.from() > heightFrom[k]) {
				// Matched L1 crown evidence may supplement an authoritative L0
				// center, just as at corners. L0 wet/clear is a hard veto.
				if(heightFrom[k]==L0 && c.from()==L1 && heights[k]==c.ground()
					&& c.water()==DhGroundSurfaceRule.NO_WATER && c.canopy()!=CROWN_UNKNOWN
					&& (heightCanopy==null || heightCanopy[k]!=DhGroundTile.NO_CROWN)) {
					short value=canopy(c);
					short oldTop=heightCanopy==null?DhGroundTile.NONE:heightCanopy[k];
					short oldProfile=profileAt(heightCrownProfile,k);
					short p=nextProfile(c,value,oldProfile,heights[k],oldTop);
					if(oldTop!=value || oldProfile!=p) {
						if(oldTop!=value) heightCanopy=crowns(heightCanopy,heights.length,k,value);
						if(oldProfile!=p) heightCrownProfile=profilePut(heightCrownProfile,heights.length,k,p);
						changed=true;
					}
				}
				return;
			}
			boolean keep = c.from()==L0 && c.canopy()==CROWN_PRESENT_UNKNOWN && c.ground()==heights[k] && c.water()==DhGroundSurfaceRule.NO_WATER
				&& heightCanopy!=null && heightCanopy[k]>DhGroundTile.NO_CROWN;
			short previous=heightCanopy==null?DhGroundTile.NONE:heightCanopy[k];
			short next=keep?previous:canopy(c);
			short oldProfile=profileAt(heightCrownProfile,k);
			short p=nextProfile(c,next,oldProfile,heights[k],previous);
			if(heights[k]==c.ground() && heightFrom[k]==c.from() && previous==next && oldProfile==p) return;
			heights[k] = (short) c.ground();
			heightFrom[k] = c.from();
			if (previous!=next) heightCanopy = crowns(heightCanopy, heights.length, k, next);
			if(oldProfile!=p) heightCrownProfile=profilePut(heightCrownProfile,heights.length,k,p);
			changed = true;
		}

		DhGroundTile build() {
			return tile.withSamples(heights, corners, heightFrom, cornerFrom, cornerWater, cornerCanopy, heightCanopy,cornerCrownProfile,heightCrownProfile);
		}
	}
}
