package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Set;

/**
 * 一次 BFS 的结果（TK-007 1.2）。
 *
 * @param members    入选成员（面板 + 框架），BFS 序
 * @param panels     入选面板数
 * @param frames     入选框架数
 * @param otherCores 连通到的其他核心（起点核心不算）
 * @param overflow   有方块因面板/框架/深度上限没入选
 * @param unloaded   碰到未加载区块的格子：成员可能不全，不能据此判定"已拆"
 */
public record ConsoleScan(Set<BlockPos> members, int panels, int frames, List<BlockPos> otherCores,
                          boolean overflow, Set<BlockPos> unloaded) {

    public boolean complete() {
        return unloaded.isEmpty();
    }
}
