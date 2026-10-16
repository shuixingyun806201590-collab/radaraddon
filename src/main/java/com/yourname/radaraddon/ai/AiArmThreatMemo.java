package com.yourname.radaraddon.ai;

/**
 * {@link AiArmThreat#scan} 的每船缓存一格。顶层类；{@code hit} 可为空（表示上次扫过、没有来袭）。
 */
public final class AiArmThreatMemo {
	public final long at;
	public final ArmThreat hit;

	public AiArmThreatMemo(long at, ArmThreat hit) {
		this.at = at;
		this.hit = hit;
	}
}
