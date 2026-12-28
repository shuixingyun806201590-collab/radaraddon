package com.yourname.radaraddon.dhground.client;

import java.util.Locale;

/**
 * FAR-MESH stutter (11-24): what this module costs the render thread a frame, for /radar_farmesh status. A frame is from one
 * AFTER_SKY to the next; within it the mesh's client tick, the tiles' arrival and its own render stage are added up. Kept: the
 * last KEPT frames' totals (p99 and most) and the most of each part; bytes allocated on the render thread within those parts and
 * on the mesh's own threads, as MB a second since the last reset. Render thread, but for workerAllocated (any thread).
 * Top-level (project rule).
 */
final class DhGroundFrameClock {
	/** Top-level parts (they make up the frame's total) and the pieces within them (counted apart, not added again). */
	// Aligned with COMP_G's AFTER_SKY interval. CPU submission, no queries or readback.
	static final long[] GROUND_PHASES = new long[6];
	static final int TICK = 0, ACCEPT = 1, RENDER = 2, PARTS = 3;
	static final int RINGS = 3, ASK = 4, COVER = 5, COLOURS = 6, UPLOAD = 7, SWAP = 8, COMP_G = 9, COMP_W = 10, TRUTH = 11, TRUTH_TEX = 12, ALL = 13;
	static final String[] NAMES = {"tick", "tiles come", "render stage", "rings", "asks", "drawn tiles handed over", "colours put in", "parts uploaded", "tiers swapped", "composite ground pass", "composite water pass", "true columns taken and laid in", "true columns' colour steps"};
	/** Each part since the reset: ns in all, times, the most one time took, the most in one frame. */
	private static final long[] TOTAL = new long[ALL], COUNT = new long[ALL], ONCE_MOST = new long[ALL];
	private static final int KEPT = 4096;
	private static final long[] FRAMES = new long[KEPT];
	/**
	 * FM2-0 §2: each frame's bytes sent to the GPU (vertex parts and colour texels), how many uploads, and the backlog at its end
	 * (parts built and waiting, tiles' colours worked out or being worked out, tiers to build); the tier swaps as events.
	 */
	private static final long[] FRAME_BYTES = new long[KEPT];
	private static final int[] FRAME_UPLOADS = new int[KEPT], FRAME_BACKLOG = new int[KEPT];
	private static long bytesNow, bytesMost;
	private static int uploadsNow, backlogNow, backlogMost;
	/** Swap events, the last SWAPS_KEPT: {ns since reset, tier, parts, parts kept, vertices, ns the swap took}. */
	private static final int SWAPS_KEPT = 64;
	private static final long[][] SWAPS = new long[SWAPS_KEPT][];
	private static int swapN;
	private static int frames;
	private static long now, most, allocated, since = System.nanoTime();
	private static final long[] PART_NOW = new long[ALL], PART_MOST = new long[ALL];
	private static final java.util.concurrent.atomic.AtomicLong WORKER = new java.util.concurrent.atomic.AtomicLong();
	private static final com.sun.management.ThreadMXBean MX = mx();
	private static long alloc0;
	/**
	 * The whole frame (mesh on or off: for the user's same-route on / off comparison): AFTER_SKY to AFTER_SKY, the longest, its
	 * p99, the lowest frames-a-second over whole seconds. A gap over PAUSED (a menu, the game paused) is not a frame.
	 */
	private static final long PAUSED = 2_000_000_000L;
	private static final long[] WHOLE = new long[KEPT];
	private static int wholeN, secondFrames, recentWholeN;
	private static long lastFrame, wholeMost, secondStart;
	private static double lowestFps = Double.MAX_VALUE;

	private DhGroundFrameClock() {
	}

	private static com.sun.management.ThreadMXBean mx() {
		try {
			java.lang.management.ThreadMXBean b = java.lang.management.ManagementFactory.getThreadMXBean();
			if (b instanceof com.sun.management.ThreadMXBean s && s.isThreadAllocatedMemorySupported()) {
				if (!s.isThreadAllocatedMemoryEnabled()) s.setThreadAllocatedMemoryEnabled(true);
				return s;
			}
		} catch (Throwable notThere) {
			// (another JVM: no allocation figures)
		}
		return null;
	}

	/** Bytes this thread has allocated so far (-1: not known). */
	static long threadAllocated() {
		return MX == null ? -1 : MX.getCurrentThreadAllocatedBytes();
	}

	static long start() {
		alloc0 = threadAllocated();
		return System.nanoTime();
	}

	static void end(int part, long t0) {
		long d = System.nanoTime() - t0;
		now += d;
		count(part, d);
		long a = threadAllocated();
		if (a >= 0 && alloc0 >= 0) allocated += a - alloc0;
	}

