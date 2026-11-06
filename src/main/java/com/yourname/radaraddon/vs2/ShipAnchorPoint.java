package com.yourname.radaraddon.vs2;

/**
 * 船锚点（TK-015 规则 1）：VS 船上方块发出的任何客户端效果，位置都按“shipId + 船坞坐标 + 世界兜底点”传，
 * 客户端每帧用该船渲染变换解析；船在客户端不认识时用世界兜底点。不在船上时 shipId = 0，只有世界点。
 * 纯 Java（不含 MC 类），编解码见 {@link ShipAnchorCodec}，客户端解析见 {@link ShipAnchor}。
 */
public final class ShipAnchorPoint {
    public final long shipId;
    public final double lx, ly, lz;
    public final double wx, wy, wz;

    public ShipAnchorPoint(long shipId, double lx, double ly, double lz, double wx, double wy, double wz) {
        this.shipId = shipId;
        this.lx = lx;
        this.ly = ly;
        this.lz = lz;
        this.wx = wx;
        this.wy = wy;
        this.wz = wz;
    }

    public static ShipAnchorPoint world(double x, double y, double z) {
        return new ShipAnchorPoint(0L, 0, 0, 0, x, y, z);
    }

    public boolean onShip() {
        return shipId != 0L;
    }

    /** 本帧世界位置：船上且变换可用 → 变换(船坞点)；否则世界兜底点。 */
    public double[] resolve(ShipPointTransform t) {
        if (onShip() && t != null) {
            double[] p = t.point(lx, ly, lz);
            if (p != null && Double.isFinite(p[0]) && Double.isFinite(p[1]) && Double.isFinite(p[2])) return p;
        }
        return new double[]{wx, wy, wz};
    }

    public boolean sane() {
        return Double.isFinite(wx) && Double.isFinite(wy) && Double.isFinite(wz)
                && Math.abs(wx) < 3.2e7 && Math.abs(wz) < 3.2e7 && Math.abs(wy) < 1.0e5
                && (!onShip() || (Double.isFinite(lx) && Double.isFinite(ly) && Double.isFinite(lz)
                    && Math.abs(lx) < 1.0e8 && Math.abs(lz) < 1.0e8 && Math.abs(ly) < 1.0e5));
    }
}
