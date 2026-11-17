package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 {@link TreeScan} 一次识别的上限（顶层 record，纯 Java）：{@code logs} 树干格数、{@code leaves} 树叶片数、{@code radius} 树干横向
 * 离碰到那格、{@code up} 往上几格。
 */
public record TreeLimits(int logs, int leaves, int radius, int up) {
	/** 普通履带：原版最大的树（丛林巨树 2×2、约 30 格高、一两百格原木）都装得下。 */
	public static final TreeLimits NORMAL = new TreeLimits(320, 2400, 10, 48);
	/** 巨型履带：模组大树也推。 */
	public static final TreeLimits GIANT = new TreeLimits(1200, 6000, 16, 64);
}
