package com.yourname.radaraddon.ai;

/**
 * 一艘 AI 船这一拍能知道的告警。没有世界坐标，没有辐射源列表。
 * 顶层 record，禁止做成内部类型。
 */
public record AiRwrPicture(
		long tick,
		int threatLevel,
		AiRwrKind kind,
		int sector8,
		boolean locked,
		boolean inboundMissile,
		boolean localized,
		long emitterShipId,
		double bearingDeg,
		AiRwrBand rangeBand,
		long ageTicks) {

	public static AiRwrPicture none(long tick) {
		return new AiRwrPicture(tick, 0, AiRwrKind.NONE, -1, false, false, false, 0L,
				Double.NaN, AiRwrBand.UNKNOWN, 0L);
	}

	public AiRwrPicture aged(long now) {
		long age = now >= tick ? now - tick : 0L;
		return new AiRwrPicture(tick, threatLevel, kind, sector8, locked, inboundMissile, localized,
				emitterShipId, bearingDeg, rangeBand, age);
	}
}
