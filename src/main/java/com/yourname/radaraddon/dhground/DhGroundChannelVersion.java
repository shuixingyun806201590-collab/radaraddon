package com.yourname.radaraddon.dhground;

/**
 * Which other side's dh_ground channel version is taken, either way: only this one ({@link DhGroundNetwork#VERSION}). An older
 * client (2 or 3, or one without the mod's channel) with this server, or this client with an older server, is turned away by
 * Forge's handshake with a channel mismatch: both sides need the same jar (as for 2 in 0.1.6.7). Apart from DhGroundNetwork so
 * that it can be checked without making the channel (PacketProbe).
 */
public final class DhGroundChannelVersion {
	/** V9 road materials and a separate roads-only observation flag. */
	public static final String VERSION = "18";

	private DhGroundChannelVersion() {
	}

	public static boolean accepts(String other) {
		return VERSION.equals(other);
	}
}
