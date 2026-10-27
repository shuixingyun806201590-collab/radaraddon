package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 尾钩几何（纯 Java，顶层类）：物理线程（判钩、贴甲板、钢索挂点）、客户端渲染（钩臂、钢索 V 字顶点）、art/arrest/build.py 同一套。
 * <p>
 * 钩臂绕铰点转：臂角 θ = 0 收起（贴机腹朝后），θ 增大向下甩；臂方向 = cosθ·朝后 + sinθ·朝下。钩头在臂端：沿臂再伸
 * {@link ArrestTuning#HEAD_EXT}、垂直臂向下（朝下 + 朝前那一侧）{@link ArrestTuning#HEAD_DROP}；钩头最低点 = 钩尖。
 */
public final class TailhookGeom {
	private TailhookGeom() {}

	/** 铰点（船坞坐标）：方块 (bx, by, bz) 底面上 {@link ArrestTuning#PIVOT_Y}（铰座吊在方块顶上）、沿机头方向 fwd 前移 4 px。 */
	public static WheelVec pivot(int bx, int by, int bz, WheelVec fwd) {
		return new WheelVec(bx + 0.5, by + ArrestTuning.PIVOT_Y, bz + 0.5).addScaled(fwd, ArrestTuning.PIVOT_FWD);
	}

	/** 臂方向（单位）。 */
	public static WheelVec armDir(WheelVec aft, WheelVec down, double theta) {
		return aft.mul(Math.cos(theta)).add(down.mul(Math.sin(theta)));
	}

	/** 垂直臂、偏下 / 偏前的方向（单位）。 */
	public static WheelVec perpDir(WheelVec aft, WheelVec down, double theta) {
		return aft.mul(-Math.sin(theta)).add(down.mul(Math.cos(theta)));
	}

	/** 钩尖（钩头最低点）。所有参数在同一坐标系（船坞或甲板本地）。 */
	public static WheelVec tip(WheelVec pivot, WheelVec aft, WheelVec down, double armLen, double theta) {
		return pivot.addScaled(armDir(aft, down, theta), armLen + ArrestTuning.HEAD_EXT)
				.addScaled(perpDir(aft, down, theta), ArrestTuning.HEAD_DROP);
	}

	/**
	 * 钩尖贴着甲板（甲板本地 y = deckY，甲板"上" = +y）时的臂角：参数已换到甲板本地。在 0..90° 里解（超过最大下垂角也解，
	 * 好让钩臂在碰到甲板前就知道甲板"压上来"多快，撞上时按相对角速度回弹）；垂直向下也碰不到返回 +∞；收起都低于甲板返回 0。
	 * 钩尖高度随臂角单调下降（正常姿态），二分 30 次。
	 */
	public static double contactAngle(WheelVec pivotL, WheelVec aftL, WheelVec downL, double armLen, double deckY) {
		double max = Math.PI / 2;
		if (tip(pivotL, aftL, downL, armLen, max).y - deckY >= 0) return Double.POSITIVE_INFINITY;
		if (tip(pivotL, aftL, downL, armLen, 0.0).y - deckY <= 0) return 0.0;
		double lo = 0.0, hi = max;
		for (int i = 0; i < 30; i++) {
			double mid = 0.5 * (lo + hi);
			if (tip(pivotL, aftL, downL, armLen, mid).y - deckY > 0) lo = mid;
			else hi = mid;
		}
		return lo;
	}
}
