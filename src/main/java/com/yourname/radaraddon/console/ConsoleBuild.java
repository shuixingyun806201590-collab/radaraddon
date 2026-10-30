package com.yourname.radaraddon.console;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * 按图纸摆台 / 补线 / 修复（PL-008 D6，TK-007 §4.4 / §17）。服务端主线程；改方块只经 {@link ConsoleBuildSite}，
 * 部件与线缆直接改面板 / 核心 BE，所以和玩家手搭走同一套上限与接线规则（32 面板 / 128 部件 / 6 CRT / 192 线 / 4 席、
 * 扇入 1 扇出 8 无环）。<b>从不覆盖已有方块、从不顶掉已有部件或已接的线</b>。
 * <ul>
 *   <li>{@link Mode#TEMPLATE}：全有或全无——任何一格被占 / 未加载 → {@code TEMPLATE_SPACE}（arg = 被占格数），超上限 → {@code LIMIT}，什么都不放。</li>
 *   <li>{@link Mode#REPAIR} / {@link Mode#PASTE}：只在能放的地方放，其余跳过并计数（修复 = 核心快照；粘贴 = 布局记录物品）。</li>
 * </ul>
 * 摆放期间核心暂停推进"最近一次完好布局"，摆完统一推进一次（不会停在只摆了一半的版本上）。
 */
public final class ConsoleBuild {

    public enum Mode { TEMPLATE, REPAIR, PASTE }

    /** {@code code}：0 = 做了（或无事可做），否则 {@link ConsoleFeedbackPacket} 错误码；计数供反馈 arg。 */
    public record Result(int code, int blocks, int parts, int cables, int skipped) {
        public static Result error(int code, int arg) {
            return new Result(code, 0, 0, 0, arg);
        }

        public boolean ok() {
            return code == 0;
        }

        public boolean changed() {
            return blocks + parts + cables > 0;
        }

        /** 反馈包 arg：{@code 方块,部件,线,跳过}（错误时 arg 只有一个数）。 */
        public String arg() {
            return ok() ? blocks + "," + parts + "," + cables + "," + skipped : Integer.toString(skipped);
        }
    }

    private ConsoleBuild() {}

    // ------------------------------------------------------------------ 摆放 / 修复 / 粘贴

    public static Result apply(ServerLevel sl, ConsoleCoreBlockEntity core, ConsoleBuildSite site, ConsoleBlueprint raw, Mode mode) {
        if (sl == null || core == null || site == null || raw == null) return Result.error(ConsoleFeedbackPacket.NO_CORE, 0);
        if (raw.isEmpty()) return Result.error(mode == Mode.TEMPLATE ? ConsoleFeedbackPacket.NO_TEMPLATE : ConsoleFeedbackPacket.NO_LAYOUT, 0);
        ConsoleBlueprint bp = raw.rotatedTo(core.coreFacing());
        BlockPos c = core.getBlockPos();

        List<ConsoleBlueprint.Piece> order = bfsOrder(bp.blocks);
        Map<ConsoleBlueprint.Piece, ConsoleBuildSite.Slot> slots = new HashMap<>();
        int blocked = 0, newPanels = 0, newFrames = 0;
        for (ConsoleBlueprint.Piece p : order) {
            ConsoleBuildSite.Slot s = slotOf(site, c, p);
            slots.put(p, s);
            if (s == ConsoleBuildSite.Slot.BLOCKED || s == ConsoleBuildSite.Slot.UNLOADED) blocked++;
            if (s == ConsoleBuildSite.Slot.FREE) {
                if (p.kind().panel()) newPanels++;
                else newFrames++;
            }
        }
        for (ConsoleBlueprint.Piece p : bp.seats) {
            ConsoleBuildSite.Slot s = slotOf(site, c, p);
            slots.put(p, s);
            if (s == ConsoleBuildSite.Slot.BLOCKED || s == ConsoleBuildSite.Slot.UNLOADED) blocked++;
        }
        if (mode == Mode.TEMPLATE) {
            if (blocked > 0) return Result.error(ConsoleFeedbackPacket.TEMPLATE_SPACE, blocked);
            ConsolePartCensus now = ConsolePartCensus.ofMembers(sl, core.members());
            int crtNew = 0;
            for (ConsoleBlueprint.Piece p : order) {
                for (int i = 0; i < p.parts().size(); i++) {
                    ConsolePart part = ConsolePart.fromNbt(p.parts().getCompound(i));
                    if (part != null && part.type.isCrt()) crtNew++;
                }
            }
            if (core.panelCount() + newPanels > ConsoleMembers.MAX_PANELS || core.frameCount() + newFrames > ConsoleMembers.MAX_FRAMES
                    || core.cableCount() + bp.cables.size() > ConsoleGraph.MAX_CABLES
                    || now.parts + bp.partCount() > ConsolePartTypes.MAX_PER_CONSOLE
                    || now.crts + crtNew > ConsolePartTypes.MAX_CRT_PER_CONSOLE) {
                return Result.error(ConsoleFeedbackPacket.LIMIT, 0);
            }
        }

        int blocks = 0, parts = 0, cables = 0, skipped = 0;
        core.holdLayout(true);
        try {
            // 1 方块（从核心向外，保证每块放下时已连到台上，judge 按全台算上限）
            for (ConsoleBlueprint.Piece p : order) {
                ConsoleBuildSite.Slot s = slots.get(p);
                if (s == ConsoleBuildSite.Slot.FREE) {
                    if (site.place(at(c, p), p)) blocks++;
                    else {
                        skipped++;
                        slots.put(p, ConsoleBuildSite.Slot.BLOCKED);
                    }
                } else if (s != ConsoleBuildSite.Slot.SAME) {
                    skipped++;
                }
            }
            site.refreshMembers();

            // 2 部件（只放在本台已通电、且是图纸那种面板上；格子被占 / 超上限跳过）
            ConsolePartCensus census = ConsolePartCensus.ofMembers(sl, core.members());
            int partTotal = census.parts, crtTotal = census.crts;
            for (ConsoleBlueprint.Piece p : order) {
                if (p.parts().isEmpty()) continue;
                ConsoleBuildSite.Slot s = slots.get(p);
                ConsolePanelBlockEntity panel = s == ConsoleBuildSite.Slot.BLOCKED ? null : ConsoleWorld.panel(sl, at(c, p));
                if (panel == null || !c.equals(panel.corePos())) {
                    skipped += p.parts().size();
                    continue;
                }
                boolean touched = false;
                for (int i = 0; i < p.parts().size(); i++) {
                    ConsolePart want = ConsolePart.fromNbt(p.parts().getCompound(i));
                    if (want == null) {
                        skipped++;
                        continue;
                    }
                    ConsolePart have = panel.parts().anchored(want.cell);
                    if (have != null && have.type == want.type && have.w == want.w && have.h == want.h) continue;
                    boolean crt = want.type.isCrt();
                    if (!panel.parts().canPlace(want.type, want.cx(), want.cy(), want.w, want.h)
                            || !ConsolePartCensus.allows(partTotal, crtTotal, crt)) {
                        skipped++;
                        continue;
                    }
                    ConsolePart placed = panel.parts().place(want.type, want.cx(), want.cy(), want.w, want.h, want.label);
                    if (placed == null) {
                        skipped++;
                        continue;
                    }
                    placed.state.merge(want.state.copy());
                    partTotal++;
                    if (crt) crtTotal++;
                    parts++;
                    touched = true;
                }
                if (touched) panel.partsChanged();
            }

            // 3 线缆（端口要都在；被占的 IN 端口 / 超扇出 / 超 192 由图规则拒绝，跳过）
            for (ConsoleCable cable : bp.cables) {
                int r = connect(sl, core, cable.out(), cable.in());
                if (r == ConsoleFeedbackPacket.CONNECTED) cables++;
                else if (r != ConsoleFeedbackPacket.EXISTS) skipped++;
            }

            // 4 椅子（面板通电后才找得到面板；放下即登记，满 4 席被拒）
            for (ConsoleBlueprint.Piece p : bp.seats) {
                ConsoleBuildSite.Slot s = slots.get(p);
                if (s == ConsoleBuildSite.Slot.FREE) {
                    if (site.place(at(c, p), p)) blocks++;
                    else skipped++;
                } else if (s != ConsoleBuildSite.Slot.SAME) {
                    skipped++;
                }
            }
        } finally {
            core.holdLayout(false);
        }
        return finish(sl, core, new Result(0, blocks, parts, cables, skipped));
    }

    private static Result finish(ServerLevel sl, ConsoleCoreBlockEntity core, Result r) {
        if (r.changed()) core.cablesChanged(sl);
        return r;
    }

    // ------------------------------------------------------------------ 只接线

    /**
     * "只接线"：台子与部件已在，按图纸补线。图纸部件 → 实际部件：同位置同格同类型 → 同铭牌（Label）同类型 → 同类型按成员序第一个没用过的。
     * 已有的线不动（同一对端口幂等，IN 端口已有线 → 跳过）。
     */
    public static Result wire(ServerLevel sl, ConsoleCoreBlockEntity core, ConsoleBlueprint raw) {
        if (sl == null || core == null || raw == null) return Result.error(ConsoleFeedbackPacket.NO_CORE, 0);
        if (raw.cables.isEmpty()) return Result.error(ConsoleFeedbackPacket.NO_TEMPLATE, 0);
        ConsoleBlueprint bp = raw.rotatedTo(core.coreFacing());
        BlockPos c = core.getBlockPos();
        List<Candidate> have = new ArrayList<>();
        for (BlockPos m : core.members()) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, m);
            if (panel == null || !c.equals(panel.corePos())) continue;
            List<ConsolePart> list = new ArrayList<>(panel.parts().list());
            list.sort((a, b) -> Integer.compare(a.cell, b.cell));
            for (ConsolePart p : list) have.add(new Candidate(m.getX() - c.getX(), m.getY() - c.getY(), m.getZ() - c.getZ(), p));
        }
        Map<Long, Candidate> map = new LinkedHashMap<>();
        Set<Candidate> used = new HashSet<>();
        List<Object[]> wanted = new ArrayList<>();
        for (ConsoleBlueprint.Piece p : bp.blocks) {
            for (int i = 0; i < p.parts().size(); i++) {
                ConsolePart part = ConsolePart.fromNbt(p.parts().getCompound(i));
                if (part != null) wanted.add(new Object[]{p, part});
            }
        }
        // 三轮：位置 → 铭牌 → 类型顺序（前一轮配上的不再参与后一轮）
        for (int round = 0; round < 3; round++) {
            for (Object[] w : wanted) {
                ConsoleBlueprint.Piece p = (ConsoleBlueprint.Piece) w[0];
                ConsolePart part = (ConsolePart) w[1];
                long key = key(p.dx(), p.dy(), p.dz(), part.cell);
                if (map.containsKey(key)) continue;
                for (Candidate k : have) {
                    if (used.contains(k) || k.part.type != part.type || k.part.w != part.w || k.part.h != part.h) continue;
                    boolean hit = switch (round) {
                        case 0 -> k.dx == p.dx() && k.dy == p.dy() && k.dz == p.dz() && k.part.cell == part.cell;
                        case 1 -> !part.label.isEmpty() && part.label.equals(k.part.label);
                        default -> true;
                    };
                    if (hit) {
                        map.put(key, k);
                        used.add(k);
                        break;
                    }
                }
            }
        }
        int cables = 0, skipped = 0;
        for (ConsoleCable cable : bp.cables) {
            ConsoleCableEnd a = remap(cable.out(), map), b = remap(cable.in(), map);
            int r = a == null || b == null ? ConsoleFeedbackPacket.NO_PORT : connect(sl, core, a, b);
            if (r == ConsoleFeedbackPacket.CONNECTED) cables++;
            else if (r != ConsoleFeedbackPacket.EXISTS) skipped++;
        }
        Result res = new Result(0, 0, 0, cables, skipped);
        return finish(sl, core, res);
    }

    private record Candidate(int dx, int dy, int dz, ConsolePart part) {}

    @Nullable
    private static ConsoleCableEnd remap(ConsoleCableEnd e, Map<Long, Candidate> map) {
        if (e.core()) return e;
        Candidate k = map.get(key(e.dx(), e.dy(), e.dz(), e.code()));
        return k == null ? null : new ConsoleCableEnd(k.dx, k.dy, k.dz, false, k.part.cell, e.port());
    }

    private static long key(int dx, int dy, int dz, int cell) {
        return ((long) (dx & 0xFFF) << 36) | ((long) (dy & 0xFFF) << 24) | ((long) (dz & 0xFFF) << 12) | (cell & 0xFFF);
    }

    // ------------------------------------------------------------------ 工具

    /** 两端解析成真端口后按图规则接线；端口不在 → {@code NO_PORT}。 */
    static int connect(ServerLevel sl, ConsoleCoreBlockEntity core, ConsoleCableEnd out, ConsoleCableEnd in) {
        ConsolePort a = ConsolePortLookup.resolve(sl, core.getBlockPos(), out);
        ConsolePort b = ConsolePortLookup.resolve(sl, core.getBlockPos(), in);
        if (a == null || b == null) return ConsoleFeedbackPacket.NO_PORT;
        return core.graph().connect(a, b);
    }

    private static ConsoleBuildSite.Slot slotOf(ConsoleBuildSite site, BlockPos core, ConsoleBlueprint.Piece p) {
        if (p.dx() == 0 && p.dy() == 0 && p.dz() == 0) return ConsoleBuildSite.Slot.BLOCKED;
        ConsoleBuildSite.Slot s = site.slot(at(core, p), p);
        return s == null ? ConsoleBuildSite.Slot.BLOCKED : s;
    }

    private static BlockPos at(BlockPos core, ConsoleBlueprint.Piece p) {
        return core.offset(p.dx(), p.dy(), p.dz());
    }

    /** 方块按"离核心的面相邻 BFS 序"排；连不上核心的排最后（保持原序）。 */
    static List<ConsoleBlueprint.Piece> bfsOrder(List<ConsoleBlueprint.Piece> blocks) {
        Map<Long, ConsoleBlueprint.Piece> byPos = new LinkedHashMap<>();
        for (ConsoleBlueprint.Piece p : blocks) byPos.putIfAbsent(key(p.dx(), p.dy(), p.dz(), 0), p);
        List<ConsoleBlueprint.Piece> out = new ArrayList<>();
        Set<ConsoleBlueprint.Piece> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{0, 0, 0});
        int[][] dirs = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
        while (!q.isEmpty()) {
            int[] at = q.poll();
            for (int[] d : dirs) {
                ConsoleBlueprint.Piece n = byPos.get(key(at[0] + d[0], at[1] + d[1], at[2] + d[2], 0));
                if (n == null || !seen.add(n)) continue;
                out.add(n);
                q.add(new int[]{n.dx(), n.dy(), n.dz()});
            }
        }
        for (ConsoleBlueprint.Piece p : blocks) if (seen.add(p)) out.add(p);
        return out;
    }
}
