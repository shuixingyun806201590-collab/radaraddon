package com.yourname.radaraddon.wingman;

/**
 * 一期飞控模式。顶层枚举，禁止塞进 Screen / EventBus。
 */
public enum WingmanMode {
	FOLLOW,
	ORBIT,
	RTB,
	HOLD,
	GPS;

	public static WingmanMode byOrdinal(int i) {
		WingmanMode[] all = values();
		if (i < 0 || i >= all.length) return HOLD;
		return all[i];
	}

	public String labelZh() {
		if (this == FOLLOW) return "跟随";
		if (this == ORBIT) return "盘旋";
		if (this == RTB) return "返航";
		if (this == GPS) return "GPS";
		return "待命";
	}
}
