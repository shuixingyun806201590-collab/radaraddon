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

	private AcmToggle() {
	}

	public static boolean enabled(ServerLevel sl) {
		if (sl == null) return false;
		MinecraftServer s = sl.getServer();
		if (s == null) return false;
		if (server.get() != s) refresh(s);
		return enabled;
	}

	public static double aggression() {
		return aggression;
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
