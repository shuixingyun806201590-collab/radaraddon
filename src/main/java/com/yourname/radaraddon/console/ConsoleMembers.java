package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 操作台成员 BFS（TK-007 1.2/1.4）：从核心出发经面相邻（六向）到达的面板与框架，任意形状。
 * 纯算法，只认 {@link BlockPos} 与探针；读世界的探针在 {@link ConsoleWorld}。
 * 上限：面板 32、框架 32、离核心 64 步；超出的不入成员。另一核心不穿过。
 */
public final class ConsoleMembers {

    public static final int MAX_PANELS = 32;
    public static final int MAX_FRAMES = 32;
    public static final int MAX_DEPTH = 64;
    /** 放置判定的访问保护：远大于一台的合法规模（32+32+1），防止玩家在大片散板上放块卡服。 */
    public static final int MEASURE_CAP = 2048;

    private static final int[][] DIRS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private ConsoleMembers() {}

    /** 核心重算成员。确定性：同一世界状态得到同一成员序。 */
    public static ConsoleScan collect(BlockPos core, Function<BlockPos, ConsoleNodeKind> probe) {
        Set<BlockPos> members = new LinkedHashSet<>();
        Set<BlockPos> unloaded = new LinkedHashSet<>();
        List<BlockPos> otherCores = new ArrayList<>();
        Map<BlockPos, Integer> seen = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.put(core, 0);
        queue.add(core);
        int panels = 0;
        int frames = 0;
        boolean overflow = false;
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            int depth = seen.get(at);
            for (int[] d : DIRS) {
                BlockPos n = at.offset(d[0], d[1], d[2]);
                if (seen.containsKey(n)) continue;
                ConsoleNodeKind kind = probe.apply(n);
                if (kind == null || kind == ConsoleNodeKind.NONE) continue;
                seen.put(n, depth + 1);
                switch (kind) {
                    case UNLOADED -> unloaded.add(n);
                    case CORE -> otherCores.add(n);
                    case PANEL, FRAME -> {
                        boolean panel = kind == ConsoleNodeKind.PANEL;
                        if (depth + 1 > MAX_DEPTH
                                || (panel && panels >= MAX_PANELS)
                                || (!panel && frames >= MAX_FRAMES)) {
                            overflow = true;
                            continue;
                        }
                        if (panel) panels++;
                        else frames++;
                        members.add(n);
                        queue.add(n);
                    }
                    default -> { }
                }
            }
        }
        return new ConsoleScan(members, panels, frames, otherCores, overflow, unloaded);
    }

    /** 无上限计数（穿过核心），访问数到 {@code cap} 停。 */
    public static ConsoleMeasure measure(BlockPos start, Function<BlockPos, ConsoleNodeKind> probe, int cap) {
        List<BlockPos> cores = new ArrayList<>();
        Map<BlockPos, Integer> seen = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        ConsoleNodeKind self = probe.apply(start);
        if (self == ConsoleNodeKind.CORE) cores.add(start);
        int panels = self == ConsoleNodeKind.PANEL ? 1 : 0;
        int frames = self == ConsoleNodeKind.FRAME ? 1 : 0;
        int maxDepth = 0;
        boolean capped = false;
        seen.put(start, 0);
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            int depth = seen.get(at);
            for (int[] d : DIRS) {
                BlockPos n = at.offset(d[0], d[1], d[2]);
                if (seen.containsKey(n)) continue;
                ConsoleNodeKind kind = probe.apply(n);
                if (kind == null || kind == ConsoleNodeKind.NONE || kind == ConsoleNodeKind.UNLOADED) continue;
                if (seen.size() >= cap) {
                    capped = true;
                    queue.clear();
                    break;
                }
                seen.put(n, depth + 1);
                maxDepth = Math.max(maxDepth, depth + 1);
                switch (kind) {
                    case CORE -> cores.add(n);
                    case PANEL -> panels++;
                    case FRAME -> frames++;
                    default -> { }
                }
                queue.add(n);
            }
        }
        return new ConsoleMeasure(cores, panels, frames, maxDepth, capped);
    }

    /**
     * 在 {@code pos} 放一块 {@code kind} 之前的判定：碰到两个核心拒绝；
     * 恰好一个核心时，放下后从核心量面板/框架/深度，超上限拒绝。没有核心的散板不限。
     */
    public static ConsolePlaceVerdict judge(BlockPos pos, ConsoleNodeKind kind,
                                            Function<BlockPos, ConsoleNodeKind> probe) {
        if (kind == null || kind == ConsoleNodeKind.NONE || kind == ConsoleNodeKind.UNLOADED) {
            return ConsolePlaceVerdict.OK;
        }
        Function<BlockPos, ConsoleNodeKind> after = p -> p.equals(pos) ? kind : probe.apply(p);
        ConsoleMeasure around = measure(pos, after, MEASURE_CAP);
        if (around.cores().size() >= 2) return ConsolePlaceVerdict.TWO_CORES;
        if (around.cores().isEmpty()) return ConsolePlaceVerdict.OK;
        ConsoleMeasure fromCore = around.cores().get(0).equals(pos)
                ? around
                : measure(around.cores().get(0), after, MEASURE_CAP);
        if (fromCore.panels() > MAX_PANELS || fromCore.frames() > MAX_FRAMES || fromCore.maxDepth() > MAX_DEPTH) {
            return ConsolePlaceVerdict.LIMIT;
        }
        return ConsolePlaceVerdict.OK;
    }
}
