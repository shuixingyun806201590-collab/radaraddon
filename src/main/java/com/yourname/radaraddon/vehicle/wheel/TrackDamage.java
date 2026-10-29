package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-4 履带损伤（纯 Java，顶层类；离线仿真 / 静态检查同一份）：每格三个部位的耐久 0..{@link #FULL}，一排一个履带状态。
 * <ul>
 *   <li>部位：{@link #BELT} 履带板（本格那一段）、{@link #ROAD} 负重轮、{@link #END} 端轮（车头格 = 诱导轮、车尾格 = 主动轮）；
 *       命中点按侧视图离负重轮 / 端轮圆心的距离分（{@link #part}），其余都算履带板；</li>
 *   <li>只吃三种（用户 10-29）：大炮穿甲 {@link #BIG_AP}、机炮穿甲 {@link #AUTO_AP}、破甲射流 {@link #HEAT}；爆炸、破片、机枪弹不在这里；</li>
 *   <li>侧裙：从外侧面打进来时破甲射流 / 机炮弹先过侧裙（{@link #damage}）；大炮穿甲不挡；</li>
 *   <li>后果（{@link #flags}）：履带板耗尽 → 这一排断带（{@link #BROKEN}，还挂在轮上），TR-5 起车一动就边开边铺到地上
 *       （{@link TrackUnwind}），全部铺完 = 甩掉（{@link #OFF}，地上留一条）；断 / 甩掉 = 这一排不驱动、不刹车，开始铺以后 / 甩掉后接地是
 *       光负重轮（铺链期间压在自己铺下的链条上）；负重轮耗尽 = 那格不承重；
 *       主动轮耗尽 = 这一排不驱动、不刹车；诱导轮耗尽 = 履带松，再开 {@link #SLACK_THROW} m 甩掉。</li>
 * </ul>
 */
public final class TrackDamage {
	public static final double FULL = 100.0;
	public static final int BELT = 0, ROAD = 1, END = 2;
	public static final int BIG_AP = 0, AUTO_AP = 1, HEAT = 2;
	/** 一排的履带状态：完好 / 断了还挂着 / 甩掉了。 */
	public static final int OK = 0, BROKEN = 1, OFF = 2;
	/** TR-4：断带后车再沿车头动这么多 m 就整条甩掉（TR-5 起改为边开边铺、铺完甩掉，{@link TrackUnwind}；常量留着不改语义）。 */
	public static final double THROW_AFTER = 1.5;
	/** 诱导轮坏了以后再开这么多 m 脱带。 */
	public static final double SLACK_THROW = 4.0;
	/** 每发伤害：大炮穿甲 / 破甲射流一发打断（> FULL），机炮穿甲 4 发、高速穿甲（APDS / 脱壳）3 发。 */
	public static final double DMG_BIG = 120.0, DMG_HEAT = 120.0, DMG_AUTO = 25.0, DMG_AUTO_FAST = 35.0;
	/** 侧裙挡掉的比例：破甲射流 60%、机炮弹 40%（大炮穿甲不挡）。 */
	public static final double SKIRT_HEAT = 0.6, SKIRT_AUTO = 0.4;

	private TrackDamage() {}

	/**
	 * 这一发打掉多少耐久。
	 *
	 * @param round  {@link #BIG_AP} / {@link #AUTO_AP} / {@link #HEAT}
	 * @param fast   机炮的高速穿甲（APDS / 脱壳）
	 * @param skirt  从装着侧裙的外侧面打进来
	 */
	public static double damage(int round, boolean fast, boolean skirt) {
		if (round == BIG_AP) return DMG_BIG;
		if (round == HEAT) return DMG_HEAT * (skirt ? 1.0 - SKIRT_HEAT : 1.0);
		if (round == AUTO_AP) return (fast ? DMG_AUTO_FAST : DMG_AUTO) * (skirt ? 1.0 - SKIRT_AUTO : 1.0);
		return 0.0;
	}

	/**
	 * 命中部位（侧视图，本格模型空间 px）：{@code s} = 沿车头离格中心（正 = 车头方向），{@code y} = 离方块底面。
	 * 端格先看端轮（诱导轮 / 主动轮圆），再看负重轮圆（静载轮心），其余 = 履带板。
	 *
	 * @param type {@link TrackPose#MID} / FRONT_END / REAR_END / SINGLE
	 * @param dy   端轮上下偏移 px（扳手）
	 * @param dz   端轮向排外偏移 px
	 */
	public static int part(WheelKind kind, int type, int dy, int dz, double s, double y) {
		boolean end = type == TrackPose.FRONT_END || type == TrackPose.REAR_END || type == TrackPose.SINGLE;
		if (end) {
			boolean front = type == TrackPose.FRONT_END;
			double es = type == TrackPose.SINGLE ? 0.0 : front ? dz : -dz;
			double ey = type == TrackPose.SINGLE ? TrackPose.singleCentre(kind, 0.0) : (front ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + dy;
			double er = TrackPose.endWheelR(kind, front);
			if (Math.hypot(s - es, y - ey) <= er) return END;
		}
		boolean road = type == TrackPose.MID || end && type != TrackPose.SINGLE
				&& TrackPose.endRoad(kind, type == TrackPose.FRONT_END, dy, dz);
		if (road && Math.hypot(s, y - TrackPose.HUB_Y) <= TrackPose.roadRadius(kind) * 16.0) return ROAD;
		return BELT;
	}

	/**
	 * 本格交给物理的损伤标志（{@link WheelCommand#track}）。
	 *
	 * @param rowState     这一排的履带状态 {@link #OK} / {@link #BROKEN} / {@link #OFF}
	 * @param sprocketDead 这一排的主动轮坏了
	 * @param road         本格负重轮耐久
	 */
	public static int flags(int rowState, boolean sprocketDead, double road) {
		return flags(rowState, sprocketDead, road, false);
	}

	/** 同上；{@code laying} = TR-5 断带正在往地上铺（{@link TrackUnwind#LAYING}）：这一排已经是光负重轮压在自己铺下的链条上。 */
	public static int flags(int rowState, boolean sprocketDead, double road, boolean laying) {
		int f = 0;
		if (rowState != OK || sprocketDead) f |= WheelCommand.TRACK_NO_DRIVE;
		if (rowState == OFF || rowState == BROKEN && laying) f |= WheelCommand.TRACK_BARE;
		if (!(road > 0)) f |= WheelCommand.TRACK_LOST;
		return f;
	}

	/**
	 * 穿甲弹（{@code key} = 弹丸类名 + 注册名，小写）：类名 / 注册名带 AP 标记（ap_ 实心 / 被帽 / 脱壳 / 半穿甲 / 穿甲榴弹的撞击那一下）或实心弹；
	 * 高爆 / 榴霰 / 霰弹 / 流体 / 烟幕 / 照明 / 机枪 / 防空 / 迫击炮 / 子母 / 燃烧弹不算。
	 */
	public static boolean armourPiercing(String k) {
		boolean ap = k.contains("ap_") || k.contains("apshot") || k.contains("apshell") || k.contains("apbc") || k.contains("apds")
				|| k.contains("apfsds") || k.contains("aphe") || k.contains("sap_") || k.contains("sabot") || k.contains("solid")
				|| k.contains("armorpiercing") || k.contains("armor_piercing") || k.contains("apautocannon") || k.contains("navalap")
				|| k.endsWith(":shot");
		if (!ap) return false;
		return !(k.contains("machine_gun") || k.contains("machinegun") || k.contains("bullet") || k.contains("flak"));
	}

	/**
	 * TR-6 H R1 端轮被打飞（耐久打到 0 那一发）同一发断这一排履带（用户 10-29「…同时时肯定会断履」）：车头格 / 车尾格、这一排还完好 → true；
	 * 断口在被打飞那只端轮的弧上（{@link #breakOnWheel}），走 TR-5 断带链条（不再是诱导轮坏"开 {@link #SLACK_THROW} m 甩带"）。
	 * 单独一格（整圈只绕主动轮）→ false：整圈跟着掉（排尾格直接甩带）；已经断了 / 甩掉的排不再断。
	 */
	public static boolean knockoffBreaksBelt(int type, int rowState) {
		return (type == TrackPose.FRONT_END || type == TrackPose.REAR_END) && rowState == OK;
	}

	/**
	 * TR-6 H R1 断口：端轮（圆心 (cz, cy)、履带中心线半径 ρ，px）弧上离命中点 (hz, hy) 最近的那一点 {z, y}（命中点正在圆心上 → 圆顶）。
	 * 坐标随调用方（本格模型 / 排环带坐标都行：只要同一套）。
	 */
	public static double[] breakOnWheel(double cz, double cy, double rho, double hz, double hy) {
		double dz = hz - cz, dy = hy - cy, l = Math.sqrt(dz * dz + dy * dy);
		if (!(l > 1e-9)) return new double[]{cz, cy + rho};
		return new double[]{cz + rho * dz / l, cy + rho * dy / l};
	}

	/** TR-5 光负重轮接地外形每个圆的最大压缩（与 {@link #bareShoe} 对应，同 {@link TrackPose#shoeCaps}）。 */
	public static double[] bareShoeCaps(WheelKind kind, int type, int dy, int dz, boolean skirt) {
		if (type == TrackPose.SINGLE) return null;
		double sc = kind.sag * kind.travel;
		boolean road = type == TrackPose.MID || TrackPose.endRoad(kind, type == TrackPose.FRONT_END, dy, dz);
		return new double[]{sc + (road ? TrackPose.suspMax(kind) : TrackPose.endCapPx(kind, dy, skirt)) / 16.0};
	}

	/** 光负重轮接地外形（履带甩掉以后）：负重轮圆本身（比履带外表面小一个板厚）；没有负重轮的端格 = 端轮圆。null = 照原式圆轮。 */
	public static double[] bareShoe(WheelKind kind, int type, int dy, int dz) {
		if (type == TrackPose.SINGLE) return null;
		boolean front = type == TrackPose.FRONT_END;
		double rr = TrackPose.roadRadius(kind);
		if (type == TrackPose.MID || TrackPose.endRoad(kind, front, dy, dz)) return new double[]{0.0, 0.0, rr};
		double ey = ((front ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + dy - TrackPose.HUB_Y) / 16.0;
		double es = (front ? dz : -dz) / 16.0;
		return new double[]{es, ey, TrackPose.endWheelR(kind, front) / 16.0};
	}
}
