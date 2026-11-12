import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * GV-20: loads a world the real road / town generator built and the game's terrain rules classified ({@code tools/ai/ground_world/
 * WorldExport}: "NAME.gw" grid + "NAME.meta" text) into a {@link SynthTerrain}, optionally a crop of it; and reads the metadata (road
 * centrelines "line id a b state x,z,y,kind ...", nodes, a town's centre / square / streets). The worlds are exported into a folder named
 * by the system property {@code gw.dir} (the test scripts export them before running a bench; absent = no world scenarios).
 */
final class WorldGrid {
	private WorldGrid() {
	}

	/** The export folder ({@code -Dgw.dir=}), null when none. */
	static File dir() {
		String d = System.getProperty("gw.dir");
		if (d == null || d.isEmpty()) return null;
		File f = new File(d);
		return f.isDirectory() ? f : null;
	}

	static boolean has(String name) {
		File d = dir();
		return d != null && new File(d, name + ".gw").isFile() && new File(d, name + ".meta").isFile();
	}

	/** The whole grid. */
	static SynthTerrain load(String name, double fordLimit) {
		return load(name, fordLimit, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
	}

	/** The part of the grid in [ax, bx) × [az, bz) (clipped to it). */
	static SynthTerrain load(String name, double fordLimit, int ax, int az, int bx, int bz) {
		File f = new File(dir(), name + ".gw");
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f), 1 << 16), 1 << 16))) {
			byte[] magic = new byte[4];
			in.readFully(magic);
			if (!new String(magic, StandardCharsets.US_ASCII).equals("GWD1")) throw new IOException("not a GWD1 grid: " + f);
			int x0 = in.readInt(), z0 = in.readInt(), w = in.readInt(), h = in.readInt();
			int n = w * h;
			float[] hgt = new float[n], need = new float[n], wall = new float[n];
			byte[] cls = new byte[n], dep = new byte[n];
			for (int i = 0; i < n; i++) hgt[i] = in.readFloat();
			in.readFully(cls);
			in.readFully(dep);
			for (int i = 0; i < n; i++) need[i] = in.readFloat();
			for (int i = 0; i < n; i++) wall[i] = in.readFloat();
			int cx0 = Math.max(x0, ax), cz0 = Math.max(z0, az), cx1 = Math.min(x0 + w, bx), cz1 = Math.min(z0 + h, bz);
			SynthTerrain t = new SynthTerrain(cx0, cz0, cx1 - cx0, cz1 - cz0, fordLimit);
			for (int z = cz0; z < cz1; z++)
				for (int x = cx0; x < cx1; x++) {
					int i = (z - z0) * w + (x - x0), j = t.idx(x, z);
					t.hgt[j] = Float.isNaN(hgt[i]) ? 0f : hgt[i];
					t.cls[j] = cls[i];
					t.depth[j] = dep[i];
					t.crushNeed[j] = need[i];
					t.wall[j] = Float.isNaN(need[i]) ? 0f : wall[i];
				}
			return t;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The metadata lines split on spaces. */
	static List<String[]> meta(String name) {
		List<String[]> out = new ArrayList<>();
		try {
			for (String l : Files.readAllLines(new File(dir(), name + ".meta").toPath(), StandardCharsets.UTF_8)) if (!l.isEmpty()) out.add(l.split(" "));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return out;
	}

	/** A built road's centreline from the metadata: samples {x, z, y, kind}. */
	static final class Line {
		final int id, a, b;
		final int[] x, z, y, kind;

		Line(String[] p) {
			id = Integer.parseInt(p[1]);
			a = Integer.parseInt(p[2]);
			b = Integer.parseInt(p[3]);
			int n = p.length - 5;
			x = new int[n];
			z = new int[n];
			y = new int[n];
			kind = new int[n];
			for (int i = 0; i < n; i++) {
				String[] q = p[5 + i].split(",");
				x[i] = Integer.parseInt(q[0]);
				z[i] = Integer.parseInt(q[1]);
				y[i] = Integer.parseInt(q[2]);
				kind[i] = Integer.parseInt(q[3]);
			}
		}

		int n() {
			return x.length;
		}

		/** First sample index of the first run of {@code k} (or -1), from {@code from}. */
		int first(int k, int from) {
			for (int i = Math.max(0, from); i < x.length; i++) if (kind[i] == k) return i;
			return -1;
		}

		/** Last sample of the run of the kind at {@code i}. */
		int runEnd(int i) {
			int j = i;
			while (j + 1 < x.length && kind[j + 1] == kind[i]) j++;
			return j;
		}
	}

	static List<Line> lines(String name) {
		List<Line> out = new ArrayList<>();
		for (String[] p : meta(name)) if (p[0].equals("line")) out.add(new Line(p));
		return out;
	}

	/** A town street from the metadata: samples {x, z, level}. */
	static final class Street {
		final int kind;
		final int[] x, z, level;

		Street(String[] p) {
			kind = Integer.parseInt(p[1]);
			int n = p.length - 2;
			x = new int[n];
			z = new int[n];
			level = new int[n];
			for (int i = 0; i < n; i++) {
				String[] q = p[2 + i].split(",");
				x[i] = Integer.parseInt(q[0]);
				z[i] = Integer.parseInt(q[1]);
				level[i] = Integer.parseInt(q[2]);
			}
		}

		int n() {
			return x.length;
		}
	}

	static List<Street> streets(String name) {
		List<Street> out = new ArrayList<>();
		for (String[] p : meta(name)) if (p[0].equals("street")) out.add(new Street(p));
		return out;
	}

	/** The "city" line: cx, cz, radius, entry, capital, squareX, squareZ, squareRadius, squareLevel, avenues. */
	/** PL-016 S5: the town's siege sector seeds as exported: {kind, x, z, level} each (the square first). */
	static List<double[]> seeds(String name) {
		List<double[]> out = new ArrayList<>();
		for (String[] p : meta(name)) {
			if (!p[0].equals("seed")) continue;
			out.add(new double[] {Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4])});
		}
		return out;
	}

	static double[] city(String name) {
		for (String[] p : meta(name)) {
			if (!p[0].equals("city")) continue;
			double[] v = new double[p.length - 1];
			for (int i = 1; i < p.length; i++) v[i - 1] = Double.parseDouble(p[i]);
			return v;
		}
		return null;
	}
}
