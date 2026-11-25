package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import java.util.HashMap;

/**
 * FM2-1b, L1 wired in (0.1.6.9, meshDhData): the mesh's sample columns past the loaded chunks read from Distant Horizons' own
 * data (DhGroundDhTerrain.surface: DH's runs through the same surface rule as the loaded world's) and offered to
 * DhGroundMeshTruth as L1 columns, which lays them into the tiles exactly as the server's true columns (L0, which win over
 * these). Read on a worker thread of its own (the call blocks on DH's disk), a pass at a time about where the camera was:
 * tier by tier from the finest, each tier's corners and cell middles out to its ring. A column found is offered again after
 * AGAIN_NS (a tile that came later takes it then; one unchanged changes nothing), one not found tried again after MISSED_NS
 * (DH fills in as it generates). Nothing is generated for these reads. Top-level (project rule).
 */
public final class DhGroundL1Feed {
	private DhGroundL1Feed() {
	}

	/** A pass at the most: this long on the worker, this many columns read. */
	static final long PASS_NS = 250_000_000L, EVERY_NS = 1_000_000_000L, AGAIN_NS = 300_000_000_000L, MISSED_NS = 30_000_000_000L;
	/** The mesh's backlog of columns past which no pass is started and a running one stops (the server's true columns first). */
	static final int HOLD_AT = 4096;
	static final int PASS_COLUMNS = 1024, KEPT_MOST = 600_000, REACH_MOST = 4608;
	/** Tiers read (cells of 8 to 256 blocks: out to about what Distant Horizons holds). */
	static final int TOP_TIER = 5;
	private static volatile boolean busy;
	private static long lastPass;
	private static java.util.concurrent.ExecutorService worker;
	/** Worker thread only: a column (x, z packed) to when it was last read (found: the time; not found: minus the time). */
	private static final HashMap<Long, Long> SEEN = new HashMap<>();
	/** Tiers with a receiving tile at the successful read, same worker only. */
	private static final HashMap<Long, Integer> SEEN_MASK = new HashMap<>();
	private static volatile int seenWorld;
	static volatile long read, found, offered, refused, passes, passNanos, passMost;
	private static final boolean ISLAND_PROBE = Boolean.getBoolean("radar.farmesh.islandProbe");
	// Enabled with the experimental crown renderer; noCanopy is the A/B control.
	private static final boolean CANOPY_EVIDENCE = DhGroundCanopy.ENABLED || ISLAND_PROBE || Boolean.getBoolean("radar.farmesh.canopyEvidence");
	private static int probeRows, denseAt, denseMissing, denseDry, denseLost, denseNoMesh;
	private static long denseReadyAt;
	private static volatile long canopyFound, canopyProfileSpan, canopyProfileOccupied;
	private static final int PROBE_MAX = 4096;
	private static boolean said;

