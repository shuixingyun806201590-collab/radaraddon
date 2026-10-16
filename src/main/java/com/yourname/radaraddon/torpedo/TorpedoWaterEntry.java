package com.yourname.radaraddon.torpedo;

/** PL004-W2 空投鱼雷入水结论（顶层枚举，见 {@link TorpedoDropEnvelope#classifyEntry}）。 */
public enum TorpedoWaterEntry {
	/** 正常入水：记入水拍，转水下。 */
	NORMAL,
	/** 跳弹：竖直速度取反减半，继续干段直到下一次干→湿边沿。 */
	SKIP,
	/** 损毁：丢弃，不起爆。 */
	BROKEN
}
