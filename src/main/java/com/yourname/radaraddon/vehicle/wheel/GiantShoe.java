package com.yourname.radaraddon.vehicle.wheel;

/**
 * GT-1 R2 巨型负重轮的物理接地外形 / 越障高度（顶层纯类：{@link GiantRoadBlockEntity} 按主块的摆法 / 损伤算，离线仿真 test_track_giant_sim
 * 用同一份）。用户 11-14「爬坡能力很差」「履带还能穿模，完全没有碰撞」：原来每只负重轮只是一个半径 1 格的圆，诱导轮 / 主动轮不进物理。
 * 照普通履带（TrackPose.shoe）：最前那只负重轮的接地外形连上诱导轮圆、最后那只连上主动轮圆（中间按圆心 / 半径线性插值 = 履带前后斜段），
 * 中间的负重轮是 ±0.5 m 两个圆的平段；端轮圆只能压到静载（再压是硬顶：车身被抬上去 / 墙变成碾压候选）。越障高度按端轮离地。
 */
public final class GiantShoe {
	/** 端轮离负重轮中心最远多少 m 还连进外形（再远的摆法不连：地形条带太长）。 */
	public static final double SHOE_REACH_MAX = 6.0;
	/** 中间负重轮平段半长 m。 */
	public static final double SHOE_FLAT = 0.5;
	/** 越障高度上限（格）：端轮中心离地 × {@link TrackPose#CLIMB_GAIN}。 */
	public static final double CLIMB_MAX = 2.5;

	/** 接地外形 {s, y, r} × n（m，相对本轮中心；s 正 = 车头 = 诱导轮那头），null = 圆轮。 */
	public final double[] shoe;
	/** 每个圆最多压缩多少 m（与 {@link #shoe} 一一对应）。 */
	public final double[] caps;
	/** 地形条带沿车头两头至少采多远（m）。 */
	public final double reach;
	/** 越障高度（格）：前进看诱导轮、倒车看主动轮。 */
	public final double climbFwd, climbBack;

	private GiantShoe(double[] shoe, double[] caps, double reach, double climbFwd, double climbBack) {
		this.shoe = shoe;
		this.caps = caps;
		this.reach = reach;
		this.climbFwd = climbFwd;
		this.climbBack = climbBack;
	}

	/**
	 * GT-1 R3 负重轮被打坏：减震只能压到静载（{@code caps} = 静载压缩），再压是硬顶——静载时圆底（轮心在部件底上 1 格、半径 1 格）正好是
	 * 部件方块底，等于"方块底贴地托着"；±{@link #SHOE_FLAT} 两个圆 + 中间一个 = 整段平底。R3 起负重轮格不进 VS 碰撞，原来"打坏 = 不接地"时
	 * 一侧 / 一头大片打坏会让车身在那边一直沉到悬挂碰地（离线：左侧 5 只全坏沉 1.96 m、歪 14.6°）。
	 * 不用"纯硬底"（caps 全 0、弹簧不出力）：一侧全坏时半辆车全压在硬接触上，硬接触每步按穿深往回推，车身 3 Hz 上下弹 8 cm 停不下来
	 * （离线复现）；硬接触只当兜底，主要还是弹簧 + 阻尼托。
	 */
	public static GiantShoe skid(WheelKind k) {
		double r = k.radius, cap = k.sag * k.travel;
		double[] shoe = {-SHOE_FLAT, 0.0, r, 0.0, 0.0, r, SHOE_FLAT, 0.0, r};
		return new GiantShoe(shoe, new double[]{cap, cap, cap}, SHOE_FLAT + r, WheelTuning.STEP_ASSIST_MAX, WheelTuning.STEP_ASSIST_MAX);
	}

	/** 圆轮（甩掉履带 / 没成形 / 不在摆法里）。 */
	public static GiantShoe round(WheelKind k) {
		return new GiantShoe(null, null, k.radius, WheelTuning.STEP_ASSIST_MAX, WheelTuning.STEP_ASSIST_MAX);
	}

