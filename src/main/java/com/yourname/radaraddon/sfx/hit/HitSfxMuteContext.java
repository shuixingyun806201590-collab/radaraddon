package com.yourname.radaraddon.sfx.hit;

/**
 * SFX-HIT-1 M8 single slot (client render thread only): CBC's backup hit effects get no entity type, so
 * {@code CBCClientHandlers.playBlockHitEffect} puts the round's namespace here on entry and clears it on exit.
 * Null = not inside that call: do not mute.
 */
public final class HitSfxMuteContext {
	private static String namespace;

	private HitSfxMuteContext() {}

	public static void enter(String ns) { namespace = ns; }

	public static void exit() { namespace = null; }

	public static String namespace() { return namespace; }
}
