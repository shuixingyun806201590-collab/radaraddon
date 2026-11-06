import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundColumnFloor;
import com.yourname.radaraddon.campaign.road.RoadDeck;
import com.yourname.radaraddon.campaign.road.RoadMask;
import com.yourname.radaraddon.vehicle.wheel.TrackCrush;
import com.yourname.radaraddon.vehicle.wheel.TrackCrushBlock;

/**
 * GV-20: {@code GroundTerrainLevel.classify} offline — the same rules in the same order (each marked with a "rule" tag in brackets, as in the game file;
 * {@code test_ground_nav.py} compares the two lists of tags), reading a {@link WorldVoxels} block world instead of a loaded chunk and the
 * road builder's masks ({@link RoadMask} built / bridges, {@link RoadDeck} pavement heights, as {@code CampaignRoadQuery} reads them)
 * instead of the campaign. {@code GroundColumnRead.surface / kind} (thin overhangs) and {@code crushColumn} (GV-13 crushable obstacles,
 * {@link TrackCrush}) are ported alongside. One column per call: {@link #lastClass}, {@link #lastHeight}, {@link #lastDepth} (water
 * depth, or the approach speed a CRUSH column needs) and, for CRUSH, {@link #crushTop} (the obstacle's top block). Default package.
 */
final class WorldClassify {
	/** CampaignRoadQuery classes. */
	static final int NONE = 0, ROAD = 1, BRIDGE = 2;
	int hullHeight = 3;
	int crushRise = 3;
	double crushMass = 14_000.0;
	static final double CRUSH_THIN = 1.0, HALF_STEP = 0.5 + 1.0e-6;
	/** The road's hard width + 0.5 ({@code CampaignRoadQuery.hardRadius}: half width + shoulders + 0.5). */
	double hardRadius = 4.5;
	final WorldVoxels v;
	final RoadMask built, bridges;
	final RoadDeck deck;
	private final int[] kinds = new int[GroundColumnFloor.SCAN];
	private final TrackCrushBlock[] crushUp = new TrackCrushBlock[TrackCrush.COLUMN_MAX];
	int lastClass, crushTop;
	double lastHeight, lastDepth;

	WorldClassify(WorldVoxels v, RoadMask built, RoadMask bridges, RoadDeck deck) {
		this.v = v;
		this.built = built == null ? new RoadMask() : built;
		this.bridges = bridges == null ? new RoadMask() : bridges;
		this.deck = deck == null ? new RoadDeck() : deck;
	}

	int builtClass(int x, int z) {
		if (bridges.test(x, z)) return BRIDGE;
		if (built.test(x, z)) return ROAD;
		return NONE;
	}

	void classify(int x, int z) {
		lastDepth = 0.0;
		crushTop = Integer.MIN_VALUE;
		int minY = WorldVoxels.MIN_Y;
		// [rule heightmap]
		int top = v.top(x, z);
		// [rule overhang]
		top = surface(x, z, top, hullHeight);
		// [rule tunnel] (GV-20: within the hard width, bridge decks too)
		int road = top < minY ? NONE : builtClass(x, z);
		int d = top < minY ? RoadDeck.NONE : deck.y(x, z, hardRadius);
		if (d != RoadDeck.NONE && top > d - 1 + hullHeight) {
			int floor = boreFloor(x, d, z);
			if (floor != Integer.MIN_VALUE) top = GroundColumnFloor.roadSurface(top, floor + 1, hullHeight, true);
		}
		// [rule empty]
		if (top < minY) {
			lastClass = GroundCell.UNKNOWN;
			lastHeight = Double.NaN;
			return;
		}
		WorldBlocks.Props state = v.props(x, top, z);
		// [rule fluid]
		if (state.fluid) {
			if (state.lava) {
				lastClass = GroundCell.LAVA;
				lastHeight = top + 1.0;
				return;
			}
			int y = top;
			while (y > minY && v.props(x, y, z).fluid) y--;
			lastClass = GroundCell.WATER;
			lastHeight = y + 1.0;
			lastDepth = top - y;
			return;
		}
		// [rule fire]
		if (state.fire) {
			lastClass = GroundCell.LAVA;
			lastHeight = top + 1.0;
			return;
		}
		// [rule trunk]
		if (state.log) {
			int y = top;
			while (y > minY && v.props(x, y, z).log) y--;
			lastClass = GroundCell.TREE;
			lastHeight = y + 1.0;
			return;
		}
		// [rule crush]
		if (crushColumn(x, z, top)) return;
		// [rule above]
		for (int dy = 1; dy <= hullHeight; dy++) {
			WorldBlocks.Props above = v.props(x, top + dy, z);
			if (above.air) continue;
			if (above.leaves || above.log) {
				lastClass = GroundCell.TREE;
				lastHeight = top + 1.0;
				return;
			}
			if (above.collides()) {
				lastClass = GroundCell.SOLID;
				lastHeight = top + 1.0;
				return;
			}
		}
		// [rule tags]
		if (state.fenceLike) {
			lastClass = GroundCell.SOLID;
			lastHeight = top + 1.0;
			return;
		}
		double surface = state.collides() ? top + state.top : top + 1.0;
		// [rule tall]
		if (state.collides() && state.top > 1.0) {
			lastClass = GroundCell.SOLID;
			lastHeight = surface;
			return;
		}
		lastHeight = surface;
		// [rule built-road]
		if (road != NONE) {
			lastClass = GroundCell.ROAD;
		} else if (/* [rule road-blocks] */ state.road) {
			lastClass = GroundCell.ROAD;
		} else if (/* [rule soft-blocks] */ state.soft || (state.snowLayer && state.collides() && state.top >= 0.5)) {
			lastClass = GroundCell.SOFT;
		} else {
			// [rule open]
			lastClass = GroundCell.OPEN;
		}
	}

