package com.yourname.radaraddon.network;

/**
 * 数据链目录行。必须独立顶层类，禁止 {@code DataLinkStatusPacket$Row}。
 */
public record DataLinkStatusRow(String callsign, byte kind, int contacts, boolean sameShip, boolean selected, float distM) {
	public String kindLabel() {
		return kind == 1 ? "AE" : "SR";
	}
}
