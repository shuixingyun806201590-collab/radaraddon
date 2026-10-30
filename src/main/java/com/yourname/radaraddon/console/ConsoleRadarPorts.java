package com.yourname.radaraddon.console;

import com.yourname.radaraddon.radar.RadarSetState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 核心端口 ↔ 雷达机（PL-008 D3b，TK-007 §3.5 第 2/3 步、§4.2）。纯函数，不读世界：
 * <ul>
 *   <li>{@link #changedInputs}：一次求值后的核心 IN 端口 → 交给 {@code RadarSetDriver.apply} 的"本拍变了的端口"；</li>
 *   <li>{@link #out}：核心 OUT 端口值 ← 雷达机状态 + {@link ConsoleRadarLive}（上一 tick 末的快照）；</li>
 *   <li>{@link #offState}：核心雷达机出厂/读档缺省 = 全关（不变量 2：不接线什么都不会发生）；</li>
 *   <li>{@link #pickMark}：{@code set.mark} 选"方位标线 × 距离标线交点"最近的回波。</li>
 * </ul>
 */
public final class ConsoleRadarPorts {

    private ConsoleRadarPorts() {}

    /**
     * 核心雷达机的初始状态：关机、不辐射、数据链关、量程 0 档（= 端口默认值 0 的语义），其余同 {@link RadarSetState}。
     * 旧搜索雷达的"默认开机 / 默认辐射 / 默认数据链"不适用于核心。
     */
    public static RadarSetState offState() {
        RadarSetState s = new RadarSetState();
        s.powered = false;
        s.tx = false;
        s.dlink = false;
        s.searchRadius = RadarSetState.rangeForStep(0);
        return s;
    }

    /**
     * 本拍要交给 {@code RadarSetDriver.apply} 的 IN 端口（按 {@link ConsoleCorePorts} 表序；Driver 内部另按固定次序应用）。
     * 值：B/E = Boolean，N = Double。规则：
     * <ul>
     *   <li>只交 {@code changed} 的端口（E = 本拍有脉冲；B/N = 与上一次求值不同，读档后第一次求值全交一遍）；</li>
     *   <li><b>接着线但本拍没喂到</b>（部件所在面板区块未加载，求值跳过）→ 不交：保持雷达机现状，不当成"拆线回默认"；</li>
     *   <li>没接线的端口照常交默认值 0 / false（拆线 = 回默认 = 关）。</li>
     * </ul>
     */
    public static Map<String, Object> changedInputs(ConsoleCoreInputs in, ConsoleGraph graph) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (in == null) return out;
        for (ConsoleCorePorts.Spec s : ConsoleCorePorts.all()) {
            if (s.output() || !in.changed(s.id())) continue;
            if (s.face() == ConsoleCorePorts.FACE_EXT || s.id().startsWith("ext.")) continue; // ext.* 外部设备（FC-1/2 火控席）不进雷达机
            if (!in.connected(s.id()) && graph != null && graph.inbound(s.port().end()) != null) continue;
            if (s.type() == ConsoleSignal.N) out.put(s.id(), in.value(s.id()));
            else out.put(s.id(), in.bool(s.id()));
        }
        return out;
    }

    /**
     * 核心 OUT 端口值（TK-007 §4.2 右 / 后）。B 与 E 返回 0/1（E 由图按上升沿出 1 tick 脉冲），N 返回物理量，
     * T 返回目标句柄（shipId），V 返回画面种类（常量）。未知端口 → 0。
     *
     * @param gameTime 当前服务端 gameTime（IFF 询问窗口）
     */
    public static double out(ConsoleCorePorts.Spec spec, RadarSetState s, ConsoleRadarLive live, long gameTime) {
        if (spec == null || !spec.output()) return 0;
        if (spec.type() == ConsoleSignal.V) return spec.dflt();
        if (s == null) return 0;
        ConsoleRadarLive l = live == null ? ConsoleRadarLive.NONE : live;
        switch (spec.id()) {
            case "out.pwr_ok": return b(s.active());
            case "out.warming": return b(s.warmingUp);
            case "out.tx_on": return b(s.tx && s.active() && l.dish());
            case "out.ant_ok": return b(l.antOk());
            case "out.ant_az": return wrap360(l.antAz());
            case "out.jammed": return b(s.active() && l.jammed());
            case "out.contacts": return Math.max(0, l.contacts());
            case "out.range_m": return s.searchRadius;
            case "out.dlink_ok": return b(l.dlinkOk());
            case "out.iff_reply": return b(gameTime < s.iffUntil && l.friends() > 0);
            case "out.tgt_sel": return s.selected;
            default: return 0;
        }
    }

    /**
     * {@code set.mark}：方位标线（PPI 数学角，0 = 东、90 = 南，与 {@code set.az_mark} 同）与距离标线（0..1 × 量程）的交点，
     * 取水平距离最近的回波 id；没有回波 → 0（清除标记）。
     *
     * @param xs/zs/ids 回波世界坐标与 id（同长）
     */
    public static long pickMark(double ox, double oz, double[] xs, double[] zs, long[] ids,
                                float azDeg, float rngFrac, double radius) {
        if (xs == null || zs == null || ids == null) return 0L;
        int n = Math.min(ids.length, Math.min(xs.length, zs.length));
        double a = Math.toRadians(wrap360(azDeg));
        double r = clamp01(rngFrac) * Math.max(0, radius);
        double px = ox + Math.cos(a) * r, pz = oz + Math.sin(a) * r;
        long best = 0L;
        double bestD = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            double dx = xs[i] - px, dz = zs[i] - pz;
            double d = dx * dx + dz * dz;
            if (d < bestD) {
                bestD = d;
                best = ids[i];
            }
        }
        return best;
    }

    private static double b(boolean v) {
        return v ? 1 : 0;
    }

    static float wrap360(float v) {
        if (!Float.isFinite(v)) return 0f;
        float w = v % 360f;
        return w < 0 ? w + 360f : w;
    }

    static float clamp01(float v) {
        if (!Float.isFinite(v)) return 0f;
        return v < 0f ? 0f : Math.min(1f, v);
    }
}