	/** A piece within a top-level part (rings within the tick, ...): counted for itself, not added to the frame again. */
	static void sub(int part, long ns) {
		count(part, ns);
	}

	private static void count(int part, long ns) {
		PART_NOW[part] += ns;
		TOTAL[part] += ns;
		COUNT[part]++;
		ONCE_MOST[part] = Math.max(ONCE_MOST[part], ns);
	}

	/** Bytes sent to the GPU in one upload this frame (a part's vertices, a tile's texels). */
	static void uploaded(long bytes) {
		bytesNow += bytes;
		uploadsNow++;
	}

	/** The backlog now (the last said in a frame is its end's). */
	static void backlog(int n) {
		backlogNow = n;
	}

	/** A tier's buffer swapped: its parts, those kept unchanged, its vertices, the swap's ns. */
	static void swapped(int tier, int parts, int kept, int vertices, long ns) {
		SWAPS[swapN++ % SWAPS_KEPT] = new long[] {System.nanoTime() - since, tier, parts, kept, vertices, ns};
	}

	/** Render-thread time this module has spent in the frame so far, the part running now not counted (ns). */
	static long spent() {
		return now;
	}

	/** Bytes a worker of the mesh allocated in one job (from threadAllocated() before and after). */
	static void workerAllocated(long before) {
		long a = threadAllocated();
		if (a >= 0 && before >= 0) WORKER.addAndGet(a - before);
	}

	/** The frame before is over (AFTER_SKY): its total kept. */
	/** The last whole frame's length (ns; 0 none yet, or after a pause): the tiles' arrival budget scales with it (low frame rates). */
	private static long lastWholeNs;

	static long frameStamp() { return lastFrame; }

	static long lastWhole() {
		return lastWholeNs;
	}

	private static final long[] MEDIAN = new long[8];

	/** The median of the last 8 whole frames (ns; 0 too few yet): the arrival budget's frame length (AIRC 11-25, no feedback). */
	static long wholeMedian() {
		int n = recentWholeN;
		if (n < 3) return lastWholeNs;
		for (int i = 0; i < n; i++) MEDIAN[i] = WHOLE[(wholeN - 1 - i) % KEPT];
		java.util.Arrays.sort(MEDIAN, 0, n);
		return MEDIAN[n / 2];
	}

	static void frame() {
		long t = System.nanoTime();
		DhGroundFrameTrace.frame(t, PART_NOW, lastFrame == 0 || t - lastFrame >= PAUSED);
		if (lastFrame != 0 && t - lastFrame < PAUSED) {
			long d = t - lastFrame;
			lastWholeNs = d;
			WHOLE[wholeN++ % KEPT] = d;
			recentWholeN = Math.min(MEDIAN.length, recentWholeN+1);
			wholeMost = Math.max(wholeMost, d);
			secondFrames++;
			if (t - secondStart >= 1_000_000_000L) {
				lowestFps = Math.min(lowestFps, secondFrames * 1e9 / (t - secondStart));
				secondStart = t;
				secondFrames = 0;
			}
		} else {
			lastWholeNs=0;
			recentWholeN=0; // pause: preserve long-run statistics, not stale scheduling samples
			secondStart = t;
			secondFrames = 0;
		}
		java.util.Arrays.fill(GROUND_PHASES, 0L);
		lastFrame = t;
		FRAME_BYTES[frames % KEPT] = bytesNow;
		FRAME_UPLOADS[frames % KEPT] = uploadsNow;
		FRAME_BACKLOG[frames % KEPT] = backlogNow;
		bytesMost = Math.max(bytesMost, bytesNow);
		backlogMost = Math.max(backlogMost, backlogNow);
		bytesNow = 0;
		uploadsNow = 0;
		FRAMES[frames++ % KEPT] = now;
		most = Math.max(most, now);
		for (int p = 0; p < ALL; p++) {
			PART_MOST[p] = Math.max(PART_MOST[p], PART_NOW[p]);
			PART_NOW[p] = 0;
		}
		now = 0;
	}

	static void reset() {
		frames = 0;
		most = allocated = 0;
		bytesNow = bytesMost = 0;
		uploadsNow = backlogMost = 0;
		swapN = 0;
		wholeN = secondFrames = recentWholeN = 0;
		lastWholeNs=0;
		wholeMost = 0;
		lowestFps = Double.MAX_VALUE;
		secondStart = lastFrame = System.nanoTime();
		WORKER.set(0);
		java.util.Arrays.fill(PART_MOST, 0);
		java.util.Arrays.fill(TOTAL, 0);
		java.util.Arrays.fill(COUNT, 0);
		java.util.Arrays.fill(ONCE_MOST, 0);
		since = System.nanoTime();
	}

