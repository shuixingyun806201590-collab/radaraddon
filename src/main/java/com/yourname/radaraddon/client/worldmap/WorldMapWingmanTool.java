package com.yourname.radaraddon.client.worldmap;

/**
 * 站台 GPS 图互斥工具。必须顶层类，禁止塞进 Screen。
 */
public enum WorldMapWingmanTool {
	GOTO,
	ORBIT,
	ISR,
	STRIKE;

	public String labelZh() {
		return switch (this) {
			case GOTO -> "前往";
			case ORBIT -> "盘旋";
			case ISR -> "前出";
			case STRIKE -> "打击";
		};
	}
}
