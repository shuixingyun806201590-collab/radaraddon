package com.yourname.radaraddon.console;

import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/**
 * 面板点击 → 格子（TK-007 §1.1）。复用传感器显示器的思路：命中面 == 正面，局部坐标沿 right/up 取 0..1 再 ×4 取整；
 * 斜台把命中点沿面法线投影回 30° 面板平面再算（阶梯碰撞箱距平面 ≤ 1.5 px，视差误差 &lt; 1 格的 1/3）。
 * 双端共用、纯函数；服务端用它自己算格子（放置/拆卸走 vanilla use，不信任客户端格子）。
 */
public final class ConsoleHit {

    /** 格子列/行 0..3，u/v 为格内 0..1，s/t 为整面 0..1。 */
    public final int cx, cy;
    public final float u, v;
    public final float s, t;

    private ConsoleHit(int cx, int cy, float u, float v, float s, float t) {
        this.cx = cx;
        this.cy = cy;
        this.u = u;
        this.v = v;
        this.s = s;
        this.t = t;
    }

    public int cell() {
        return cell(cx, cy);
    }

    /** NBT/网络里的格子编号 = cy*4+cx（TK-007 §2）。 */
    public static int cell(int cx, int cy) {
        return cy * ConsoleFaceFrame.CELLS + cx;
    }

    public static int cx(int cell) {
        return cell & 3;
    }

    public static int cy(int cell) {
        return (cell >> 2) & 3;
    }

    public static boolean validCell(int cell) {
        return cell >= 0 && cell < ConsoleFaceFrame.CELLS * ConsoleFaceFrame.CELLS;
    }

    /**
     * @param hitSide 射线命中的方块面
     * @param lx,ly,lz 命中点的方块局部坐标（hit.location − blockPos；VS 船上 hit 已是船坞坐标，直接可用）
     * @return 不在正面 / 投影落在面外 → null
     */
    @Nullable
    public static ConsoleHit of(ConsoleFaceFrame frame, @Nullable Direction hitSide, double lx, double ly, double lz) {
        if (frame == null || !frame.acceptsHitSide(hitSide)) return null;
        if (!finite(lx) || !finite(ly) || !finite(lz)) return null;
        double[] st = frame.localToFace(lx, ly, lz);
        double s = st[0], t = st[1];
        // 面边缘的浮点误差（命中点恰在 1.0）：收进最后一格；真正落在面外的拒绝
        final double eps = 1e-4;
        if (s < -eps || s > 1 + eps || t < -eps || t > 1 + eps) return null;
        s = clamp01(s);
        t = clamp01(t);
        int cx = Math.min(ConsoleFaceFrame.CELLS - 1, (int) Math.floor(s * ConsoleFaceFrame.CELLS));
        int cy = Math.min(ConsoleFaceFrame.CELLS - 1, (int) Math.floor(t * ConsoleFaceFrame.CELLS));
        float u = (float) (s * ConsoleFaceFrame.CELLS - cx);
        float v = (float) (t * ConsoleFaceFrame.CELLS - cy);
        return new ConsoleHit(cx, cy, u, v, (float) s, (float) t);
    }

    private static boolean finite(double d) {
        return Double.isFinite(d) && Math.abs(d) <= 2.0;
    }

    private static double clamp01(double d) {
        return d < 0 ? 0 : (d >= 1 ? Math.nextDown(1.0) : d);
    }

    @Override
    public String toString() {
        return "ConsoleHit[" + cx + "," + cy + " u=" + u + " v=" + v + "]";
    }
}