	static String flightStats() {
        int n = Math.min(wholeN, KEPT);
        if (n < 2) return "";
        long[] recent = java.util.Arrays.copyOf(WHOLE, n);
        java.util.Arrays.sort(recent);
        return String.format(Locale.ROOT, " frame_ms median=%.2f p99=%.2f n=%d",
                recent[n / 2] / 1e6, recent[Math.min(n - 1, (int) (n * .99))] / 1e6, n);
    }

    static String status() {
		int n = Math.max(1, Math.min(frames, KEPT));
		long[] a = java.util.Arrays.copyOf(FRAMES, n);
		java.util.Arrays.sort(a);
		double secs = Math.max(1e-3, (System.nanoTime() - since) / 1e9);
		StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "; render thread a frame, this mod (last %d frames): median %.2f ms, p99 %.2f ms, at most %.2f ms since reset (",
			n, a[n / 2] / 1e6, a[Math.min(n - 1, (int) (n * 0.99))] / 1e6, most / 1e6));
		for (int p = 0; p < ALL; p++) b.append(p == 0 ? "" : ", ").append(NAMES[p]).append(String.format(Locale.ROOT, " %.2f", PART_MOST[p] / 1e6));
		b.append(" ms at most in a frame); allocated ");
		b.append(MX == null ? "? (not known on this JVM)" : String.format(Locale.ROOT, "%.1f MB/s on the render thread, %.1f MB/s on the mesh's own threads over %.0f s", allocated / secs / 1e6, WORKER.get() / secs / 1e6, secs));
		int w = Math.min(wholeN, KEPT);
		if (w > 0) {
			long[] f = java.util.Arrays.copyOf(WHOLE, w);
			java.util.Arrays.sort(f);
			b.append(String.format(Locale.ROOT, "; whole frame (mesh on or off): lowest fps over a second %s, longest frame %.1f ms, p99 %.1f ms, median %.1f ms",
				lowestFps == Double.MAX_VALUE ? "-" : String.format(Locale.ROOT, "%.0f", lowestFps), wholeMost / 1e6, f[Math.min(w - 1, (int) (w * 0.99))] / 1e6, f[w / 2] / 1e6));
		}
		long[] by = java.util.Arrays.copyOf(FRAME_BYTES, n);
		java.util.Arrays.sort(by);
		b.append(String.format(Locale.ROOT, "; uploaded a frame: median %.0f KB, p99 %.0f KB, at most %.0f KB; backlog at most %d, now %d; tier swaps %d",
			by[n / 2] / 1024.0, by[Math.min(n - 1, (int) (n * 0.99))] / 1024.0, bytesMost / 1024.0, backlogMost, backlogNow, swapN));
		b.append(" (/radar_farmesh resetstats starts these again)");
		return b.toString();
	}

	/**
	 * Everything kept, for the self-check (DhGroundSelfCheck) and the bench: a copy, safe to keep. Render thread.
	 */
	static DhGroundFrameTimes snapshot() {
		int n = Math.min(frames, KEPT), w = Math.min(wholeN, KEPT);
		long[] f = new long[n], wh = new long[w];
		// (oldest first)
		for (int i = 0; i < n; i++) f[i] = FRAMES[(frames - n + i) % KEPT];
		for (int i = 0; i < w; i++) wh[i] = WHOLE[(wholeN - w + i) % KEPT];
		long[] fb = new long[n];
		int[] fu = new int[n], fl = new int[n];
		for (int i = 0; i < n; i++) {
			int at = (frames - n + i) % KEPT;
			fb[i] = FRAME_BYTES[at];
			fu[i] = FRAME_UPLOADS[at];
			fl[i] = FRAME_BACKLOG[at];
		}
		int sw = Math.min(swapN, SWAPS_KEPT);
		long[][] swaps = new long[sw][];
		for (int i = 0; i < sw; i++) swaps[i] = SWAPS[(swapN - sw + i) % SWAPS_KEPT].clone();
		return new DhGroundFrameTimes(NAMES.clone(), TOTAL.clone(), COUNT.clone(), ONCE_MOST.clone(), PART_MOST.clone(), f, wh, most, wholeMost,
			lowestFps == Double.MAX_VALUE ? -1 : lowestFps, MX == null ? -1 : allocated, MX == null ? -1 : WORKER.get(), (System.nanoTime() - since) / 1e9, fb, fu, fl, swaps);
	}
}
