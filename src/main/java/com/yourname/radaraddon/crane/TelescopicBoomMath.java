package com.yourname.radaraddon.crane;

/**
 * Telescopic boom numbers (PL-011). Pure: no Minecraft types, so tools/ai/test_telescopic_boom.py compiles and runs it.
 * <p>
 * A boom is N {@code telescopic_boom} blocks in a row facing the same way (N &le; {@link #MAX_SECTIONS}). Retracted it is
 * N blocks long; the tip carries the next level of the turret tree, which slides out by an extension e in [0, N] blocks,
 * so the boom is N + e long and 2N fully out. The extension is the linear level's "angle".
 */
public final class TelescopicBoomMath {

	/** Sections per boom; further blocks in the row are plain blocks of the host. */
	public static final int MAX_SECTIONS = 16;
	/** Extension speed, blocks per second. */
	public static final float DEFAULT_SLEW = 2.0F, MIN_SLEW = 0.25F, MAX_SLEW = 8.0F;
	/** Client re-snap threshold for a linear level (blocks); the turret one (12 degrees) would be 12 blocks here. */
	public static final float RESNAP = 0.25F;
	/** Sample depth into the moved leading block (blocks): the step is at most MAX_SLEW / 20 = 0.4, so 0.45 covers it. */
	public static final double PROBE = 0.45;
	/**
	 * In-plane sample offsets on a leading face (blocks, in the block's own face axes): a 3x3 grid inset
	 * {@link #FACE_INSET} from the edges. A face turned against the world grid sweeps up to nine cells; the grid spacing
	 * (0.45) is below a cell's inscribed radius (0.5), so every cell the face enters holds a sample (review 11-03).
	 */
	public static final double FACE_INSET = 0.45;
	public static final double[][] FACE_SAMPLES = {
			{-FACE_INSET, -FACE_INSET}, {-FACE_INSET, 0.0}, {-FACE_INSET, FACE_INSET},
			{0.0, -FACE_INSET}, {0.0, 0.0}, {0.0, FACE_INSET},
			{FACE_INSET, -FACE_INSET}, {FACE_INSET, 0.0}, {FACE_INSET, FACE_INSET}};
	/**
	 * Inner section cross-section: 14 px (half 0.4375), a little thinner than the 16 px outer section (user 11-03:
	 * "粗细小一点"), so it fits inside the outer chords; seen through the open outer lattice.
	 */
	public static final float SLEEVE_HALF = 0.4375F;

	private TelescopicBoomMath() {}

	/** Answers whether the block {@code k} places behind the tip (k = 1, 2, ...) is a section of the same boom. */
	public interface Behind {
		boolean section(int k);
	}

	/** Number of sections of the boom ending at a tip: the tip plus the same-facing booms behind it, at most 16. */
	public static int chainLength(Behind behind) {
		int n = 1;
		while (n < MAX_SECTIONS && behind != null && behind.section(n)) {
			n++;
		}
		return n;
	}

	/** Full extension of an N-section boom (blocks): every section doubles, so N more. */
	public static float reach(int sections) {
		return clampInt(sections, 1, MAX_SECTIONS);
	}

	/** Boom length (blocks) at an extension: N retracted, 2N fully out. */
	public static float length(int sections, float extension) {
		return reach(sections) + clamp(extension, 0.0F, reach(sections));
	}

	public static float clampSlew(float blocksPerSecond) {
		if (Float.isNaN(blocksPerSecond)) {
			return DEFAULT_SLEW;
		}
		return clamp(blocksPerSecond, MIN_SLEW, MAX_SLEW);
	}

	/** Limits of a linear level: inside [0, reach], ordered. Returns {min, max}. */
	public static float[] clampLimits(float min, float max, float reach) {
		float lo = clamp(Float.isNaN(min) ? 0.0F : min, 0.0F, reach);
		float hi = clamp(Float.isNaN(max) ? reach : max, 0.0F, reach);
		return lo <= hi ? new float[] {lo, hi} : new float[] {hi, lo};
	}

	/**
	 * One servo step toward {@code target} at {@code slew} blocks/s inside [min, max]; when extending, never past
	 * {@code forwardLimit} (the last free offset found by the obstruction probe; +infinity when nothing is checked).
	 */
	public static float step(float angle, float target, float slew, float min, float max, float forwardLimit) {
		float dest = clamp(target, min, max);
		float stepMax = clampSlew(slew) / 20.0F;
		float next = angle + clamp(dest - angle, -stepMax, stepMax);
		if (next > angle && next > forwardLimit) {
			next = Math.max(angle, forwardLimit);
		}
		return clamp(next, min, max);
	}

	/** Redstone 0-15 to an extension target: linear over [min, max]. */
	public static float redstoneTarget(int signal, float min, float max) {
		int s = clampInt(signal, 0, 15);
		return min + (max - min) * s / 15.0F;
	}

	/**
	 * The inner section: N one-block lattice cells, measured from the tip's front face along the boom, that live inside
	 * the outer sections and slide out with the moving level - cell i spans [e - N + i, e - N + i + 1], so retracted it
	 * sits exactly inside the N outer sections and fully out it spans [0, N] beyond the tip. User 11-03: the inner part
	 * is in the outer sections too and moves; it must not grow out of nothing, nor be shorter than an outer section.
	 * Returns N rows {start, end, halfWidth, vStart} (vStart 0: whole cells), ordered from the inner end.
	 */
	public static float[][] sleeves(int sections, float extension) {
		int n = clampInt(sections, 1, MAX_SECTIONS);
		float e = clamp(extension, 0.0F, n);
		float[][] out = new float[n][];
		for (int i = 0; i < n; i++) {
			float start = e - n + i;
			out[i] = new float[] {start, start + 1.0F, SLEEVE_HALF, 0.0F};
		}
		return out;
	}

	static float clamp(float v, float lo, float hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	static int clampInt(int v, int lo, int hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
