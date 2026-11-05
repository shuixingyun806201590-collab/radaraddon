import com.yourname.radaraddon.campaign.road.RoadCenterline;
import com.yourname.radaraddon.campaign.road.RoadDeck;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadMask;
import com.yourname.radaraddon.campaign.road.RoadParams;
import com.yourname.radaraddon.campaign.road.RoadSeams;
import com.yourname.radaraddon.campaign.road.RoadSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * GV-20: a field-road scene as the campaign builds it — a {@code road-tests} {@link RoadScene} (fBm ground, rivers, sea, ridges, trees),
 * the road network the real planner lays on it ({@code RoadChecks.plan}), every usable edge's sections built in order with the real
 * section ops ({@link RoadSection#ops}, a later op winning; a felling clear never replays over a block laid already, RoadReplay's rule;
 * a section stopped by a kept block builds nothing), RD-9 seam passes with the done sections round a new one ({@link RoadSeams}), and the
 * builder's masks marked as {@code CampaignRoadBuilder.mark} does (built disc half width + 0.5, bridges + 2.5, the pavement deck).
 * Blocks: {@code CampaignRoadStyle.block} of the default (DIRT) style, its patch noise ported so the same columns get the same blocks.
 */
final class RoadWorld {
	final RoadScene scene;
	final RoadParams params;
	final RoadGraph graph;
	final WorldVoxels voxels;
	final RoadMask built = new RoadMask(), bridges = new RoadMask();
	final RoadDeck deck = new RoadDeck();
	final Map<Integer, RoadLine> lines = new HashMap<>();
	final Set<Long> blocked = new HashSet<>();
	int sections, blockedSections, seamSections, ops;

	RoadWorld(RoadScene s, RoadParams p) {
		scene = s;
		params = p;
		graph = RoadChecks.plan(s, p, null);
		voxels = new WorldVoxels(new SceneBase(s));
		build();
	}

	/** The scene's own ground: grass top (sand when sandy), dirt, stone; water to the surface; oak trunks; tall grass; kept houses. */
	static final class SceneBase implements WorldVoxels.Base {
		final RoadScene s;

		SceneBase(RoadScene s) {
			this.s = s;
		}

		@Override
		public String at(int x, int y, int z) {
			if (x < 0 || z < 0 || x >= s.size || z >= s.size) return y < 64 ? "stone" : null;
			int f = s.floor(x, z), w = s.surface(x, z);
			if (s.keep.contains(RoadScene.key(x, z)) && y >= f - 1 && y < f + 6) return "stone_bricks";
			if (y < f) return y == f - 1 ? (s.sandy ? "sand" : w > f ? "dirt" : "grass_block") : y >= f - 4 ? (s.sandy ? "sand" : "dirt") : "stone";
			if (y < w) return "water";
			Integer t = s.trees.get(RoadScene.key(x, z));
			if (t != null && y < f + t) return "oak_log";
			if (y == f && s.grass.contains(RoadScene.key(x, z))) return "short_grass";
			return null;
		}

		@Override
		public int high(int x, int z) {
			if (x < 0 || z < 0 || x >= s.size || z >= s.size) return 63;
			int f = s.floor(x, z);
			Integer t = s.trees.get(RoadScene.key(x, z));
			return Math.max(Math.max(f, s.surface(x, z)), f + (t == null ? 0 : t)) + 6;
		}
	}

	private void build() {
		RoadParams p = params;
		Map<RoadEdge, long[]> progress = new java.util.IdentityHashMap<>();
		for (RoadEdge e : graph.edges) progress.put(e, e.done);
		for (RoadEdge e : graph.edges) if (e.usable()) e.done = new long[0];
		for (RoadEdge e : graph.edges) if (e.usable()) lines.put(e.id, RoadCenterline.build(e, p));
		for (RoadEdge e : graph.edges) {
			if (!e.usable()) continue;
			RoadLine line = lines.get(e.id);
			int n = line.sections(RoadSection.SECTION);
			for (int sec = 0; sec < n; sec++) {
				sections++;
				if (sec >> 6 >= e.done.length) e.done = java.util.Arrays.copyOf(e.done, (sec >> 6) + 1);
				e.done[sec >> 6] |= 1L << (sec & 63);
				if (!lay(e, line, sec, false)) {
					blockedSections++;
					blocked.add(e.id * 100_000L + sec);
					continue;
				}
				mark(line, sec);
				for (long q : RoadSeams.partners(graph, p, e.id, sec, lines::get)) {
					int id = (int) (q >>> 32), s2 = (int) q;
					if (blocked.contains(id * 100_000L + s2)) continue;
					if (lay(graph.edge(id), lines.get(id), s2, true)) seamSections++;
				}
			}
		}
		for (Map.Entry<RoadEdge, long[]> en : progress.entrySet()) if (!en.getKey().usable()) en.getKey().done = en.getValue();
	}

	private boolean lay(RoadEdge e, RoadLine line, int sec, boolean seam) {
		List<int[]> list = new ArrayList<>();
		RoadGroundProbe probe = RoadGroundProbe.forEdge(scene, graph, e.id, params);
		boolean ok = seam ? RoadSeams.ops(line, sec, params, probe, e.id * 977L, (x, y, z, kind, lateral) -> list.add(new int[] {x, y, z, kind, lateral}))
				: RoadSection.ops(line, sec, params, probe, e.id * 977L, (x, y, z, kind, lateral) -> list.add(new int[] {x, y, z, kind, lateral}));
		if (!ok) return false;
		int hard = params.halfWidth + params.shoulders();
		for (int[] o : list) {
			int x = o[0], y = o[1], z = o[2], kind = o[3], lat = o[4];
			// RoadReplay: felling asks the live world, where a block laid over the trunk's foot is no tree any more
			if (kind == RoadKind.OP_CLEAR && lat > hard && scene.tree(x, y, z)) {
				String was = voxels.laid(x, y, z);
				if (was != null && !WorldBlocks.of(was).air) continue;
			}
			voxels.set(x, y, z, block(kind, x, y, z, lat, 63));
			ops++;
		}
		return true;
	}

	/** {@code CampaignRoadBuilder.mark}: built samples of a laid section. */
	private void mark(RoadLine line, int s) {
		int from = s * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION);
		for (int i = from; i < to; i++) {
			if (!RoadKind.built(line.kind[i])) continue;
			built.disc(line.x[i], line.z[i], params.halfWidth + 0.5);
			deck.add(line.x[i], line.z[i], line.y[i]);
			if (RoadKind.elevated(line.kind[i])) bridges.disc(line.x[i], line.z[i], params.halfWidth + 2.5);
		}
	}

	// ---- CampaignRoadStyle, DIRT style (default branch), ported ----
	static int hash(int x, int y, int z) {
		long h = x * 0x9E3779B97F4A7C15L ^ y * 0xBF58476D1CE4E5B9L ^ z * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0x7FB5D329728EA185L;
		h ^= h >>> 27;
		return (int) (h & 0x7fffffff);
	}

	static double patch(int x, int z, int scale, int salt) {
		double fx = x / (double) scale, fz = z / (double) scale;
		int x0 = Math.floorDiv(x, scale), z0 = Math.floorDiv(z, scale);
		double tx = fx - x0, tz = fz - z0;
		tx = tx * tx * (3 - 2 * tx);
		tz = tz * tz * (3 - 2 * tz);
		double a = hash(x0, salt, z0) / (double) Integer.MAX_VALUE, b = hash(x0 + 1, salt, z0) / (double) Integer.MAX_VALUE;
		double c = hash(x0, salt, z0 + 1) / (double) Integer.MAX_VALUE, d = hash(x0 + 1, salt, z0 + 1) / (double) Integer.MAX_VALUE;
		return (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * tz;
	}

	static final String[] FACING = {"north", "east", "south", "west"};
	/** masonry(DIRT): stone bricks, cracked, mossy, wall, stairs, slab, chiseled; wood(DIRT): oak fence, planks, slab, stairs, sign. */
	static final String[] M = {"stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks", "stone_brick_wall", "stone_brick_stairs", "stone_brick_slab",
			"chiseled_stone_bricks"};
	static final String[] W = {"oak_fence", "oak_planks", "oak_slab", "oak_stairs", "oak_sign"};

	static String block(int op, int x, int y, int z, int lateral, int sea) {
		int r = hash(x, y, z) % 100;
		double n = patch(x, z, 7, 11) + (r - 50) / 330.0;
		switch (op) {
			case RoadKind.OP_CLEAR: return "air";
			case RoadKind.OP_DECK: return n > 0.82 ? M[1] : n < 0.12 ? M[2] : M[0];
			case RoadKind.OP_RAIL: return M[3];
			case RoadKind.OP_POST: return M[6];
			case RoadKind.OP_LANTERN: return "lantern";
			case RoadKind.OP_LIGHT: return "lantern[hanging=true]";
			case RoadKind.OP_SLAB_TOP: return M[5] + "[type=top]";
			case RoadKind.OP_PIER:
				if (sea != Integer.MIN_VALUE && y < sea - 1) return n < 0.5 ? "cobbled_deepslate" : "deepslate_bricks";
				if (sea != Integer.MIN_VALUE && y <= sea + 1) return r < 70 ? M[2] : M[0];
				return n < 0.2 ? M[2] : n > 0.85 ? M[1] : M[0];
			case RoadKind.OP_LINING: return n > 0.8 ? M[1] : n < 0.18 ? M[2] : M[0];
			case RoadKind.OP_PORTAL: return n < 0.15 ? M[2] : M[0];
			case RoadKind.OP_PORTAL_TRIM: return "smooth_stone";
			case RoadKind.OP_TRUSS_CHORD: return "waxed_cut_copper";
			case RoadKind.OP_TRUSS_WEB: return "deepslate_tiles";
			case RoadKind.OP_GIRDER: return "polished_deepslate";
			case RoadKind.OP_WALL: return n < 0.4 ? "mossy_cobblestone" : "cobblestone";
			case RoadKind.OP_DRAIN: return n < 0.15 ? "mossy_cobblestone" : "gravel";
			case RoadKind.OP_RETAIN: return n < 0.25 ? M[2] : n > 0.85 ? M[1] : M[0];
			case RoadKind.OP_TOPSOIL: return "grass_block";
			case RoadKind.OP_VERGE_PLANT: return r < 55 ? "short_grass" : r < 70 ? "dandelion" : r < 82 ? "poppy" : r < 91 ? "oxeye_daisy" : "cornflower";
			case RoadKind.OP_LAMP_POST: return W[0];
			case RoadKind.OP_NAV_LIGHT: return "verdant_froglight";
			case RoadKind.OP_BEACON: return "sea_lantern";
			case RoadKind.OP_TOWER: return Math.floorMod(y, 6) < 3 ? "quartz_block" : "red_concrete";
			case RoadKind.OP_HAY: return "hay_block";
			case RoadKind.OP_CAULDRON: return "water_cauldron[level=3]";
			case RoadKind.OP_PAD: return town(n);
			case RoadKind.OP_SANDBAG: return "packed_mud";
			case RoadKind.OP_BOOTH: return W[1];
			case RoadKind.OP_ROOF: return W[2];
			case RoadKind.OP_FLAG: return "red_wool";
			case RoadKind.OP_SURFACE_TOWN: return town(n);
			default: break;
		}
		if (op >= RoadKind.OP_STAIR_TOP && op < RoadKind.OP_STAIR_TOP + 4) return M[4] + "[facing=" + FACING[op - RoadKind.OP_STAIR_TOP] + ",half=top]";
		if (op >= RoadKind.OP_BENCH && op < RoadKind.OP_BENCH + 4) return W[3] + "[facing=" + FACING[op - RoadKind.OP_BENCH] + "]";
		if (op >= RoadKind.OP_SIGN && op < RoadKind.OP_SIGN + 4) return W[4];
		if (op == RoadKind.OP_STEP_SLAB) return "mud_brick_slab";
		boolean middle = lateral == 0, rut = lateral == 1;
		if (op == RoadKind.OP_SURFACE_WILD) {
			if (n < 0.5) return "grass_block";
			op = RoadKind.OP_SURFACE;
		}
		switch (op) {
			case RoadKind.OP_SURFACE:
				return middle ? (n < 0.88 ? "dirt_path" : "coarse_dirt") : rut ? (n < 0.45 ? "coarse_dirt" : n < 0.7 ? "rooted_dirt" : "dirt_path") : n < 0.75 ? "dirt_path" : "coarse_dirt";
			case RoadKind.OP_SURFACE_EDGE: return n < 0.45 ? "coarse_dirt" : n < 0.75 ? "dirt_path" : "grass_block";
			case RoadKind.OP_SHOULDER: return n < 0.7 ? "grass_block" : "coarse_dirt";
			default: return n < 0.8 ? "dirt" : "coarse_dirt";
		}
	}

	static String town(double n) {
		return n < 0.45 ? "cobblestone" : n < 0.8 ? "stone_bricks" : "andesite";
	}
}
