package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsolePortGeometry;
import com.yourname.radaraddon.console.ConsoleSignal;

/**
 * 线缆 3D 网格（PL-008 A3，纯 Java）：背面实际走线画成方管（近 4 面 / 中 2 面），整根信号色（A+：上亮下暗），
 * V 同轴黑身 + 两头琥珀色环；正面只画端子上的插头；接线示意（正面悬链）由渲染器以半透明缓冲调用 {@link #ghost}。
 * 折线首尾两段是"插进方块"的那一小段，在方块实体里看不见，不出面。
 */
public final class ConsoleCableMesh {

    /** 插头：方截面宽、伸出端口点的长度 */
    public static final float PLUG_W = 1.6f / 16f;
    public static final float PLUG_OUT = 0.03f;
    /** V 色环 */
    static final float RING_LEN = 0.06f;

    private ConsoleCableMesh() {}

    /** 背面走线。{@code colour} 允许被闪白 / 高亮覆盖；{@code near} = 方管 4 面 + V 色环，否则扁带 1 面。 */
    public static void route(ConsoleMesh m, double[] pts, ConsoleSignal type, int colour, boolean near) {
        int n = pts.length / 3;
        if (n < 3) return;
        int dark = colour == type.body ? type.dark : ConsoleMesh.blend(colour, 0xFF000000);
        float w = type.width;
        int sides = near ? 4 : 1;
        // 贴面板一侧永远看不见：前半程藏 A 端穿出方向的反向那面，后半程藏 B 端的（穿出方向 = 段 1 / 段 n-3 的走向）
        float[] hideA = near ? dir(pts, 1, -1f) : null, hideB = near ? dir(pts, n - 3, 1f) : null;
        // 线段 1..n-3（去掉首尾插入段）
        for (int i = 1; i < n - 2; i++) {
            // 每段两头各延长半个线宽，拐角处方管互相盖住不露缝
            float ax = (float) pts[i * 3], ay = (float) pts[i * 3 + 1], az = (float) pts[i * 3 + 2];
            float bx = (float) pts[i * 3 + 3], by = (float) pts[i * 3 + 4], bz = (float) pts[i * 3 + 5];
            float dx = bx - ax, dy = by - ay, dz = bz - az, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l < 1e-5f) continue;
            float e = w * 0.5f / l;
            m.tube(ax - dx * e, ay - dy * e, az - dz * e, bx + dx * e, by + dy * e, bz + dz * e, w, ConsolePartSprite.PAINT, colour, dark, false, sides,
                    i <= (n - 2) / 2 ? hideA : hideB);
        }
        if (near && type.ring != 0) {
            ring(m, pts, 1, true, w, type.ring);
            ring(m, pts, n - 3, false, w, type.ring);
        }
    }

    /** 段 i 的单位走向 × sign；退化 → null。 */
    static float[] dir(double[] pts, int i, float sign) {
        if (i < 0 || i * 3 + 5 >= pts.length) return null;
        double dx = pts[i * 3 + 3] - pts[i * 3], dy = pts[i * 3 + 4] - pts[i * 3 + 1], dz = pts[i * 3 + 5] - pts[i * 3 + 2];
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 1e-9 ? null : new float[]{(float) (dx / l * sign), (float) (dy / l * sign), (float) (dz / l * sign)};
    }

    /** 色环：在背面穿出点附近套一截略粗的管。 */
    private static void ring(ConsoleMesh m, double[] pts, int seg, boolean atStart, float w, int colour) {
        float ax = (float) pts[seg * 3], ay = (float) pts[seg * 3 + 1], az = (float) pts[seg * 3 + 2];
        float bx = (float) pts[seg * 3 + 3], by = (float) pts[seg * 3 + 4], bz = (float) pts[seg * 3 + 5];
        float dx = bx - ax, dy = by - ay, dz = bz - az, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-5f) return;
        dx /= l; dy /= l; dz /= l;
        // 穿出点 = 段 1 的末端（背面外侧）/ 段 n-3 的起点
        float px = atStart ? bx : ax, py = atStart ? by : ay, pz = atStart ? bz : az;
        float k = Math.min(RING_LEN, l);
        m.tube(px - dx * k * 0.5f, py - dy * k * 0.5f, pz - dz * k * 0.5f, px + dx * k * 0.5f, py + dy * k * 0.5f, pz + dz * k * 0.5f,
                w * 1.4f, ConsolePartSprite.PAINT, colour, ConsoleMesh.blend(colour, 0xFF000000), false, 4);
    }

    /** 正面插头：端口点处沿法线的一截信号色方柱（从面到端口点再伸出 {@link #PLUG_OUT}）+ 黑色端面。 */
    public static void plug(ConsoleMesh m, double[] port, double[] n, ConsoleSignal type, int colour) {
        double back = ConsolePortGeometry.LIFT;
        float ax = (float) (port[0] - n[0] * back), ay = (float) (port[1] - n[1] * back), az = (float) (port[2] - n[2] * back);
        float bx = (float) (port[0] + n[0] * PLUG_OUT), by = (float) (port[1] + n[1] * PLUG_OUT), bz = (float) (port[2] + n[2] * PLUG_OUT);
        int c = type.ring != 0 ? type.ring : colour;
        // 侧面只出 3 面：贴着端子座的那一面（法线朝面板下沿方向）看不见
        float[] down = perp(n);
        m.tube(ax, ay, az, bx, by, bz, PLUG_W, ConsolePartSprite.PAINT, c, ConsoleMesh.blend(c, 0xFF000000), false, 4,
                new float[]{-down[0], -down[1], -down[2]});
        // 端面：黑胶木小方片（朝外）
        float h = PLUG_W * 0.5f;
        float[] u = perp(n), v = cross(n, u);
        m.quad(ConsolePartSprite.BAKELITE, 0xFFFFFFFF, false,
                bx - u[0] * h - v[0] * h, by - u[1] * h - v[1] * h, bz - u[2] * h - v[2] * h, 0, 16,
                bx + u[0] * h - v[0] * h, by + u[1] * h - v[1] * h, bz + u[2] * h - v[2] * h, 16, 16,
                bx + u[0] * h + v[0] * h, by + u[1] * h + v[1] * h, bz + u[2] * h + v[2] * h, 16, 0,
                bx - u[0] * h + v[0] * h, by - u[1] * h + v[1] * h, bz - u[2] * h + v[2] * h, 0, 0);
    }

    /** 接线示意（正面悬链），细管 2 面；透明度由 sink 决定。 */
    public static void ghost(ConsoleMesh m, double[] pts, ConsoleSignal type, int colour) {
        int n = pts.length / 3;
        for (int i = 0; i + 1 < n; i++) {
            m.tube((float) pts[i * 3], (float) pts[i * 3 + 1], (float) pts[i * 3 + 2],
                    (float) pts[i * 3 + 3], (float) pts[i * 3 + 4], (float) pts[i * 3 + 5],
                    type.width, ConsolePartSprite.PAINT, colour, colour, true, 2);
        }
    }

    /** 端口标记（待选 / 悬停）：发光小方块。 */
    public static void marker(ConsoleMesh m, double[] p, int colour, float size) {
        float h = size * 0.5f;
        m.box((float) p[0] - h, (float) p[1] - h, (float) p[2] - h, (float) p[0] + h, (float) p[1] + h, (float) p[2] + h,
                ConsolePartSprite.PAINT, ConsoleMesh.FULL, ConsoleMesh.FULL, colour, true, true);
    }

    static float[] perp(double[] n) {
        double ax = Math.abs(n[1]) < 0.9 ? 0 : 1, ay = Math.abs(n[1]) < 0.9 ? 1 : 0;
        // u = a × n 归一
        double ux = ay * n[2], uy = -ax * n[2], uz = ax * n[1] - ay * n[0];
        double l = Math.sqrt(ux * ux + uy * uy + uz * uz);
        return new float[]{(float) (ux / l), (float) (uy / l), (float) (uz / l)};
    }

    static float[] cross(double[] n, float[] u) {
        return new float[]{(float) (n[1] * u[2] - n[2] * u[1]), (float) (n[2] * u[0] - n[0] * u[2]), (float) (n[0] * u[1] - n[1] * u[0])};
    }
}
