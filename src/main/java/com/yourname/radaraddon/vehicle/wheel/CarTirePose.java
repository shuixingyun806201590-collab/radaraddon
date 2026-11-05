package com.yourname.radaraddon.vehicle.wheel;

/**
 * CT-1 汽车轮胎的画面姿态（纯 Java，顶层类，不可变）：与 {@code art/car_tire/geometry.py} 的 {@code pose()} 同式
 * （{@code tools/ai/test_car_tire_assets.py} 逐值核对）。模型空间：原点 = 方块底面中心，车头 −Z，外侧 +X（左侧轮胎由渲染器绕 Y 转 180°）。
 * <ul>
 *   <li>{@code carrierPosY}：轮毂托架（连摆臂、立柱、轮子）上下位移 px = (压缩 − 静载压缩) × 16，夹在外侧滑槽 ±{@link #SLOT_PX} 内；</li>
 *   <li>{@code springUpScaleY} / {@code springLowScaleY}：托架上 / 下方弹簧按长度缩放（骨骼铰点在滑槽顶 / 底）；</li>
 *   <li>{@code steerRotY} = −转角（右正）；{@code wheelRotX}：右侧 −滚转、左侧 +滚转（前滚为正）；</li>
 *   <li>TU-1 {@code dropPx}：数值框"高度"下移 px（= 物理 extension × 16）：托架 + 上下弹簧（连轮子）整体往下平移，机壳不动、
 *       中间不画连接件（用户 10-31：悬挂和轮子的模型在下面即可）。托架 posY = {@code carrierPosY − dropPx}，弹簧 posY = −{@code dropPx}。</li>
 * </ul>
 */
public final class CarTirePose {
	/** 外侧滑槽：y 2..14 px（上下各 2 px 机壳板），托架高 4 px，静载居中 → 上下各能动 4 px。 */
	public static final double SLOT_BOTTOM = 2.0, SLOT_TOP = 14.0, CARRIER_H = 4.0;
	public static final double SLOT_PX = (SLOT_TOP - SLOT_BOTTOM - CARRIER_H) / 2.0;
	public static final double HUB_Y = 8.0;

	public final double carrierPosY, springUpScaleY, springLowScaleY, steerRotY, wheelRotX, dropPx;

	private CarTirePose(double carrierPosY, double springUpScaleY, double springLowScaleY, double steerRotY, double wheelRotX, double dropPx) {
		this.carrierPosY = carrierPosY;
		this.springUpScaleY = springUpScaleY;
		this.springLowScaleY = springLowScaleY;
		this.steerRotY = steerRotY;
		this.wheelRotX = wheelRotX;
		this.dropPx = dropPx;
	}

	/**
	 * @param compression 减震压缩 m（物理同口径）
	 * @param steer       转角 rad（右正）
	 * @param spin        滚转角 rad（前滚为正）
	 * @param right       轮胎在车的右侧（模型不转）；左侧 = 模型绕 Y 转 180°
	 */
	public static CarTirePose of(WheelKind kind, double compression, double steer, double spin, boolean right) {
		return of(kind, compression, steer, spin, right, 0.0);
	}

	/** @param dropPx TU-1 下移 px（非有限 / 负 = 0）。 */
	public static CarTirePose of(WheelKind kind, double compression, double steer, double spin, boolean right, double dropPx) {
		double c = Double.isFinite(compression) ? compression : kind.sag * kind.travel;
		double off = hubOffsetPx(kind, c);
		double up = (SLOT_PX - off) / SLOT_PX, low = (SLOT_PX + off) / SLOT_PX;
		double s = Double.isFinite(steer) ? steer : 0.0;
		double w = Double.isFinite(spin) ? spin : 0.0;
		double d = Double.isFinite(dropPx) ? Math.max(0.0, dropPx) : 0.0;
		return new CarTirePose(off, up, low, -s, right ? -w : w, d);
	}

	/** 托架（轮心）相对静载的上移 px，夹在滑槽内。 */
	public static double hubOffsetPx(WheelKind kind, double compression) {
		double off = (compression - kind.sag * kind.travel) * 16.0;
		return WheelTuning.clamp(off, -SLOT_PX, SLOT_PX);
	}
}
