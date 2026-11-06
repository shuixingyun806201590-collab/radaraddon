package com.yourname.radaraddon.cannon.lance;

import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.ShipPointTransform;

/**
 * LANCE 船上光束（用户 11-06：快速 VS 飞机上的光矛，光束跟不上、高速时消失）。TK-015 规则 1 的第一个用户。
 * <p>
 * 原因：服务端每 2 tick 发一次世界坐标炮口，客户端在两包间隔里跳 >8 格就不插值直接“新起点”，
 * 而那个世界点比客户端按 VS 渲染变换画出来的船体晚约 2 tick + 网络延迟，10 格/tick 的飞机上落后 20+ 格。
 * <p>
 * 修法：炮口点与“炮口 + 1 格炮轴”点都按 {@link ShipAnchorPoint}（shipId + 船坞坐标 + 世界兜底）传；
 * 客户端每帧用该船渲染变换解析，方向 = 两点之差。远端：命中时保持服务端的世界命中点；空射 = 炮口 + 方向 × 射程。
 * 船不在本机时两点都退回世界兜底点，等于旧行为。纯 Java，离线测试直接 javac。
 */
public final class LanceShipBeam {
    private LanceShipBeam() {}

    /**
     * @param t        该船本帧渲染变换（null = 用世界兜底点）
     * @param muzzle   炮口出光点锚点
     * @param bore     炮口沿炮轴 1 格处的锚点
     * @param hitWorld 远端是否为服务端算出的世界命中点
     * @param worldEnd 世界命中点（hitWorld 时用）
     * @param freeLen  空射射程（不命中时用）
     * @return {fromX,fromY,fromZ,toX,toY,toZ,dirX,dirY,dirZ}；两点重合返回 null
     */
    public static double[] endpoints(ShipPointTransform t, ShipAnchorPoint muzzle, ShipAnchorPoint bore, boolean hitWorld,
                                     double[] worldEnd, double freeLen) {
        if (muzzle == null || bore == null) return null;
        double[] a = muzzle.resolve(t);
        double[] b = bore.resolve(t);
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(l > 1.0e-9) || !Double.isFinite(l)) return null;
        dx /= l;
        dy /= l;
        dz /= l;
        double[] to;
        if (hitWorld && worldEnd != null) {
            to = worldEnd;
        } else {
            double len = Double.isFinite(freeLen) ? Math.max(0.0, freeLen) : 0.0;
            to = new double[]{a[0] + dx * len, a[1] + dy * len, a[2] + dz * len};
        }
        return new double[]{a[0], a[1], a[2], to[0], to[1], to[2], dx, dy, dz};
    }
}
