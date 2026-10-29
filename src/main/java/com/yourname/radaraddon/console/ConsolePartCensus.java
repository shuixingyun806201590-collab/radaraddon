package com.yourname.radaraddon.console;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 台级部件统计（TK-007 §1.4：部件 ≤ 128 / 台，CRT ≤ 6 / 台）。
 * <p>D2a 阶段没有核心成员表，用面相邻 BFS 把相连的面板当一台（面板 ≤ 32、深度 ≤ 64，与 §1.2 同限）；
 * 只读已加载块（{@link ExistingBlockEntities#get}）。D1 合入后：面板有核心时用 {@link #ofMembers}（核心成员表，框架也桥接），
 * {@link #of} 只留给未通电面板。
 */
public final class ConsolePartCensus {

    public static final int MAX_PANELS = 32;
    public static final int MAX_DEPTH = 64;

    public final int parts;
    public final int crts;
    public final int panels;

    private ConsolePartCensus(int parts, int crts, int panels) {
        this.parts = parts;
        this.crts = crts;
        this.panels = panels;
    }

    public static ConsolePartCensus of(Level level, BlockPos start) {
        int parts = 0, crts = 0, panels = 0;
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depth = new ArrayDeque<>();
        queue.add(start.immutable());
        depth.add(0);
        seen.add(start.immutable());
        while (!queue.isEmpty() && panels < MAX_PANELS) {
            BlockPos p = queue.poll();
            int d = depth.poll();
            BlockEntity be = ExistingBlockEntities.get(level, p);
            if (!(be instanceof ConsolePanelBlockEntity panel)) continue;
            panels++;
            for (ConsolePart part : panel.parts().list()) {
                parts++;
                if (part.type.isCrt()) crts++;
            }
            if (d >= MAX_DEPTH) continue;
            for (Direction dir : Direction.values()) {
                BlockPos n = p.relative(dir);
                if (seen.add(n)) {
                    queue.add(n);
                    depth.add(d + 1);
                }
            }
        }
        return new ConsolePartCensus(parts, crts, panels);
    }

    /** 按核心成员表统计（成员里的框架没有 BE，自然跳过；未加载的成员不计）。 */
    public static ConsolePartCensus ofMembers(Level level, Iterable<BlockPos> members) {
        int parts = 0, crts = 0, panels = 0;
        for (BlockPos p : members) {
            BlockEntity be = ExistingBlockEntities.get(level, p);
            if (!(be instanceof ConsolePanelBlockEntity panel)) continue;
            panels++;
            for (ConsolePart part : panel.parts().list()) {
                parts++;
                if (part.type.isCrt()) crts++;
            }
        }
        return new ConsolePartCensus(parts, crts, panels);
    }

    /** 再放一个 type 会不会超限。 */
    public boolean allows(ConsolePartType type) {
        if (parts + 1 > ConsolePartTypes.MAX_PER_CONSOLE) return false;
        return !type.isCrt() || crts + 1 <= ConsolePartTypes.MAX_CRT_PER_CONSOLE;
    }

    /** 纯数值版本，供回归测试。 */
    public static boolean allows(int parts, int crts, boolean isCrt) {
        if (parts + 1 > ConsolePartTypes.MAX_PER_CONSOLE) return false;
        return !isCrt || crts + 1 <= ConsolePartTypes.MAX_CRT_PER_CONSOLE;
    }
}
