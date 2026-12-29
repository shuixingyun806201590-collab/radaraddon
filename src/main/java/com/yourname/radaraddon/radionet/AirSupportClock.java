package com.yourname.radaraddon.radionet;

import java.util.Locale;

/**
 * 队友机进入方向的 12 点钟盘（RW-3，用户 11-05："让 ai 飞机从哪个方向攻击……玩家点击多少点的位置 ai 就会从选定的点钟的指针指向方向入场"）。
 * 地图上方为北：12 点 = 从北边进来，3 点 = 东，6 点 = 南，9 点 = 西。纯规则，客户端钟盘与服务端回报共用，离线可测。顶层类。
 */
public final class AirSupportClock {
    /** 0 = 不指定（自动），其余 1..12。 */
    public static final int AUTO = 0, OUTSIDE = -1;

    public static final String CLUSTER = "jh17-cbu", JDAM = "noxes-jdam";

    private AirSupportClock() {}

    /** Bearing of the ingress point, clockwise from north. The aircraft flies toward the centre. */
    public static int bearing(int hour) {
        return (hour % 12) * 30;
    }

    public static boolean accepts(String requested, String blueprint) {
        return "".equals(requested) || (CLUSTER.equals(requested) || JDAM.equals(requested))
                && requested.equals(blueprint);
    }

    /** 钟点 {@code hour} 在屏幕上的角度（弧度，0 = 向右，-π/2 = 向上；与 RadioWheelChrome 同约定）。 */
    public static double screenAngle(int hour) {
        return -Math.PI / 2 + Math.toRadians(30.0 * hour);
    }

    /**
     * 鼠标在钟盘上点的是几点：离中心 ≤ {@code rAuto} = {@link #AUTO}（中心"自动"）；{@code rAuto}..{@code rOut} 之间按方向取最近的钟点；
     * 更远 = {@link #OUTSIDE}。
     */
    public static int hourAt(double mx, double my, double cx, double cy, double rAuto, double rOut) {
        double dx = mx - cx, dy = my - cy, d = Math.hypot(dx, dy);
        if (!(d <= rOut)) return OUTSIDE;
        if (d <= rAuto) return AUTO;
        double deg = Math.toDegrees(Math.atan2(dx, -dy)); // 0 = 上（北），顺时针为正
        if (deg < 0) deg += 360;
        int h = (int) Math.round(deg / 30.0) % 12;
        return h == 0 ? 12 : h;
    }

    /** 例："3 点（东）"、"12 点（北）"、"7 点（西南）"。 */
    public static String hourZh(int hour) {
        if (hour < 1 || hour > 12) return "自动";
        String side = switch (hour) {
            case 12 -> "北";
            case 1, 2 -> "东北";
            case 3 -> "东";
            case 4, 5 -> "东南";
            case 6 -> "南";
            case 7, 8 -> "西南";
            case 9 -> "西";
            default -> "西北";
        };
        return String.format(Locale.ROOT, "%d 点（%s）", hour, side);
    }
}
