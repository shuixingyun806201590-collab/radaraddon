package com.yourname.radaraddon.wingman;

/**
 * Ghost Bat 式任务层。开火默认要人点头。
 */
public enum WingmanBehaviorKind {
	NONE,
	ESCORT,
	CAP,
	ISR,
	SHOOTER,
	EVAC,
	BINGO;

	public static WingmanBehaviorKind byOrdinal(int i) {
		WingmanBehaviorKind[] all = values();
		if (i < 0 || i >= all.length) return NONE;
		return all[i];
	}

	public String labelZh() {
		if (this == ESCORT) return "护航";
		if (this == CAP) return "待战";
		if (this == ISR) return "前出";
		if (this == SHOOTER) return "射手";
		if (this == EVAC) return "脱离";
		if (this == BINGO) return "空弹返航";
		return "";
	}
}
