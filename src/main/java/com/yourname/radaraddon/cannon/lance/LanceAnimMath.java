package com.yourname.radaraddon.cannon.lance;

/**
 * LANCE-2 光矛动画（美术 light_lance.bbmodel 关键帧 → 游戏状态）。纯 Java，客户端渲染器每帧调用，离线测试直接 javac。
 * <ul>
 * <li>charge（美术 1.8 s，按游戏前摇 3.5 s 进度拉伸）：拨杆 0→−35°（绕 X，枢轴 receiver (1.22,0.54,0.91)），
 *     内镜前移 0→0.08 格（README），充能条缩放 0.001→1。</li>
 * <li>fire（0.6 s）：拨杆/内镜保持；充能条 1→1.2（0.15 s）→1（0.45 s）→0.001（0.6 s），之后持续出束不再显示。</li>
 * <li>cool（2.6 s）：拨杆 −35→0、内镜 0.08→0；风扇绕 Z 每 2.6 s 1080°（≈415°/s），冷却期间一直转。</li>
 * <li>热：warm = clamp(2h)，hot = clamp(2h−1)，红热全亮 = hot（散热片随热量连续插值）。</li>
 * </ul>
 */
public final class LanceAnimMath {
    public static final double LEVER_FULL_DEG = -35.0;
    public static final double LENS_FULL = 0.08;
    public static final double FIRE_SECONDS = 0.6;
    public static final double COOL_SECONDS = 2.6;
    public static final double FAN_DEG_PER_SECOND = 1080.0 / COOL_SECONDS;
    public static final double CHARGE_MIN = 0.001;

    /** 美术枢轴（模块本地坐标，格）。 */
    public static final double[] LEVER_PIVOT = {1.22, 0.54, 0.91};
    public static final double[] FAN_PIVOT = {0.5, 0.4, 2.155};
    public static final double[] CHARGE_PIVOT = {0.5, 0.5, 0.33};

    private LanceAnimMath() {}

    /**
     * @param charge01      前摇进度 0..1（包里同步）
     * @param sinceFire     进入出束后的秒数（客户端按收包换阶段计时），未出束可传任意
     * @param sinceStop     停火（进入冷却）后的秒数
     * @param heat          0..1
     */
    public static LanceAnimPose pose(LancePhase phase, double charge01, double sinceFire, double sinceStop, double heat) {
        LanceAnimPose p = new LanceAnimPose();
        double h = clamp01(heat);
        p.warmAlpha = clamp01(2 * h);
        p.hotAlpha = clamp01(2 * h - 1);
        p.hotLight = p.hotAlpha;
        switch (phase) {
            case CHARGING: {
                double c = clamp01(charge01);
                p.leverDeg = LEVER_FULL_DEG * c;
                p.lensForward = LENS_FULL * c;
                p.chargeScale = lerp(CHARGE_MIN, 1.0, c);
                p.emissive = c;
                p.lensGlow = 0.5 * c;
                break;
            }
            case FIRING:
            case OVERLOAD: {
                p.leverDeg = LEVER_FULL_DEG;
                p.lensForward = LENS_FULL;
                p.chargeScale = fireChargeScale(sinceFire);
                p.emissive = p.chargeVisible() ? 1.0 : 0.0;
                p.lensGlow = phase == LancePhase.OVERLOAD ? 0.75 + 0.25 * Math.sin(sinceFire * 18.0) : 0.8;
                break;
            }
            case COOLING: {
                double t = Math.max(0, sinceStop);
                double k = 1.0 - clamp01(t / COOL_SECONDS);
                p.leverDeg = LEVER_FULL_DEG * k;
                p.lensForward = LENS_FULL * k;
                p.fanDeg = (t * FAN_DEG_PER_SECOND) % 360.0;
                p.lensGlow = 0.3 * k;
                break;
            }
            default:
                break;
        }
        return p;
    }

    /** 美术 fire 关键帧：0→1，0.15→1.2，0.45→1，0.6→0.001，之后 0.001。 */
    public static double fireChargeScale(double t) {
        if (t <= 0) return 1.0;
        if (t < 0.15) return lerp(1.0, 1.2, t / 0.15);
        if (t < 0.45) return lerp(1.2, 1.0, (t - 0.15) / 0.30);
        if (t < FIRE_SECONDS) return lerp(1.0, CHARGE_MIN, (t - 0.45) / 0.15);
        return CHARGE_MIN;
    }

    /** blockstate 的 {x,y} 旋转（度），与 install_light_lance_assets.py 的 FACING 表一致；默认模型朝北（-Z）。 */
    public static int[] facingRotation(String facing) {
        switch (facing) {
            case "east": return new int[]{0, 90};
            case "south": return new int[]{0, 180};
            case "west": return new int[]{0, 270};
            case "up": return new int[]{270, 0};
            case "down": return new int[]{90, 0};
            default: return new int[]{0, 0};
        }
    }

    static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    static double clamp01(double v) {
        return Double.isFinite(v) ? Math.max(0.0, Math.min(1.0, v)) : 0.0;
    }
}
