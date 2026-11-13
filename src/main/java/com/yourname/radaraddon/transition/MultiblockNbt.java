package com.yourname.radaraddon.transition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * CVBG-RAIL-1 §3.6 / review N1: block-position references inside a block entity's NBT, as a plain {@link Map} tree.
 * <ul>
 *   <li>Create's {@code Contraption.captureMultiblock} (0.5.1.j decompiled :614-628) rewrites a multiblock's
 *       {@code Controller} to contraption-local coordinates and keeps {@code LastKnownPos} only on a 1x1 controller (as
 *       a far sentinel); {@code addBlocksToWorld} turns {@code Controller} back into a world position and, where
 *       {@code LastKnownPos} is present, writes the sentinel and drops {@code Controller} (:995-998, :1029-1056). Our
 *       own writer does the same with {@link #toTarget}: local + S0, no rotation (the cells only translate).</li>
 *   <li>Any other {X, Y, Z} compound pointing inside the source shipyard box is a reference the writer cannot follow
 *       (a belt's controller, a linked block...): {@link #coordinateRefs} lists them so the install is refused.</li>
 * </ul>
 * NbtUtils.writeBlockPos writes {X, Y, Z} ints. Pure; top-level class.
 */
public final class MultiblockNbt {

	public static final String CONTROLLER = "Controller", LAST_KNOWN = "LastKnownPos";
	/** {@code BlockPos.ZERO.below(0x7FFFFFFE)}: Create's "moved, rebuild me" sentinel. */
	public static final int SENTINEL_Y = -0x7FFFFFFE;

	private MultiblockNbt() {}

	/**
	 * The NBT a cell gets when written at {@code s0 + local}: a copy; {@code Controller} (contraption-local) shifted by
	 * {@code s0}; with {@code LastKnownPos} present, the sentinel written and {@code Controller} dropped.
	 */
	public static Map<String, Object> toTarget(Map<String, Object> nbt, int s0x, int s0y, int s0z) {
		TreeMap<String, Object> out = new TreeMap<>(nbt);
		if (out.containsKey(LAST_KNOWN)) {
			out.put(LAST_KNOWN, pos(0, SENTINEL_Y, 0));
			out.remove(CONTROLLER);
			return out;
		}
		int[] c = readPos(out.get(CONTROLLER));
		if (c != null) {
			out.put(CONTROLLER, pos(c[0] + s0x, c[1] + s0y, c[2] + s0z));
		}
		return out;
	}

	/**
	 * Paths of {X, Y, Z} compounds inside [min, max] (inclusive) anywhere in {@code nbt}; for a multiblock block entity
	 * the top-level {@code Controller} and {@code LastKnownPos} are skipped (handled by {@link #toTarget}).
	 */
	public static List<String> coordinateRefs(Map<String, Object> nbt, boolean multiblock, int[] min, int[] max) {
		List<String> out = new ArrayList<>();
		walk(nbt, "", multiblock, min, max, out, 0);
		return out;
	}

	@SuppressWarnings("unchecked")
	private static void walk(Object v, String path, boolean multiblock, int[] min, int[] max, List<String> out, int depth) {
		if (depth > 32) {
			return;
		}
		if (v instanceof Map<?, ?> m) {
			int[] p = readPos(v);
			if (p != null && inside(p, min, max)) {
				out.add(path.isEmpty() ? "/" : path);
			}
			for (Map.Entry<?, ?> e : m.entrySet()) {
				String k = String.valueOf(e.getKey());
				if (depth == 0 && multiblock && (CONTROLLER.equals(k) || LAST_KNOWN.equals(k))) {
					continue;
				}
				walk(e.getValue(), path + "/" + k, multiblock, min, max, out, depth + 1);
			}
		} else if (v instanceof List<?> l) {
			for (int i = 0; i < l.size(); i++) {
				walk(l.get(i), path + "[" + i + "]", multiblock, min, max, out, depth + 1);
			}
		}
	}

	/**
	 * Gate-1 review M4: for the ledger, a multiblock cell's {@code Controller} as an offset from the cell itself (the
	 * ship side stores it absolute, the carriage side contraption-local - both give the same offset) and no
	 * {@code LastKnownPos} (Create rewrites it on capture). A non-controller fluid tank cell has no mounted storage
	 * (Create 0.5.1.j {@code MountedFluidStorage.canUseAsStorage} = controller only), so its NBT is compared.
	 */
	public static Map<String, Object> relativeForLedger(Map<String, Object> nbt, int cellX, int cellY, int cellZ) {
		TreeMap<String, Object> out = new TreeMap<>(nbt);
		out.remove(LAST_KNOWN);
		int[] c = readPos(out.get(CONTROLLER));
		if (c != null) {
			out.put(CONTROLLER, pos(c[0] - cellX, c[1] - cellY, c[2] - cellZ));
		}
		return out;
	}

	/** {X, Y, Z} ints of a compound written by NbtUtils.writeBlockPos; null if {@code v} is not one. */
	public static int[] readPos(Object v) {
		if (!(v instanceof Map<?, ?> m)) {
			return null;
		}
		Object x = m.get("X"), y = m.get("Y"), z = m.get("Z");
		if (x instanceof Integer a && y instanceof Integer b && z instanceof Integer c) {
			return new int[] {a, b, c};
		}
		return null;
	}

	public static Map<String, Object> pos(int x, int y, int z) {
		TreeMap<String, Object> m = new TreeMap<>();
		m.put("X", x);
		m.put("Y", y);
		m.put("Z", z);
		return m;
	}

	static boolean inside(int[] p, int[] min, int[] max) {
		return p[0] >= min[0] && p[0] <= max[0] && p[1] >= min[1] && p[1] <= max[1] && p[2] >= min[2] && p[2] <= max[2];
	}
}
