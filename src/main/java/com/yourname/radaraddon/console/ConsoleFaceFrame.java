package com.yourname.radaraddon.console;

import net.minecraft.core.Direction;

/**
 * 面板面的局部坐标系（纯数学，双端共用；无 Minecraft 渲染/世界依赖，只用 {@link Direction}）。
 * <ul>
 *   <li>{@code origin}：面向面板时左下角格子 (0,0) 的角点，方块局部坐标 [0,1]³</li>
 *   <li>{@code right}/{@code up}：格子 +cx / +cy 方向的单位向量；{@code normal}：面朝外法线</li>
 *   <li>{@code upLen}：沿 {@code up} 方向整面的长度（竖板/台面 1，斜台 1/cos30°）</li>
 * </ul>
 * 格子坐标 s,t ∈ [0,1) 为整面归一化坐标；格子 = floor(s·4), floor(t·4)。
 * 与 {@code SensorDisplayLayout.axes} 一致：竖板 right = FACING 逆时针、up = 天空。
 */
public final class ConsoleFaceFrame {

    public static final int CELLS = 4;

    public final ConsolePanelKind kind;
    public final Direction facing;
    public final Direction orientation;
    /** 方块局部坐标 */
    public final double ox, oy, oz;
    public final double rx, ry, rz;
    public final double ux, uy, uz;
    public final double nx, ny, nz;
    public final double upLen;

    private ConsoleFaceFrame(ConsolePanelKind kind, Direction facing, Direction orientation,
                             double[] o, double[] r, double[] u, double[] n, double upLen) {
        this.kind = kind;
        this.facing = facing;
        this.orientation = orientation;
        ox = o[0]; oy = o[1]; oz = o[2];
        rx = r[0]; ry = r[1]; rz = r[2];
        ux = u[0]; uy = u[1]; uz = u[2];
        nx = n[0]; ny = n[1]; nz = n[2];
        this.upLen = upLen;
    }

    /**
     * @param facing      竖板/斜台：水平朝向（面法线的水平分量）；台面：忽略（视为 UP）
     * @param orientation 台面画面"上"的水平方向；其余形态忽略
     */
    public static ConsoleFaceFrame of(ConsolePanelKind kind, Direction facing, Direction orientation) {
        Direction f = facing == null || !facing.getAxis().isHorizontal() ? Direction.NORTH : facing;
        Direction o = orientation == null || !orientation.getAxis().isHorizontal() ? Direction.NORTH : orientation;
        double[] c = {0.5, 0.5, 0.5};
        switch (kind) {
            case DESK: {
                double[] up = vec(o);
                double[] right = vec(o.getClockWise());
                double[] n = {0, 1, 0};
                double[] origin = add(c, scale(n, 0.5), scale(right, -0.5), scale(up, -0.5));
                return new ConsoleFaceFrame(kind, Direction.UP, o, origin, right, up, n, 1.0);
            }
            case SLANT: {
                double a = Math.toRadians(ConsolePanelKind.SLANT_DEG);
                double[] fv = vec(f);
                double[] right = vec(f.getCounterClockWise());
                // 面从前下沿向上向后倾：up 向量后仰 30°
                double[] up = {-fv[0] * Math.sin(a), Math.cos(a), -fv[2] * Math.sin(a)};
                double[] n = {fv[0] * Math.cos(a), Math.sin(a), fv[2] * Math.cos(a)};
                double[] origin = add(c, scale(fv, 0.5), scale(right, -0.5), new double[]{0, -0.5, 0});
                return new ConsoleFaceFrame(kind, f, o, origin, right, up, n, 1.0 / Math.cos(a));
            }
            case WALL:
            default: {
                double[] fv = vec(f);
                double[] right = vec(f.getCounterClockWise());
                double[] up = {0, 1, 0};
                double[] origin = add(c, scale(fv, 0.5), scale(right, -0.5), new double[]{0, -0.5, 0});
                return new ConsoleFaceFrame(kind, f, o, origin, right, up, fv, 1.0);
            }
        }
    }

    /** 方块局部点 → 整面归一化坐标 {s, t, h}（h = 到面的法向距离，可用于容差判断）。 */
    public double[] localToFace(double lx, double ly, double lz) {
        double dx = lx - ox, dy = ly - oy, dz = lz - oz;
        double s = dx * rx + dy * ry + dz * rz;
        double t = (dx * ux + dy * uy + dz * uz) / upLen;
        double h = dx * nx + dy * ny + dz * nz;
        return new double[]{s, t, h};
    }

    /** 整面归一化坐标 (s,t) + 法向抬高 h → 方块局部点。 */
    public double[] faceToLocal(double s, double t, double h) {
        double tl = t * upLen;
        return new double[]{
                ox + s * rx + tl * ux + h * nx,
                oy + s * ry + tl * uy + h * ny,
                oz + s * rz + tl * uz + h * nz};
    }

    /** 格子 (cx,cy) 中心的方块局部点（面上 1/32 抬高）。 */
    public double[] cellCenterLocal(int cx, int cy) {
        return faceToLocal((cx + 0.5) / CELLS, (cy + 0.5) / CELLS, 1.0 / 32.0);
    }

    /** 占 w×h 的部件（左下格 cx,cy）的中心。 */
    public double[] partCenterLocal(int cx, int cy, int w, int h) {
        return faceToLocal((cx + w * 0.5) / CELLS, (cy + h * 0.5) / CELLS, 1.0 / 32.0);
    }

    /** 命中面方向是否属于这块面板的"正面"（斜台接受 FACING 与 UP 两个台阶面）。 */
    public boolean acceptsHitSide(Direction hitSide) {
        if (hitSide == null) return false;
        switch (kind) {
            case DESK:
                return hitSide == Direction.UP;
            case SLANT:
                return hitSide == facing || hitSide == Direction.UP;
            case WALL:
            default:
                return hitSide == facing;
        }
    }

    public static double[] vec(Direction d) {
        return new double[]{d.getStepX(), d.getStepY(), d.getStepZ()};
    }

    private static double[] scale(double[] v, double k) {
        return new double[]{v[0] * k, v[1] * k, v[2] * k};
    }

    private static double[] add(double[]... vs) {
        double x = 0, y = 0, z = 0;
        for (double[] v : vs) {
            x += v[0];
            y += v[1];
            z += v[2];
        }
        return new double[]{x, y, z};
    }
}
