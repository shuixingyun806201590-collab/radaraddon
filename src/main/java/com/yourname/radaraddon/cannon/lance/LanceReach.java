package com.yourname.radaraddon.cannon.lance;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * TK-015 规则 2（用户 11-06：光矛只在已加载区块里有伤害）：伤害够得着，但绝不同步加载区块。
 * <ul>
 * <li>船：整条光束上的已加载 VS 船都测（船加载即其数据已加载，与中间世界区块无关；TAOV 假玩家让 AI 船区块常驻）。
 *     搜索上限 = 已加载地形命中距离，没有地形命中就到满射程。</li>
 * <li>地形：只读已加载区块；第一个未加载区块处光束停住（{@link LanceReachKind#UNKNOWN_STOP}），不当通透——不会穿过没加载的山。</li>
 * <li>为让远处地形逐步可打：开火/充能时沿光束对“未加载或已归本炮租的”区块列申请异步租约（AmmoChunkLeases，
 *     每门 ≤ {@link #LEASE_CAP} 个），停火后 {@link #LEASE_HOLD_TICKS} tick 再放。租到并加载后下次射线自然变长。</li>
 * </ul>
 * 纯 Java。
 */
public final class LanceReach {
    public static final int LEASE_CAP = 24;
    public static final int LEASE_HOLD_TICKS = 60;
    public static final int LEASE_REFRESH_TICKS = 10;

    private LanceReach() {}

    /** 测船的上限距离。terrainHit = 已加载地形命中距离，NaN = 没有。 */
    public static double shipSearchLimit(double maxLen, double terrainHit) {
        return Double.isNaN(terrainHit) ? maxLen : Math.min(maxLen, terrainHit);
    }

    /**
     * @param maxLen     射程（已按世界高度夹过）
     * @param loadedLen  从炮口到第一个未加载区块的距离（≤ maxLen）
     * @param terrainHit 已加载段内地形命中距离，NaN = 没有
     * @param shipHit    [0, shipSearchLimit] 内船命中距离，NaN = 没有
     */
    public static LanceReachKind decide(double maxLen, double loadedLen, double terrainHit, double shipHit) {
        if (!Double.isNaN(shipHit) && (Double.isNaN(terrainHit) || shipHit <= terrainHit)) return LanceReachKind.SHIP;
        if (!Double.isNaN(terrainHit)) return LanceReachKind.TERRAIN;
        return loadedLen < maxLen - 1.0e-6 ? LanceReachKind.UNKNOWN_STOP : LanceReachKind.MISS;
    }

    /** 远端距离。 */
    public static double endDistance(LanceReachKind k, double maxLen, double loadedLen, double terrainHit, double shipHit) {
        switch (k) {
            case SHIP: return shipHit;
            case TERRAIN: return terrainHit;
            case UNKNOWN_STOP: return loadedLen;
            default: return maxLen;
        }
    }

    /**
     * 要租的区块列：沿光束（水平）按顺序，凡 need(cx,cz) 为真（未加载，或已是本炮的租约）的列，去重，最多 cap 个。
     * 返回 {cx,cz} 列表，近的在前。
     */
    public static List<int[]> leaseColumns(double fx, double fz, double dx, double dz, double len,
                                           LanceRayMath.ChunkTest need, int cap) {
        List<int[]> out = new ArrayList<>();
        if (!(len > 0) || cap <= 0) return out;
        LinkedHashSet<Long> seen = new LinkedHashSet<>();
        int cx = (int) Math.floor(fx / 16.0), cz = (int) Math.floor(fz / 16.0);
        visit(cx, cz, need, seen, out, cap);
        double h = Math.sqrt(dx * dx + dz * dz);
        if (h < 1.0e-9) return out;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0, stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : (((stepX > 0 ? cx + 1 : cx) * 16.0) - fx) / dx;
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (((stepZ > 0 ? cz + 1 : cz) * 16.0) - fz) / dz;
        double tDX = stepX == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dx);
        double tDZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16.0 / Math.abs(dz);
        for (int guard = 0; guard < 4096 && out.size() < cap; guard++) {
            double t;
            if (tMaxX < tMaxZ) { t = tMaxX; cx += stepX; tMaxX += tDX; } else { t = tMaxZ; cz += stepZ; tMaxZ += tDZ; }
            if (t >= len) break;
            visit(cx, cz, need, seen, out, cap);
        }
        return out;
    }

    private static void visit(int cx, int cz, LanceRayMath.ChunkTest need, LinkedHashSet<Long> seen, List<int[]> out, int cap) {
        if (out.size() >= cap) return;
        long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
        if (!seen.add(key)) return;
        if (need.loaded(cx, cz)) out.add(new int[]{cx, cz});
    }
}
