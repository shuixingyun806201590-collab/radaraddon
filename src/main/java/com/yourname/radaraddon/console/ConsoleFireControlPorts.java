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
            case "ext.fc_ttg": return l.bound() ? Math.max(0f, l.ttg()) : 0;
            case "ext.fc_hit": return b(l.bound() && recent(l.hitTick(), gameTime));
            case "ext.fc_miss": return b(l.bound() && recent(l.missTick(), gameTime));
            case "ext.fc_in_gate": return b(l.bound() && l.manual() && l.inGate());
            case "ext.fc_az": return l.bound() ? wrap360(l.az()) : 0;
            case "ext.fc_el": return l.bound() ? l.el() : 0;
            case "ext.fc_iff_friend": return b(l.bound() && l.iffFriend() && recent(l.iffTick(), gameTime));
            case "ext.fc_iff_unknown": return b(l.bound() && !l.iffFriend() && recent(l.iffTick(), gameTime));
            case "ext.fc_away": return b(l.firedTick() != Long.MIN_VALUE && gameTime - l.firedTick() >= 0 && gameTime - l.firedTick() < AWAY_TICKS);
            default: return 0;
        }
    }

    private static boolean recent(long tick, long now) {
        return tick != Long.MIN_VALUE && now - tick >= 0 && now - tick < AWAY_TICKS;
    }

    // ---------------------------------------------------------------- FC-2 手动跟踪（纯几何）

    /** 满杆时天线转速（度 / tick）：方位 2、仰角 1（9K33 / S-75 的手轮手感：满杆 2 s 转 40°） */
    public static final float MAX_AZ_RATE = 2f, MAX_EL_RATE = 1f;
    public static final float MIN_EL = -5f, MAX_EL = 85f;
    /** 波门：角度半宽（度）、距离半宽（锁定距离的比例，至少 40 m） */
    public static final float GATE_HALF_DEG = 4f;
    public static final float GATE_HALF_FRAC = 0.06f, GATE_HALF_MIN_M = 40f;

    /** 拨杆 / 手轮速率（−1..1）积分一拍：{方位（0..360 数学角）, 仰角（夹限）}。 */
    public static float[] steer(float az, float el, double azRate, double elRate) {
        double ar = Double.isFinite(azRate) ? Math.max(-1, Math.min(1, azRate)) : 0;
        double er = Double.isFinite(elRate) ? Math.max(-1, Math.min(1, elRate)) : 0;
        float naz = wrap360((float) (az + ar * MAX_AZ_RATE));
        float nel = (float) Math.max(MIN_EL, Math.min(MAX_EL, el + er * MAX_EL_RATE));
        return new float[]{naz, nel};
    }

    /** 世界向量 → {方位（PPI 数学角：0 东 = +X、90 南 = +Z，与碟、{@code set.az_mark} 同制）, 仰角, 斜距}。 */
    public static double[] aimOf(double dx, double dy, double dz) {
        double h = Math.hypot(dx, dz);
        double az = Math.toDegrees(Math.atan2(dz, dx));
        if (az < 0) az += 360;
        return new double[]{az, Math.toDegrees(Math.atan2(dy, Math.max(1e-9, h))), Math.sqrt(h * h + dy * dy)};
    }

    public static float gateHalfM(float lockRange) {
        return Math.max(GATE_HALF_MIN_M, GATE_HALF_FRAC * Math.max(0f, lockRange));
    }

    /** 目标（方位、仰角、斜距）落在手动波门里吗。 */
    public static boolean inGate(double tAz, double tEl, double tRange, float az, float el, float gateM, float gateHalfM) {
        double daz = Math.abs(((tAz - az) % 360 + 540) % 360 - 180);
        return daz <= GATE_HALF_DEG && Math.abs(tEl - el) <= GATE_HALF_DEG && Math.abs(tRange - gateM) <= gateHalfM;
    }

    /** 候选 {方位, 仰角, 斜距}：波门里误差最小者的下标（角度按度、距离按门半宽归一）；没有 → −1。 */
    public static int pickInGate(List<double[]> c, float az, float el, float gateM, float gateHalfM) {
        int best = -1;
        double bestErr = Double.MAX_VALUE;
        for (int i = 0; i < c.size(); i++) {
            double[] t = c.get(i);
            if (!inGate(t[0], t[1], t[2], az, el, gateM, gateHalfM)) continue;
            double daz = Math.abs(((t[0] - az) % 360 + 540) % 360 - 180);
            double err = daz / GATE_HALF_DEG + Math.abs(t[1] - el) / GATE_HALF_DEG + Math.abs(t[2] - gateM) / gateHalfM;
            if (err < bestErr) {
                bestErr = err;
                best = i;
            }
        }
        return best;
    }

    public static float wrap360(float v) {
        if (!Float.isFinite(v)) return 0f;
        float w = v % 360f;
        return w < 0 ? w + 360f : w;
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

    /** 本拍有没有接了线的火控席 IN 口（{@code ext.fc_*}）变化——"动了火控席的开关"。 */
    /** 接了任一火控输入端口 = 本台是火控席（FC-5：核心才当火控雷达）。 */
    public static boolean anyWiredInput(ConsoleCoreInputs in) {
        for (ConsoleCorePorts.Spec s : ConsoleCorePorts.all()) {
            if (!s.output() && isFcPort(s.id()) && in.connected(s.id())) return true;
        }
        return false;
    }

    public static boolean anyWiredInputChanged(ConsoleCoreInputs in) {
        for (ConsoleCorePorts.Spec s : ConsoleCorePorts.all()) {
            if (s.output() || !isFcPort(s.id())) continue;
            if (in.connected(s.id()) && in.changed(s.id())) return true;
        }
        return false;
    }

    /** {@code ext.fc_iff_code}：应答机码 1..9999；0 / 非法 = 不改（0 在 IffRegistry 里是"删码"，不能因为拨轮没拨就把本船码清掉）。 */
    public static int iffCode(double v) {
        if (!Double.isFinite(v)) return 0;
        long c = Math.round(v);
        return c >= 1 && c <= 9999 ? (int) c : 0;
    }

    /** 视线随动点的最近距离（m）：门太近时炮口不至于指着自己船上。 */
    public static final float DIRECTOR_MIN_M = 200f;

    /** 火控视线点：从 {@code o} 沿（方位 PPI 数学角 0 东 / 90 南，仰角）走 max(门, {@link #DIRECTOR_MIN_M})。 */
    public static double[] directorPoint(double ox, double oy, double oz, float az, float el, float gateM) {
        double d = Math.max(DIRECTOR_MIN_M, Float.isFinite(gateM) ? gateM : 0f);
        double a = Math.toRadians(az), e = Math.toRadians(el);
        return new double[]{ox + Math.cos(a) * Math.cos(e) * d, oy + Math.sin(e) * d, oz + Math.sin(a) * Math.cos(e) * d};
    }

    /** 询问对象：锁定目标 > 手动波门目标 > 本台标记目标；都没有 → 0。 */
    public static long iffTarget(long locked, boolean manual, long gateTarget, long marked) {
        if (locked != 0L) return locked;
        if (manual && gateTarget != 0L) return gateTarget;
        return marked;
    }

    /** {@code ext.fc_sel}：火控序号 0..7（四舍五入、夹限）。 */
    public static int selIndex(double v) {
        if (!Double.isFinite(v)) return 0;
        return (int) Math.max(0, Math.min(7, Math.round(v)));
    }

    /** 在飞剩余时间：记录值减去记录后过去的时间；记录超过 2 s 没更新视为过期（0）。 */
    public static float ttgNow(float ttg, long tick, long now) {
        long age = now - tick;
        if (age < 0 || age > 40) return 0f;
        return Math.max(0f, ttg - age / 20f);
    }

    /** 第 n 近的合格火控（同 {@link #choose} 的规则排序）；不够 n+1 台 → −1。 */
    public static int chooseNth(List<double[]> candidates, int n) {
        List<double[]> left = new java.util.ArrayList<>(candidates);
        List<Integer> idx = new java.util.ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) idx.add(i);
        for (int k = 0; ; k++) {
            int b = choose(left);
            if (b < 0) return -1;
            if (k == n) return idx.get(b);
            left.remove(b);
            idx.remove(b);
        }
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
