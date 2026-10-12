package com.yourname.radaraddon.client.sonar;

/**
 * 声纳船体绘制结果。必须独立顶层类，禁止 {@code SonarPpiHulls$Draw}。
 */
public record SonarPpiDraw(boolean drawn, int cx, int cy, int minX, int minY, int maxX, int maxY) {
	public static final SonarPpiDraw NONE = new SonarPpiDraw(false, 0, 0, 0, 0, 0, 0);

	public int span() {
		return Math.max(maxX - minX, maxY - minY);
	}
}
