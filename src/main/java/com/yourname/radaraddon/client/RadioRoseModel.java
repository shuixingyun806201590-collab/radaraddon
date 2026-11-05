package com.yourname.radaraddon.client;

import com.yourname.radaraddon.radionet.RadioMarkSnap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 对讲机轮盘（commo rose，用户 11-05："卡卡的，参考战争附言 / 丝瓜的 T 键：长按右键开菜单选标点或快捷标点，之后能改"）的纯规则：
 * 轻点 / 长按的分界、光标随鼠标、扇区选择（中心死区 = 取消）、标记满额时替换哪一个、"我的标记"列表。
 * 不引用 Minecraft 类型，离线可测（tools/ai/test_radio_rose.py）。顶层类。
 */
public final class RadioRoseModel {
    /** 按住右键超过这么多 tick 开轮盘；更短的轻点 = 快速标敌。 */
    public static final int TAP_TICKS = 5;
    /** 光标：鼠标每转 1° 走这么多 GUI 像素（原版灵敏度已乘过）。 */
    public static final double CURSOR_PER_DEG = 6.0;
    /** 光标最远离中心（相对 min(屏宽, 屏高)）。 */
    public static final double CURSOR_CAP = 0.36;
    /** 打开 / 换层的淡入（毫秒）。 */
    public static final int ENTER_MS = 90;

    private RadioRoseModel() {}

    /** 松开右键时按了多久：短于 {@link #TAP_TICKS} 是轻点。 */
    public static boolean isTap(int usedTicks) {
        return usedTicks >= 0 && usedTicks < TAP_TICKS;
    }

    /** 光标走一步：{@code d} 为鼠标转角（°，右 / 下为正），返回新位置 {x, y}，限在 {@code cap} 像素圆内。 */
    public static double[] cursor(double x, double y, double dYawDeg, double dPitchDeg, double cap) {
        double nx = x + dYawDeg * CURSOR_PER_DEG, ny = y + dPitchDeg * CURSOR_PER_DEG;
        double d = Math.hypot(nx, ny);
        if (cap > 0 && d > cap) {
            nx *= cap / d;
            ny *= cap / d;
        }
        return new double[]{nx, ny};
    }

    /** 光标所在扇区（0 在正上方，顺时针）；在中心死区内返回 -1（松开 = 取消）。 */
    public static int sector(double x, double y, int n, double dead) {
        if (n <= 0 || x * x + y * y < dead * dead) return -1;
        double ang = Math.atan2(y, x) + Math.PI / 2;
        if (ang < 0) ang += Math.PI * 2;
        int i = (int) Math.floor(ang / (Math.PI * 2 / n));
        return Math.max(0, Math.min(n - 1, i));
    }

    /** 我在本网的标记，新的在前。 */
    public static List<RadioMarkSnap> mine(List<RadioMarkSnap> marks, UUID me, int iff) {
        List<RadioMarkSnap> out = new ArrayList<>();
        if (marks == null || me == null || iff <= 0) return out;
        for (RadioMarkSnap m : marks) if (m != null && m.iff == iff && me.equals(m.owner) && m.code > 0) out.add(m);
        out.sort(Comparator.comparingLong((RadioMarkSnap m) -> m.createdTick).reversed().thenComparingInt(m -> m.code));
        return out;
    }

    /** 再标一个会超出每人上限时，先删掉的那个（我最旧的标记）代号；没满返回 -1。 */
    public static int replaceCode(List<RadioMarkSnap> marks, UUID me, int iff, int cap) {
        List<RadioMarkSnap> own = mine(marks, me, iff);
        if (cap <= 0 || own.size() < cap) return -1;
        return own.get(own.size() - 1).code;
    }

    /** 例："07 敌 步兵 · 320m"。 */
    public static String label(RadioMarkSnap m, String affZh, String fnZh, double px, double pz) {
        return String.format(Locale.ROOT, "%02d %s %s · %dm", m.code, affZh, fnZh, Math.round(Math.hypot(m.x - px, m.z - pz)));
    }
}
