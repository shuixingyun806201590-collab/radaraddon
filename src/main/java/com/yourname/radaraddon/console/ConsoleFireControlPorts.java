package com.yourname.radaraddon.console;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * 火控席端口 ↔ 火控雷达（PL-008 FC-1，TK-007 §20）。纯函数，不读世界：OUT 端口值、制导 / 武器序号换算、
 * 发射门槛判定、火控雷达的确定性选取。服务端世界读写在 {@link ConsoleFireControl}。
 */
public final class ConsoleFireControlPorts {

    /** 绑定半径（格）：同船（或同在地面）且核心到火控方块 ≤ 48 格 */
    public static final double BIND_RADIUS = 48.0;
    /** {@code ext.fc_away}（B）：成功发射后亮这么多 tick（"导弹离架"字牌） */
    public static final int AWAY_TICKS = 60;
    /** 发射门槛码（{@link #fireVerdict}）；非 0 时给在席操作员发同名语言键 {@code console.fc.<name>} */
    public static final int OK = 0, NO_FCR = 1, NOT_ARMED = 2, NO_OPERATOR = 3, HOLD_FIRE = 4, FCR_OFF = 5, NO_WEAPON = 6;
    private static final String[] NAMES = {"ok", "no_fcr", "not_armed", "no_operator", "hold_fire", "fcr_off", "no_weapon"};

    private ConsoleFireControlPorts() {}

    public static String verdictName(int code) {
        return code >= 0 && code < NAMES.length ? NAMES[code] : "?";
    }

    /** 火控席 OUT 端口值；不是 {@code ext.fc_*} OUT → 0。 */
    public static double out(ConsoleCorePorts.Spec spec, @Nullable ConsoleFcLive live, long gameTime) {
        if (spec == null || !spec.output()) return 0;
        ConsoleFcLive l = live == null ? ConsoleFcLive.NONE : live;
        switch (spec.id()) {
            case "ext.fc_on": return b(l.bound() && l.on());
            case "ext.fc_locked": return b(l.bound() && l.locked());
            case "ext.fc_track": return b(l.bound() && l.locked() && l.settled());
            case "ext.fc_quality": return l.bound() && l.locked() ? clamp(l.quality(), 0f, 1f) : 0;
            case "ext.fc_range": return l.bound() && l.locked() ? Math.max(0f, l.rangeM()) : 0;
            case "ext.fc_hold": return b(l.bound() && l.locked() && l.hold());
            case "ext.fc_ready": return l.bound() ? Math.max(0, l.ready()) : 0;
            case "ext.fc_away": return b(l.firedTick() != Long.MIN_VALUE && gameTime - l.firedTick() >= 0 && gameTime - l.firedTick() < AWAY_TICKS);
            default: return 0;
        }
    }

    public static boolean isFcPort(@Nullable String id) {
        return id != null && id.startsWith("ext.fc_");
    }

    /** {@code ext.fc_guid}：0 PN / 1 APN / 2 纯追踪（四舍五入、夹限）。 */
    public static int guidanceIndex(double v) {
        if (!Double.isFinite(v)) return 0;
        return (int) Math.max(0, Math.min(2, Math.round(v)));
    }

    /** {@code ext.fc_wpn}：武器清单序号（四舍五入、夹到 0..15）。 */
    public static int weaponIndex(double v) {
        if (!Double.isFinite(v)) return 0;
        return (int) Math.max(0, Math.min(15, Math.round(v)));
    }

    /**
     * 发射门槛（核心先判，过了才调火控原发射流程；锁定 / 射程 / 弹药就绪等细则仍由火控流程判）。
     * 次序：有火控 → 总保险 → 有人在席 → 火控开机 → 选中武器存在 → 非友军。
     */
    public static int fireVerdict(boolean bound, boolean armed, boolean operatorSeated, boolean fcrOn,
                                  boolean weaponExists, boolean holdFire) {
        if (!bound) return NO_FCR;
        if (!armed) return NOT_ARMED;
        if (!operatorSeated) return NO_OPERATOR;
        if (!fcrOn) return FCR_OFF;
        if (!weaponExists) return NO_WEAPON;
        if (holdFire) return HOLD_FIRE;
        return OK;
    }

    /** 候选火控：{@code {距离², sameShip(1/0), asLong}}。同船优先、半径内、最近、再按 asLong 小者（确定性）。返回下标或 -1。 */
    public static int choose(List<double[]> candidates) {
        int best = -1;
        double r2 = BIND_RADIUS * BIND_RADIUS;
        for (int i = 0; i < candidates.size(); i++) {
            double[] c = candidates.get(i);
            if (c[1] == 0 || c[0] > r2) continue;
            if (best < 0) {
                best = i;
                continue;
            }
            double[] b = candidates.get(best);
            if (c[0] < b[0] || (c[0] == b[0] && c[2] < b[2])) best = i;
        }
        return best;
    }

    private static double b(boolean v) {
        return v ? 1 : 0;
    }

    private static double clamp(float v, float lo, float hi) {
        return !Float.isFinite(v) ? lo : Math.max(lo, Math.min(hi, v));
    }
}
