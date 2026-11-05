import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadParams;
import com.yourname.radaraddon.campaign.road.RoadVertex;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

/**
 * GV-20 exporter: builds a scene with the real generator ({@link RoadWorld} for "road:NAME", a {@code road-tests} scene; {@link CityWorld}
 * for "city:NAME", a {@code city-tests} scene), classifies every column with {@link WorldClassify} (the game's rules) and writes
 * {@code NAME.gw} (gzip: "GWD1", x0, z0, w, h, then per column z-major — height float, class byte, water depth byte in quarter metres,
 * crush speed float (NaN none), crush obstacle height float) and {@code NAME.meta} (text: the world box; road scenes their nodes and every
 * built edge's centreline samples "x,z,y,kind"; towns their centre, radius, entry, square and streets "x,z,level"). The benches load
 * them through {@code tools/ai/ground_nav/WorldGrid}. Prints one "WORLD" summary line per scene and "CLASS" counts.
 * Usage: java -Xss8m -cp ... WorldExport OUTDIR road:river city:mc-river-hills city:capital ...
 */
public final class WorldExport {
	private WorldExport() {
	}

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		out.mkdirs();
		for (int a = 1; a < args.length; a++) {
			String spec = args[a];
			long t0 = System.nanoTime();
			if (spec.startsWith("road:")) road(out, spec.substring(5), t0);
			else if (spec.startsWith("city:")) city(out, spec.substring(5), t0);
			else throw new IllegalArgumentException(spec);
		}
		System.out.println("DONE");
	}

	static void road(File out, String name, long t0) throws Exception {
		RoadScene s = null;
		for (RoadScene c : RoadChecks.scenes()) if (c.name.equals(name)) s = c;
		if (s == null) throw new IllegalArgumentException("no road scene " + name);
		RoadParams p = new RoadParams();
		RoadWorld w = new RoadWorld(s, p);
		WorldClassify c = new WorldClassify(w.voxels, w.built, w.bridges, w.deck);
		c.hardRadius = p.halfWidth + p.shoulders() + 0.5;
		String file = "road-" + name;
		int[] counts = grid(new File(out, file + ".gw"), c, 0, 0, s.size, s.size);
		try (PrintWriter m = new PrintWriter(new File(out, file + ".meta"), StandardCharsets.UTF_8)) {
			m.println("world road " + name + " 0 0 " + s.size + " " + s.size);
			m.println("params halfWidth " + p.halfWidth + " shoulders " + p.shoulders());
			for (RoadVertex v : s.vertices) m.println("node " + v.id + " " + v.x + " " + v.z + " " + v.kind);
			for (RoadEdge e : w.graph.edges) {
				if (!e.usable()) continue;
				RoadLine l = w.lines.get(e.id);
				StringBuilder sb = new StringBuilder("line ").append(e.id).append(' ').append(e.a).append(' ').append(e.b).append(' ').append(e.state);
				for (int i = 0; i < l.n; i++) sb.append(' ').append(l.x[i]).append(',').append(l.z[i]).append(',').append(l.y[i]).append(',').append(l.kind[i]);
				m.println(sb);
			}
			for (long b : w.blocked) m.println("blocked " + (b / 100_000L) + " " + (b % 100_000L));
		}
		System.out.println(String.format(Locale.ROOT, "WORLD road:%s edges %d sections %d blocked %d seams %d ops %d columns %d %s %.1f s", name,
				w.lines.size(), w.sections, w.blockedSections, w.seamSections, w.ops, w.voxels.columns(), classLine(counts), (System.nanoTime() - t0) / 1e9));
		roadReport(w, c, name);
	}

	static void city(File out, String name, long t0) throws Exception {
		CityWorld w = new CityWorld(name);
		WorldClassify c = new WorldClassify(w.voxels, null, null, null);
		CityPlan plan = w.plan;
		int r = plan.radius + 40;
		int x0 = plan.cx - r, z0 = plan.cz - r, n = 2 * r + 1;
		String file = "city-" + name;
		int[] counts = grid(new File(out, file + ".gw"), c, x0, z0, n, n);
		try (PrintWriter m = new PrintWriter(new File(out, file + ".meta"), StandardCharsets.UTF_8)) {
			m.println("world city " + name + " " + x0 + " " + z0 + " " + n + " " + n);
			m.println(String.format(Locale.ROOT, "city %d %d %d %.6f %d %d %d %d %d %d", plan.cx, plan.cz, plan.radius, w.scene.entry, w.params.capital ? 1 : 0,
					plan.squareX, plan.squareZ, plan.squareRadius, plan.squareLevel, plan.avenues));
			for (CityPlan.Street st : plan.streets) {
				StringBuilder sb = new StringBuilder("street ").append(st.kind);
				for (int i = 0; i < st.n(); i++) sb.append(' ').append(Math.round(st.x[i])).append(',').append(Math.round(st.z[i])).append(',').append(st.level[i]);
				m.println(sb);
			}
			for (int[] f : plan.flak) m.println("flak " + f[0] + " " + f[1]);
		}
		System.out.println(String.format(Locale.ROOT, "WORLD city:%s radius %d streets %d street cells %d blocks %d %s %.1f s", name, plan.radius,
				plan.streets.size(), plan.street.size(), plan.size(), classLine(counts), (System.nanoTime() - t0) / 1e9));
		cityReport(w, c, name);
	}

	/** Classifies [x0, x0+w) × [z0, z0+h) and writes the grid; returns counts per class. */
	static int[] grid(File f, WorldClassify c, int x0, int z0, int w, int h) throws Exception {
		int nCols = w * h;
		float[] hgt = new float[nCols], need = new float[nCols], wall = new float[nCols];
		byte[] cls = new byte[nCols], dep = new byte[nCols];
		int[] counts = new int[16];
		for (int z = 0; z < h; z++)
			for (int x = 0; x < w; x++) {
				int i = z * w + x;
				c.classify(x0 + x, z0 + z);
				need[i] = Float.NaN;
				if (c.lastClass == GroundCell.CRUSH) {
					hgt[i] = (float) c.lastHeight;
					cls[i] = (byte) GroundCell.OPEN;
					need[i] = (float) c.lastDepth;
					WorldBlocks.Props tp = c.v.props(x0 + x, c.crushTop, z0 + z);
					wall[i] = (float) (c.crushTop + (tp.collides() ? tp.top : 1.0) - c.lastHeight);
				} else {
					hgt[i] = (float) c.lastHeight;
					cls[i] = (byte) c.lastClass;
					dep[i] = (byte) Math.min(127, Math.round(c.lastDepth * 4.0));
				}
				counts[c.lastClass & 15]++;
			}
		try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(f), 1 << 16)))) {
			o.writeBytes("GWD1");
			o.writeInt(x0);
			o.writeInt(z0);
			o.writeInt(w);
			o.writeInt(h);
			for (float v : hgt) o.writeFloat(v);
			o.write(cls);
			o.write(dep);
			for (float v : need) o.writeFloat(v);
			for (float v : wall) o.writeFloat(v);
		}
		return counts;
	}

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

	static String classLine(int[] counts) {
		StringBuilder sb = new StringBuilder("classes");
		for (int k = 0; k < counts.length; k++) if (counts[k] > 0) sb.append(' ').append(className(k)).append('=').append(counts[k]);
		return sb.toString();
	}

	/**
	 * Per road sample kind, the class of each lateral column of the 9 hard columns (lat −4..4) and of the two beyond (±5, ±6): what the
	 * ground AI reads across the road ("CLASS road:river bridge lat-4 SOLID=..").
	 */
	static void roadReport(RoadWorld w, WorldClassify c, String name) {
		int lat = 6;
		java.util.Map<String, int[]> tally = new java.util.TreeMap<>();
		for (RoadLine l : w.lines.values()) {
			for (int i = 0; i < l.n; i++) {
				if (!RoadKind.built(l.kind[i])) continue;
				double nx = -l.dz[i], nz = l.dx[i];
				for (int k = -lat; k <= lat; k++) {
					int x = (int) Math.round(l.x[i] + nx * k), z = (int) Math.round(l.z[i] + nz * k);
					c.classify(x, z);
					String key = RoadKind.name(l.kind[i]) + " lat" + (k < 0 ? "-" : "+") + Math.abs(k);
					tally.computeIfAbsent(key, q -> new int[16])[c.lastClass & 15]++;
				}
			}
		}
		for (java.util.Map.Entry<String, int[]> e : tally.entrySet()) System.out.println("CLASS road:" + name + " " + e.getKey() + " " + classLine(e.getValue()));
		// the hard width (pavement + shoulders, lat -4..4) read more than a block off the centreline's pavement, or as a hard / water class
		int hard = w.params.halfWidth + w.params.shoulders();
		java.util.Map<String, int[]> off = new java.util.TreeMap<>();
		java.util.Map<String, String> first = new java.util.HashMap<>();
		for (RoadLine l : w.lines.values()) {
			for (int i = 0; i < l.n; i++) {
				if (!RoadKind.built(l.kind[i])) continue;
				double nx = -l.dz[i], nz = l.dx[i];
				for (int k = -hard; k <= hard; k++) {
					int x = (int) Math.round(l.x[i] + nx * k), z = (int) Math.round(l.z[i] + nz * k);
					c.classify(x, z);
					String key = RoadKind.name(l.kind[i]) + (Math.abs(k) <= w.params.halfWidth ? " pavement" : " shoulder");
					int[] t = off.computeIfAbsent(key, q -> new int[2]);
					t[1]++;
					boolean bad = Double.isNaN(c.lastHeight) || Math.abs(c.lastHeight - l.y[i]) > 1.01 || c.lastClass == GroundCell.SOLID || c.lastClass == GroundCell.TREE
							|| c.lastClass == GroundCell.WATER || c.lastClass == GroundCell.LAVA || c.lastClass == GroundCell.UNKNOWN;
					if (bad) {
						t[0]++;
						first.putIfAbsent(key, x + "," + z + " lat " + k + " " + className(c.lastClass) + String.format(Locale.ROOT, " h %.2f pave %d", c.lastHeight, l.y[i]));
					}
				}
			}
		}
		for (java.util.Map.Entry<String, int[]> e : off.entrySet())
			System.out.println("DECK road:" + name + " " + e.getKey() + " off " + e.getValue()[0] + " of " + e.getValue()[1] + (first.containsKey(e.getKey()) ? " first " + first.get(e.getKey()) : ""));
	}

	/** Street cells by kind (carriageway / pavement / plaza): the classes the ground AI reads on them. */
	static void cityReport(CityWorld w, WorldClassify c, String name) {
		int[][] t = new int[3][16];
		for (java.util.Map.Entry<Long, Integer> e : w.plan.street.entrySet()) {
			long cell = e.getKey();
			Integer k = w.plan.streetKind.get(cell);
			int kind = k == null ? 0 : Math.max(0, Math.min(2, k));
			c.classify(CityPlan.cellX(cell), CityPlan.cellZ(cell));
			t[kind][c.lastClass & 15]++;
		}
		String[] names = {"carriageway", "pavement", "plaza"};
		for (int k = 0; k < 3; k++) System.out.println("CLASS city:" + name + " " + names[k] + " " + classLine(t[k]));
	}
}
