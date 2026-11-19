package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 碾树：{@link TreeWorld#part} 把一格方块归成哪一类（顶层类，纯 Java，只有常量）。
 * <ul>
 *   <li>{@link #NONE}：空气 / 没碰撞的花草 / 流体 / 其他不挡路的；</li>
 *   <li>{@link #LOG}：树干（原版 {@code #minecraft:logs}：原木 / 木头 / 去皮 / 菌柄 / 菌核）；</li>
 *   <li>{@link #LEAF}：天然树叶（{@code #minecraft:leaves} 且 {@code persistent=false}，有到原木的距离属性）；</li>
 *   <li>{@link #LEAF_KEPT}：玩家放的树叶（{@code persistent=true}）：不算树的一部分，也不当地面；</li>
 *   <li>{@link #ATTACHED}：挂在树上的小东西（藤蔓、可可果、天然蜂巢、发光地衣、垂根）：随树一起倒；</li>
 *   <li>{@link #OTHER}：别的方块（地面、建筑……）。</li>
 * </ul>
 */
public final class TreePart {
	public static final int NONE = 0, LOG = 1, LEAF = 2, LEAF_KEPT = 3, ATTACHED = 4, OTHER = 5;

	private TreePart() {}

	/** 是树本身（树干 / 天然树叶 / 挂件）。 */
	public static boolean tree(int part) {
		return part == LOG || part == LEAF || part == ATTACHED;
	}
}
