package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * 放置判定用的无上限计数（TK-007 1.2/1.4）：从起点出发的整块连通操作台方块。
 *
 * @param cores    连通到的全部核心（含起点本身是核心时）
 * @param panels   面板总数
 * @param frames   框架总数
 * @param maxDepth 离起点最远的面相邻步数
 * @param capped   访问数到了保护上限，计数不全
 */
public record ConsoleMeasure(List<BlockPos> cores, int panels, int frames, int maxDepth, boolean capped) {
}
