package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 {@link TreeScan} 一次识别的上限（顶层 record，纯 Java）：{@code logs} 树干格数、{@code leaves} 树叶片数、{@code radius} 树干横向
 * 离碰到那格、{@code up} 往上几格、{@code rootSide} 树根那层（实心紧凑方块）边长上限（TC-1 审查 H1：原木栅栏 / 木屋的底层是长条 / 空心，不是树根）。
 */
public record TreeLimits(int logs, int leaves, int radius, int up, int rootSide) {
	/** 普通履带：原版最大的树（丛林巨树 2×2、约 30 格高、一两百格原木）都装得下。 */
	public static final TreeLimits NORMAL = new TreeLimits(320, 2400, 10, 48, 2);
	/** 巨型履带：模组大树也推（树根至多 4×4）。 */
	public static final TreeLimits GIANT = new TreeLimits(1200, 6000, 16, 64, 4);
}
