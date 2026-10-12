package com.yourname.radaraddon.client.sonar;

/** 声纳船体投影。必须独立顶层类，禁止 {@code SonarPpiHulls$Proj}。 */
public final class SonarPpiProj {
	int[] sx, sy;
	int n;
	int[] hx, hy;
	int hn;
	int minX, minY, maxX, maxY;
	float cx, cy;
	int dot;
	int noseX, noseY;
	boolean hasNose;
}
