package com.yourname.radaraddon.wingman;

/**
 * 返航内部阶段。不改 {@link WingmanMode} ordinal。
 */
public enum WingmanApproachPhase {
	NONE,
	HIGH,
	ALIGN,
	GLIDE,
	LAND,
	GOAROUND;

	public static WingmanApproachPhase byOrdinal(int i) {
		WingmanApproachPhase[] all = values();
		if (i < 0 || i >= all.length) return NONE;
		return all[i];
	}

	/** 从站台 status 里抠 ILS 阶段，避免再改条带包布局。 */
	public static String fromStatus(String status) {
		if (status == null || status.isEmpty()) return "";
		if (status.contains("GOAROUND")) return "GOAROUND";
		if (status.contains("GLIDE")) return "GLIDE";
		if (status.contains("ALIGN")) return "ALIGN";
		if (status.contains("HIGH")) return "HIGH";
		if (status.contains("LAND")) return "LAND";
		return "";
	}
}
