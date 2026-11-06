package com.yourname.radaraddon.cannon.lance;

/** 一帧光矛可动件姿态（LANCE-2，{@link LanceAnimMath} 产出）。顶层类，纯 Java。 */
public final class LanceAnimPose {
    /** 调焦拨杆绕 X 轴角度（度，负 = 美术 charge 方向）。 */
    public double leverDeg;
    /** 内镜沿炮口方向（模型 -Z）前移量（格）。 */
    public double lensForward;
    /** 镜片上下矩形充能条缩放（美术 charge 骨骼；≤0.001 视为不画）。 */
    public double chargeScale = 0.001;
    /** 充能条 emissive 强度 0..1。 */
    public double emissive;
    /** 镜片发光 0..1（充能/出束）。 */
    public double lensGlow;
    /** 冷却风扇绕 Z 轴角度（度）。 */
    public double fanDeg;
    /** 热态叠层：warm/hot 图集透明度、红热全亮比例。 */
    public double warmAlpha;
    public double hotAlpha;
    public double hotLight;
    /** 镜片/充能条着色（0xRRGGBB，客户端按阶段填；充能时红）。 */
    public int tint = 0xFFFFFF;

    public boolean chargeVisible() {
        return chargeScale > 0.002;
    }
}
