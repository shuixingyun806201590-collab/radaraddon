package com.yourname.radaraddon.client.sonar;

/** 声纳船体采样缓存。必须独立顶层类，禁止 {@code SonarPpiHulls$Snap}。 */
public final class SonarPpiSnap {
	int fp;
	int step;
	int n;
	int[] sx, sy, sz;
	long tick;
}