	/**
	 * @param kinds / along / y 摆法里每件部件的种类、沿履带格号（车头 = 小）、底高（格；同 {@link GiantLayout} 同名数组）
	 * @param gone  第 i 件端轮打掉了（那头不连、越障不算它）
	 * @param me    本负重轮在摆法里的下标（&lt; 0 = 圆轮）
	 */
	public static GiantShoe of(GiantKind[] kinds, int[] along, int[] y, boolean[] gone, int me, WheelKind k) {
		if (me < 0 || kinds[me] != GiantKind.ROAD) return round(k);
		int n = kinds.length;
		boolean first = true, last = true;
		for (int i = 0; i < n; i++) {
			if (kinds[i] != GiantKind.ROAD || i == me) continue;
			if (along[i] < along[me]) first = false;
			if (along[i] > along[me]) last = false;
		}
		double cz = (along[me] + GiantKind.ROAD.along / 2.0) * 16.0, cy = (y[me] + GiantKind.ROAD.up / 2.0) * 16.0;
		double sc = k.sag * k.travel, r = k.radius;
		double[] idler = null, spr = null;   // {s, y, r} m，相对本轮中心；s 正 = 车头（朝诱导轮 = 画面 −z）
		for (int i = 0; i < n; i++) {
			GiantKind ki = kinds[i];
			if ((ki != GiantKind.IDLER && ki != GiantKind.SPROCKET) || gone[i]) continue;
			double ez = (along[i] + ki.along / 2.0) * 16.0, ey = (y[i] + ki.up / 2.0) * 16.0;
			double[] c = {(cz - ez) / 16.0, (ey - cy) / 16.0, (ki.beltR() + GiantGeom.T / 2.0) / 16.0};
			if (Math.abs(c[0]) + c[2] > SHOE_REACH_MAX) continue;
			if (ki == GiantKind.IDLER) idler = c;
			else spr = c;
		}
		java.util.List<double[]> cs = new java.util.ArrayList<>();   // {s, y, r, cap}
		if (last && spr != null) cs.add(new double[]{spr[0], spr[1], spr[2], sc});
		if (first || last) {
			if (!last || spr == null) cs.add(new double[]{-SHOE_FLAT, 0.0, r, k.travel});
			cs.add(new double[]{0.0, 0.0, r, k.travel});
			if (!first || idler == null) cs.add(new double[]{SHOE_FLAT, 0.0, r, k.travel});
		} else {
			cs.add(new double[]{-SHOE_FLAT, 0.0, r, k.travel});
			cs.add(new double[]{SHOE_FLAT, 0.0, r, k.travel});
		}
		if (first && idler != null) cs.add(new double[]{idler[0], idler[1], idler[2], sc});
		double[] shoe = new double[cs.size() * 3], caps = new double[cs.size()];
		double reach = k.radius;
		for (int j = 0; j < cs.size(); j++) {
			double[] c = cs.get(j);
			shoe[3 * j] = c[0];
			shoe[3 * j + 1] = c[1];
			shoe[3 * j + 2] = c[2];
			caps[j] = c[3];
			reach = Math.max(reach, Math.abs(c[0]) + c[2]);
		}
		// 越障高度：整条都按诱导轮（前进）/ 主动轮（倒车）中心离负重轮底多高（同 TrackPose.climbBlocks）
		double climbFwd = WheelTuning.STEP_ASSIST_MAX, climbBack = WheelTuning.STEP_ASSIST_MAX;
		double bottom = cy - r * 16.0;
		for (int i = 0; i < n; i++) {
			GiantKind ki = kinds[i];
			if ((ki != GiantKind.IDLER && ki != GiantKind.SPROCKET) || gone[i]) continue;
			double h = ((y[i] + ki.up / 2.0) * 16.0 - bottom) / 16.0;
			double climb = Math.max(WheelTuning.STEP_ASSIST_MAX, Math.min(CLIMB_MAX, TrackPose.CLIMB_GAIN * h));
			if (ki == GiantKind.IDLER) climbFwd = climb;
			else climbBack = climb;
		}
		return new GiantShoe(shoe, caps, reach, climbFwd, climbBack);
	}
}
