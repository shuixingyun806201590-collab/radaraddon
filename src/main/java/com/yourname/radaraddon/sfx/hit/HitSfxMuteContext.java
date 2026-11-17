package com.yourname.radaraddon.sfx.hit;

/**
 * SFX-HIT-1 M8 single slot (client render thread only): CBC's backup hit effects get no entity type, so
 * {@code CBCClientHandlers.playBlockHitEffect} puts the round's namespace here on entry and clears it on exit.
 * Null = not inside that call: do not mute.
 */
public final class HitSfxMuteContext {
	private static String namespace;
	private static boolean replaced;

	private HitSfxMuteContext() {}

	/** @param replacedByUs false for a non-water liquid hit (we report only water, so CBC's sound must stay) */
	public static void enter(String ns, boolean replacedByUs) {
		namespace = ns;
		replaced = replacedByUs;
	}

	public static void exit() {
		namespace = null;
		replaced = false;
	}

	public static String namespace() { return namespace; }

	public static boolean replaced() { return replaced; }
}
