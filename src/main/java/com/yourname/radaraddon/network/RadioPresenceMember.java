package com.yourname.radaraddon.network;

/**
 * 同频在听成员。必须独立顶层类，禁止 {@code RadioPresencePacket$Member}。
 */
public final class RadioPresenceMember {
	public final String callsign;
	public final boolean ptt;

	public RadioPresenceMember(String callsign, boolean ptt) {
		this.callsign = callsign == null ? "?" : callsign;
		this.ptt = ptt;
	}
}
