package com.yourname.radaraddon.dhground.client;

/**
 * FAR-MESH stutter (11-24): a copy of DhGroundFrameClock's figures since its last reset (DhGroundFrameClock.snapshot()), for the
 * field self-check to read instead of keeping its own. Parts by index (DhGroundFrameClock.TICK ... SWAP; `names`): ns in all,
 * times, the most one time took, the most in one frame. `frames`: this module's render-thread ns a frame, oldest first (the last
 * 4096); `whole`: whole frames' ns (mesh on or off). Allocation -1 where the JVM does not tell. Top-level (project rule).
 */
public final class DhGroundFrameTimes {
	public final String[] names;
	public final long[] totalNs, count, onceMostNs, frameMostNs, frames, whole;
	public final long mostFrameNs, mostWholeNs, renderAllocated, workerAllocated;
	public final double lowestFps, seconds;
	/** FM2-0 §2, a frame each as `frames`: bytes to the GPU, uploads, backlog at its end; tier swaps {ns since reset, tier, parts, kept, vertices, ns}, oldest first. */
	public final long[] frameBytes;
	public final int[] frameUploads, frameBacklog;
	public final long[][] swaps;

	DhGroundFrameTimes(String[] names, long[] totalNs, long[] count, long[] onceMostNs, long[] frameMostNs, long[] frames, long[] whole, long mostFrameNs, long mostWholeNs,
		double lowestFps, long renderAllocated, long workerAllocated, double seconds, long[] frameBytes, int[] frameUploads, int[] frameBacklog, long[][] swaps) {
		this.frameBytes = frameBytes;
		this.frameUploads = frameUploads;
		this.frameBacklog = frameBacklog;
		this.swaps = swaps;
		this.names = names;
		this.totalNs = totalNs;
		this.count = count;
		this.onceMostNs = onceMostNs;
		this.frameMostNs = frameMostNs;
		this.frames = frames;
		this.whole = whole;
		this.mostFrameNs = mostFrameNs;
		this.mostWholeNs = mostWholeNs;
		this.lowestFps = lowestFps;
		this.renderAllocated = renderAllocated;
		this.workerAllocated = workerAllocated;
		this.seconds = seconds;
	}

	/** The q-quantile (0..1) of `ns` (any order), ns; 0 if empty. */
	public static long quantile(long[] ns, double q) {
		if (ns.length == 0) return 0;
		long[] s = ns.clone();
		java.util.Arrays.sort(s);
		return s[Math.min(s.length - 1, (int) (q * s.length))];
	}
}
