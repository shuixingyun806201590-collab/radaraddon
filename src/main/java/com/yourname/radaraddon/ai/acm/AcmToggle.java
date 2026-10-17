package com.yourname.radaraddon.ai.acm;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.lang.ref.WeakReference;

/**
 * Cached read of {@link AcmSavedData} for the 20 Hz path: one identity check per call, the SavedData is
 * read again only when the server instance changes or the command changed it. Default OFF.
 */
public final class AcmToggle {
	private static volatile WeakReference<MinecraftServer> server = new WeakReference<>(null);
	private static volatile boolean enabled;
	private static volatile double aggression = AcmFireControl.DEFAULT_AGGRESSION;
	private static volatile int tier = AcmTier.DEFAULT;
	private static volatile double trainAggression = Double.NaN;

	private AcmToggle() {
	}

	public static boolean enabled(ServerLevel sl) {
		if (sl == null) return false;
		MinecraftServer s = sl.getServer();
		if (s == null) return false;
		if (server.get() != s) refresh(s);
		return enabled;
	}

	/**
	 * Per-aircraft switch: a driven bench round (ACM training) may force ACM on or off for a ship
	 * ({@link AcmGenomes#acmOverride}); every other ship follows {@link #enabled(ServerLevel)}.
	 */
	public static boolean enabled(ServerLevel sl, long shipId) {
		boolean global = enabled(sl);
		if (sl == null) return false;
		Boolean side = AcmGenomes.acmOverride(shipId);
		return side != null ? side.booleanValue() : global;
	}

	public static double aggression() {
		double o = trainAggression;
		return Double.isFinite(o) ? o : aggression;
	}

	/**
	 * Training runs evaluate genomes at the default server aggression without touching the saved setting:
	 * in-memory only (a crash or restart loses it, so the saved /radar_acm aggression is never changed).
	 * NaN clears it.
	 */
	public static void trainingAggression(double a) {
		trainAggression = Double.isFinite(a) ? Math.max(0.0, Math.min(1.0, a)) : Double.NaN;
	}

	public static boolean trainingOverride() {
		return Double.isFinite(trainAggression);
	}

	/** Difficulty tier (AcmTier) of the server last read by {@link #enabled}. */
	public static int tier() {
		return tier;
	}

	public static void refresh(MinecraftServer s) {
		if (s == null) return;
		try {
			AcmSavedData data = AcmSavedData.get(s);
			enabled = data.enabled();
			aggression = data.aggression();
			tier = data.tier();
		} catch (Throwable t) {
			enabled = false;
			aggression = AcmFireControl.DEFAULT_AGGRESSION;
			tier = AcmTier.DEFAULT;
		}
		server = new WeakReference<>(s);
	}
}