	/** Client tick (meshTruthHeights and meshDhData on, the mesh drawn): a pass started when none is running. */
	static void tick(String dimension, int world, double camX, double camZ, int loadedBlocks) {
		if (busy || !DhGroundDhTerrain.available() || DhGroundMeshTruth.backlog() > HOLD_AT) return;
		long now = System.nanoTime();
		if (now - lastPass < EVERY_NS) return;
		lastPass = now;
		busy = true;
		if (worker == null) worker = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
			Thread th = new Thread(r, "radaraddon-far-mesh-dh-data");
			th.setDaemon(true);
			th.setPriority(Thread.MIN_PRIORITY);
			return th;
		});
		int cx = (int) Math.floor(camX), cz = (int) Math.floor(camZ), cells = DhGroundConfig.meshCells();
		worker.execute(() -> {
			long t0 = System.nanoTime();
			try {
				pass(dimension, world, cx, cz, loadedBlocks, cells, t0);
			} catch (Throwable e) {
				if (!said) {
					said = true;
					RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: Distant Horizons' data could not be read for the mesh ({}); said once", e.toString());
				}
			} finally {
				long d = System.nanoTime() - t0;
				passes++;
				passNanos += d;
				passMost = Math.max(passMost, d);
				busy = false;
			}
		});
	}

	private static void pass(String dimension, int world, int cx, int cz, int loadedBlocks, int cells, long t0) {
		if (world != seenWorld || SEEN.size() > KEPT_MOST) {
			SEEN.clear();
			SEEN_MASK.clear();
			if (world != seenWorld) { probeRows=0; denseAt=0; denseMissing=0; denseDry=0; denseLost=0; denseNoMesh=0; denseReadyAt=0; }
			seenWorld = world;
		}
		Object level = DhGroundDhTerrain.level(dimension);
		if (level == null) return;
		Object cache = DhGroundDhTerrain.cache();
		int did = 0, scanned = 0;
		try {
			if (ISLAND_PROBE && Math.abs(cx-3834)<5000 && Math.abs(cz+746)<5000 && denseReady()) did += denseProbe(level,cache,t0);
			for (int t = 0; t <= Math.min(TOP_TIER, DhGroundTile.TIERS - 1); t++) {
				// (the tier's ring is cells of its cells each way (DhGroundRings), two more for the tiles' outer corners; not past
				// what Distant Horizons can hold)
				int cell = DhGroundTile.cell(t), half = cell / 2, reach = Math.min((cells + 2) * cell, REACH_MOST);
				int bx = Math.floorDiv(cx, half) * half, bz = Math.floorDiv(cz, half) * half, shells = reach / half;
				// (corners at the multiples of the cell, middles half a cell off both ways: every half cell, the mixed ones left
				// out; shell by shell outward from the camera, so what is near comes first when a pass is cut short)
				for (int d = 0; d <= shells; d++) {
					for (int i = -d; i <= d; i++) {
						boolean edge = i == -d || i == d;
						for (int j = -d; j <= d; j += edge || d == 0 ? 1 : 2 * d) {
							if ((scanned++ & 255)==0 && System.nanoTime()-t0>PASS_NS) return;
							int x = bx + i * half, z = bz + j * half;
							if ((Math.floorMod(x, cell) == 0) != (Math.floorMod(z, cell) == 0)) continue;
							// (inside the loaded chunks the server's true columns come: L0, better than these)
							if (Math.abs(x - cx) < loadedBlocks && Math.abs(z - cz) < loadedBlocks) continue;
							long key = (long) x << 32 | z & 0xFFFFFFFFL, now = System.nanoTime();
							Long seen = SEEN.get(key);
							if (seen != null && (seen > 0 ? now - seen < AGAIN_NS && (SEEN_MASK.getOrDefault(key,0)&(1<<t))!=0 : now + seen < MISSED_NS)) continue;
							if (!hasReceiver(t,x,z)) continue;
							int[] s = CANOPY_EVIDENCE ? DhGroundDhTerrain.surfaceWithCanopy(level, x, z, cache) : DhGroundDhTerrain.surface(level, x, z, cache);
							if (s != null && s.length >= 4 && s[3] != com.yourname.radaraddon.dhground.DhGroundSurfaceRule.NO_WATER) {
								canopyFound++;
								if(s.length>=6) { canopyProfileSpan+=s[3]-s[4]+1; canopyProfileOccupied+=s[5]; }
							}
							if (ISLAND_PROBE) probe(world, t, x, z, s);
							read++;
							did++;
							if (s == null) SEEN.put(key, -now);
							else {
								found++;
								if (!DhGroundMeshTruth.offer(world, DhGroundL1.column(x, z, s))) {
									// (the mesh has enough waiting: the rest the next pass)
									refused++;
									return;
								}
								offered++;
								SEEN.put(key, now);
								int mask=0;
								for(int tier=0;tier<=TOP_TIER;tier++) if(hasReceiver(tier,x,z)) mask|=1<<tier;
								SEEN_MASK.put(key,mask);
							}
							if (did >= PASS_COLUMNS || System.nanoTime() - t0 > PASS_NS || DhGroundMeshTruth.backlog() > HOLD_AT) return;
						}
					}
				}
			}
		} finally {
			DhGroundDhTerrain.clear(cache);
		}
	}

	/** Let the target actually arrive before starting the one-shot survey. */
	private static boolean denseReady() {
		if (liveAt(3834,-746)==null) {denseReadyAt=0;return false;}
		long now=System.nanoTime();
		if(denseReadyAt==0) denseReadyAt=now;
		return now-denseReadyAt>=10_000_000_000L;
	}

	private static DhGroundTile liveAt(int x,int z) {
		for(int t=0;t<DhGroundTile.TIERS;t++) {
			int size=DhGroundTile.size(t);
			DhGroundTile tile=DhGroundMeshTruth.LIVE_TILE.get(DhGroundTile.key(t,Math.floorDiv(x,size),Math.floorDiv(z,size)));
			if(tile!=null) return tile;
		}
		return null;
	}

	/** Bounded opt-in dense DH survey of the east spit; does not offer
	 * samples or change world geometry. The live tile surface is only a
	 * v7 approximation (no current band/adaptive/morph); log both values.
	 */
	private static int denseProbe(Object level,Object cache,long t0) {
		final int nx=23,nz=63;
		int did=0;
		while(denseAt<nx*nz && did<64 && System.nanoTime()-t0<50_000_000L) {
			int x=3888+(denseAt/nz)*8,z=-992+(denseAt%nz)*8;
			denseAt++; did++;
			int[] s=DhGroundDhTerrain.surfaceWithCanopy(level,x,z,cache);
			DhGroundTile tile=liveAt(x,z);
			double bare=tile==null?Double.NaN:com.yourname.radaraddon.dhground.DhGroundMeshMath.surfaceAt(tile,
				(x-(double)tile.tx*tile.size())/tile.cell(),(z-(double)tile.tz*tile.size())/tile.cell());
			if(s==null) denseMissing++;
			else if(s[1]==com.yourname.radaraddon.dhground.DhGroundSurfaceRule.NO_WATER && s[0]>= (tile==null?63:tile.sea)) {
				denseDry++;
				if(!Double.isFinite(bare)) denseNoMesh++;
				else if(bare<com.yourname.radaraddon.dhground.DhGroundColours.waterFace(tile.sea)) denseLost++;
			}
			RadarAddonMod.LOGGER.info("[FARMESH-ISLAND-DENSE] x={} z={} dh={} liveTier={} bareApprox={}",
				x,z,s==null?"missing":java.util.Arrays.toString(java.util.Arrays.copyOf(s,Math.min(4,s.length))),tile==null?-1:tile.tier,bare);
			if(s!=null && s.length>=6 && s[5]>0) RadarAddonMod.LOGGER.info("[FARMESH-ISLAND-CROWN] x={} z={} top={} bottom={} occupied={}",x,z,s[3],s[4],s[5]);
		}
		if(did>0 && denseAt==nx*nz) RadarAddonMod.LOGGER.info("[FARMESH-ISLAND-SUMMARY] dense={} missingDH={} dryDH={} dryDHBelowApproxMeshSea={} dryDHNoMesh={}",
			denseAt,denseMissing,denseDry,denseLost,denseNoMesh);
		return did;
	}

	/** A column should not be read/cached as offered when no current tile
	 * contains the sample. Include neighbour ring samples and all tiers. */
	private static boolean hasReceiver(int tier,int x,int z) {
		int cell=DhGroundTile.cell(tier),half=cell/2, size=DhGroundTile.size(tier);
		boolean corner=Math.floorMod(x,cell)==0 && Math.floorMod(z,cell)==0;
		boolean mid=Math.floorMod(x,cell)==half && Math.floorMod(z,cell)==half;
		if(!corner && !mid) return false;
		int tx=Math.floorDiv(x,size),tz=Math.floorDiv(z,size),n=DhGroundTile.N;
		for(int a=-1;a<=1;a++) for(int b=-1;b<=1;b++) {
			int i=Math.floorDiv(x-(tx+a)*size,cell),j=Math.floorDiv(z-(tz+b)*size,cell);
			if(i< -1 || j< -1 || i>n+(corner?1:0) || j>n+(corner?1:0)) continue;
			DhGroundTile tile=DhGroundMesh.had(DhGroundTile.key(tier,tx+a,tz+b));
			if(tile!=null && (!corner || tile.corners!=null)) return true;
		}
		return false;
	}

	/**
	 * Opt-in evidence only; on the existing DH worker and no extra reads.
	 * The bounds are the task-card island plus a margin for the missing spit.
	 * Rows describe sampled coordinates, not a dense survey; absence of a row
	 * is NOT evidence of water. Capture in a fresh game with islandProbe=true.
	 */
	private static void probe(int world, int tier, int x, int z, int[] s) {
		if (probeRows >= PROBE_MAX || x < 3616 || x > 4064 || z < -992 || z > -496) return;
		int cell = DhGroundTile.cell(tier), half = cell / 2;
		boolean corner = Math.floorMod(x, cell) == 0 && Math.floorMod(z, cell) == 0;
		int tx = Math.floorDiv(x, DhGroundTile.size(tier)), tz = Math.floorDiv(z, DhGroundTile.size(tier));
		DhGroundTile tile = DhGroundMesh.had(DhGroundTile.key(tier, tx, tz));
		String prior = "no-tile";
		if (tile != null) {
			int i = Math.floorMod(x, tile.size()) / cell, j = Math.floorMod(z, tile.size()) / cell;
			if (corner && tile.corners != null) {
				int k = (i + 1) * DhGroundTile.CORNERS + j + 1;
				prior = tile.corners[k] + "/" + (tile.cornerFrom == null ? 2 : tile.cornerFrom[k]) + "/" + (tile.cornerWater == null ? "unknown" : Short.toString(tile.cornerWater[k]));
			} else if (!corner && Math.floorMod(x,cell) == half && Math.floorMod(z,cell) == half) {
				int k = DhGroundTile.at(i,j);
				prior = tile.heights[k] + "/" + (tile.heightFrom == null ? 2 : tile.heightFrom[k]) + "/n/a";
			} else prior = "no-corner";
		}
		probeRows++;
		RadarAddonMod.LOGGER.info("[FARMESH-ISLAND] world={} tier={} x={} z={} sample={} dh={} prior={}",
			world, tier, x, z, corner ? "corner" : "middle", s == null ? "missing" : java.util.Arrays.toString(s), prior);
	}

	/** The world left or the mesh let go: a pass running ends by itself; what was seen is dropped at the next. */
	static void forget() {
		seenWorld = 0;
		lastPass = 0;
	}

	static String status() {
		return String.format(java.util.Locale.ROOT, "Distant Horizons' data (L1): %s; columns read %d, found %d, offered %d, passes %d (%.0f ms each, %.0f ms at most), stopped full %d, read errors %d",
			!DhGroundConfig.meshDhData() ? "off (meshDhData)" : DhGroundDhTerrain.available() ? "on" : "not there", read, found, offered, passes, passes == 0 ? 0 : passNanos / 1e6 / passes, passMost / 1e6, refused, DhGroundDhTerrain.surfaceErrors)
			+ (CANOPY_EVIDENCE ? "; canopy evidence columns " + canopyFound + ", measured leaf span sum " + canopyProfileSpan + ", occupied leaf blocks sum " + canopyProfileOccupied + (ISLAND_PROBE ? "; island probe enabled" : "") : "");
	}
}
