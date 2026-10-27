package com.yourname.radaraddon.vehicle.arrest;

/** 阻拦索状态（顶层枚举；只用 if 比较，不 switch，避免合成类）。 */
public enum ArrestPhase {
	/** 钢索架好，可以钩。 */
	READY,
	/** 钩住了，阻拦机闭环拉出、减速。 */
	RUNOUT,
	/** 停住：保持、回拉一点。 */
	HOLD,
	/** 松索：张力降到零。 */
	SLACK,
	/** 松脱后钢索收回原位（甲板未就绪）。 */
	RETRACT,
	/** 钢索崩断，等换索（甲板未就绪）。 */
	PARTED
}