	/** {@code GroundColumnRead.surface}: block y of the surface under a thin overhang with {@code headroom}, else {@code top}. */
	int surface(int x, int z, int top, int headroom) {
		int minY = WorldVoxels.MIN_Y;
		// [rule layer]
		if (top < minY || v.props(x, top, z).layerKind() != GroundColumnFloor.THIN) return top;
		int n = 0;
		boolean pastThin = false;
		for (int y = top; y >= minY && n < kinds.length; y--) {
			WorldBlocks.Props st = v.props(x, y, z);
			int k = pastThin ? st.columnKind() : st.layerKind();
			kinds[n++] = k;
			if (!pastThin && k == GroundColumnFloor.THIN) continue;
			pastThin = true;
			if (k != GroundColumnFloor.AIR) break;
		}
		return top - GroundColumnFloor.depth(kinds, n, headroom, GroundColumnFloor.THIN_MAX);
	}

	/** {@code GroundTerrainLevel.boreFloor}: the sample's pavement, one step up, one step down — the first with an open bore. */
	int boreFloor(int x, int deck, int z) {
		if (boreOpen(x, deck - 1, z)) return deck - 1;
		if (boreOpen(x, deck, z)) return deck;
		if (boreOpen(x, deck - 2, z)) return deck - 2;
		return Integer.MIN_VALUE;
	}

	/** {@code GroundTerrainLevel.boreOpen}: the pavement at y has collision, the hull's height over it none and no fluid. */
	boolean boreOpen(int x, int y, int z) {
		if (!v.props(x, y, z).collides()) return false;
		for (int dy = 1; dy <= hullHeight; dy++) {
			WorldBlocks.Props s = v.props(x, y + dy, z);
			if (s.fluid || s.collides()) return false;
		}
		return true;
	}

	int topAt(int x, int z) {
		return surface(x, z, v.top(x, z), hullHeight);
	}

	TrackCrushBlock block(int x, int y, int z, int thick) {
		WorldBlocks.Props p = v.props(x, y, z);
		return new TrackCrushBlock(true, false, p.air, p.fluid, p.blockEntity, !p.air && p.collides(), p.hardness, thick, p.terrain, false);
	}

	/** {@code GroundTerrainLevel.crushColumn}, line for line. */
	boolean crushColumn(int x, int z, int top) {
		int lower = 0;
		if (topAt(x + 1, z) <= top - 1) lower++;
		if (topAt(x - 1, z) <= top - 1) lower++;
		if (topAt(x, z + 1) <= top - 1) lower++;
		if (topAt(x, z - 1) <= top - 1) lower++;
		if (lower == 0) return false;
		int bestThick = Integer.MAX_VALUE, floor = Integer.MIN_VALUE;
		for (int axis = 0; axis < 2; axis++) {
			int dx = axis == 0 ? 1 : 0, dz = axis == 0 ? 0 : 1;
			int kp = 0, km = 0, tp = Integer.MIN_VALUE, tm = Integer.MIN_VALUE;
			for (int k = 1; k <= TrackCrush.THICK_MAX && kp == 0; k++) {
				int t = topAt(x + dx * k, z + dz * k);
				if (t == Integer.MIN_VALUE || t > top) break;
				if (t <= top - 1) {
					kp = k;
					tp = t;
				}
			}
			if (kp == 0) continue;
			for (int k = 1; k <= TrackCrush.THICK_MAX && km == 0; k++) {
				int t = topAt(x - dx * k, z - dz * k);
				if (t == Integer.MIN_VALUE || t > top) break;
				if (t <= top - 1) {
					km = k;
					tm = t;
				}
			}
			if (km == 0 || Math.abs(tp - tm) > 1) continue;
			int thick = kp + km - 1, f = Math.max(tp, tm);
			if (thick <= TrackCrush.THICK_MAX && thick < bestThick && top - f >= 1 && top - f <= crushRise) {
				bestThick = thick;
				floor = f;
			}
		}
		if (floor == Integer.MIN_VALUE) return false;
		int count = top - floor;
		if (count > crushUp.length) return false;
		// GV-20: one block whose collision tops out at half a block (a bottom slab: a sloped street's step) is a step, not a wall
		if (count == 1) {
			WorldBlocks.Props step = v.props(x, top, z);
			if (step.collides() && step.top <= HALF_STEP) return false;
		}
		for (int k = 0; k < count; k++) {
			TrackCrushBlock b = block(x, floor + 1 + k, z, bestThick);
			if (!TrackCrush.eligible(b)) return false;
			crushUp[k] = b;
		}
		double need = TrackCrush.thin(crushUp, count) ? CRUSH_THIN : Math.sqrt(2.0 * TrackCrush.specific(crushUp, count, crushMass));
		lastClass = GroundCell.CRUSH;
		lastHeight = floor + 1.0;
		lastDepth = need;
		crushTop = top;
		return true;
	}

	/** The class's name for reports. */
	static String className(int k) {
		if (k == GroundCell.OPEN) return "OPEN";
		if (k == GroundCell.ROAD) return "ROAD";
		if (k == GroundCell.SOFT) return "SOFT";
		if (k == GroundCell.WATER) return "WATER";
		if (k == GroundCell.SOLID) return "SOLID";
		if (k == GroundCell.TREE) return "TREE";
		if (k == GroundCell.LAVA) return "LAVA";
		if (k == GroundCell.UNKNOWN) return "UNKNOWN";
		if (k == GroundCell.CRUSH) return "CRUSH";
		return "?" + k;
	}
}
