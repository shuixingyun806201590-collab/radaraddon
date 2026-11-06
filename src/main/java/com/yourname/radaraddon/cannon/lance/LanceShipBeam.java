package com.yourname.radaraddon.cannon.lance;

/**
 * LANCE 船上光束（用户 11-06：快速 VS 飞机上的光矛，光束跟不上、高速时消失）。
 * <p>
 * 原因：服务端每 2 tick 发一次世界坐标炮口，客户端在两包间隔里跳 >8 格就不插值直接“新起点”，
 * 而那个世界点比客户端按 VS 渲染变换画出来的船体晚约 2 tick + 网络延迟，10 格/tick 的飞机上落后 20+ 格，
 * 光束挂在机后或驾驶员镜头后面，看起来像没了。
 * <p>
 * 修法：船上的光矛另发船坞（ship-local）坐标的炮口点和炮轴方向；客户端每帧用这艘船的渲染变换
 * （VS ClientShip renderTransform，本帧 partialTick）把它们变到世界，再画。远端：命中时保持服务端的世界命中点；
 * 没命中（空射）时 = 炮口 + 变换后的方向 × 射程。不在船上的光矛仍走世界坐标包。纯 Java，离线测试直接 javac。
 */
public final class LanceShipBeam {
    private LanceShipBeam() {}

    /** 船坞点 → 世界点（客户端 = 本帧渲染变换）；拿不到返回 null。 */
    public interface ShipTransform {
        double[] point(double x, double y, double z);
    }

    /**
     * @param yardMuzzle 炮口出光点（船坞坐标）
     * @param yardDir    炮轴（船坞坐标，单位向量）
     * @param hitWorld   远端是否为服务端算出的世界命中点
     * @param worldEnd   世界命中点（hitWorld 时用）
     * @param freeLen    空射射程（不命中时用）
     * @return {fromX,fromY,fromZ,toX,toY,toZ,dirX,dirY,dirZ}，变换失败返回 null（调用方退回世界坐标包）
     */
    public static double[] endpoints(ShipTransform t, double[] yardMuzzle, double[] yardDir, boolean hitWorld,
                                     double[] worldEnd, double freeLen) {
        if (t == null || yardMuzzle == null || yardDir == null) return null;
        double[] a = t.point(yardMuzzle[0], yardMuzzle[1], yardMuzzle[2]);
        double[] b = t.point(yardMuzzle[0] + yardDir[0], yardMuzzle[1] + yardDir[1], yardMuzzle[2] + yardDir[2]);
        if (a == null || b == null) return null;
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
