package com.yourname.radaraddon.debug;

/**
 * Gate for the local "agent log" probes that append to D:/5/debug-*.log synchronously on the server/render
 * thread. Off by default (release and normal play); enable with JVM flag {@code -Dradaraddon.debugProbe=true}.
 */
public final class DebugProbe {
	public static final boolean ON = Boolean.getBoolean("radaraddon.debugProbe");

	private DebugProbe() {
	}
}
