package com.yourname.radaraddon.sensor;

/**
 * ALT-1（用户 11-06）：机载雷达对空中目标的高度增益。纯 Java，无 Minecraft 依赖；顶层类，勿写内部类型。
 * <ul>
 *   <li>高度 = 船心 Y − 海平面，与座舱 HUD 的 ALT 同一个式子（{@link #altitudeM}，HUD 也调它，两边不会漂）。</li>
 *   <li>增益曲线 {@link #mul}：&lt;300 m ×1.0；300 ×1.1；500 ×3.0；800 ×5.0；&gt;800 ×5.0，点间线性。
 *   例：平常 1200 m 才发现的敌机，自己飞 500 m 时约 3600 m 发现。</li>
 *   <li>成对取大 {@link #pairMul}：max(f(观测者高度), f(目标高度))。飞得高也更容易被看见。</li>
 *   <li>只对空中目标（{@link #airByHeight}，与 AirTargetRule.AIR_CLEARANCE=6 同阈值），只对机载观测者
 *   （观测者高度 NaN = 地面/舰载雷达 → 整体 ×1）。</li>
 *   <li>内核里是距离倍数的四次方乘在雷达方程 SNR 上（R⁴），之后地杂波 / 下视 / 阴影 / CFAR 门限照旧抬高，
 *   山脊遮蔽仍逐面剔除：贴地飞仍然藏得住。硬上限 q.maxRange（8000 / 天线 detectRange）不动。</li>
 * </ul>
 */
public final class RadarAltitudeGain {
    /** 曲线节点（米）与倍数。低于第一个节点 ×1.0。 */
    public static final double ALT_LO = 300.0;
    public static final double ALT_MID = 500.0;
    public static final double ALT_HI = 800.0;
    public static final double MUL_LO = 1.1;
    public static final double MUL_MID = 3.0;
    public static final double MUL_HI = 5.0;
    /** 曲线最大倍数（800 m 以上）。 */
    public static final double MAX_MUL = MUL_HI;
    /** 船底离地/海面超过这么多格算空中；与 AirTargetRule.AIR_CLEARANCE 相同（测试核对）。 */
    public static final double AIR_CLEARANCE = 6.0;

    private RadarAltitudeGain() {}

    /** HUD ALT 与雷达共用：船心（或玩家）Y 减海平面。 */
    public static double altitudeM(double y, int seaLevel) {
        return y - seaLevel;
    }

    /** 距离倍数。NaN / 非有限 → 1。 */
    public static double mul(double altM) {
        if (!(altM >= ALT_LO)) return 1.0;
        if (altM >= ALT_HI) return MUL_HI;
        if (altM <= ALT_MID) return MUL_LO + (MUL_MID - MUL_LO) * (altM - ALT_LO) / (ALT_MID - ALT_LO);
        return MUL_MID + (MUL_HI - MUL_MID) * (altM - ALT_MID) / (ALT_HI - ALT_MID);
    }

    /** 雷达-目标一对：取两边曲线较大者。 */
    public static double pairMul(double observerAltM, double targetAltM) {
        return Math.max(mul(observerAltM), mul(targetAltM));
    }

    /** 雷达方程 R⁴：距离 ×m 等价于 SNR ×m⁴。 */
    public static double snrMul(double rangeMul) {
        double m = rangeMul > 1.0 ? rangeMul : 1.0;
        double m2 = m * m;
        return m2 * m2;
    }

    /** 与 AirTargetRule.clear 同式：船底 − 地面/海面 &gt; AIR_CLEARANCE。 */
    public static boolean airByHeight(double bottomY, double floorY) {
        return Double.isFinite(bottomY) && Double.isFinite(floorY) && bottomY - floorY > AIR_CLEARANCE;
    }

    /**
     * 内核用：这一目标的 SNR 倍数。不分配对象。
     *
     * @param observerAltM 机载观测者 HUD 高度；NaN = 非机载雷达 → 1
     * @param tgtY         目标船心 Y（内核外推后）
     * @param tgtDy        目标包围盒高（全高）
     * @param seaLevel     查询海平面
     * @param ground       目标脚下快照地面高；Integer.MIN_VALUE = 未知（按海面，与图集一致）
     */
    public static double kernelSnrMul(double observerAltM, double tgtY, double tgtDy, int seaLevel, int ground) {
        if (Double.isNaN(observerAltM)) return 1.0;
        double floor = seaLevel;
        if (ground != Integer.MIN_VALUE && ground + 1.0 > floor) floor = ground + 1.0;
        double bottom = tgtY - Math.max(0.0, tgtDy) * 0.5;
        if (!airByHeight(bottom, floor)) return 1.0;
        return snrMul(pairMul(observerAltM, altitudeM(tgtY, seaLevel)));
    }

    /** 非内核（距离模型）用：基距 × 倍数，再封顶。cap ≤ 0 不封。 */
    public static double boostRange(double baseRange, double rangeMul, double cap) {
        double r = baseRange * (rangeMul > 1.0 ? rangeMul : 1.0);
        return cap > 0.0 && r > cap ? Math.max(baseRange, cap) : r;
    }
}
