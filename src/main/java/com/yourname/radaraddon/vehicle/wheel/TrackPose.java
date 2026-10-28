package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-1 履带一格的画面姿态（纯 Java，顶层类，不可变）：与 {@code art/track/geometry.py} 的 {@code pose()} 同式
 * （{@code tools/ai/test_track_assets.py} 逐值核对）。模型空间：原点 = 方块底面中心，车头 −Z，外侧 +X（左侧由渲染器绕 Y 转 180°）。
 * <ul>
 *   <li>{@code suspPosY}：负重轮 / 端轮 / 上下履带板整体上下位移 px = (压缩 − 静载压缩) × 16，夹在可视范围
 *       （下垂到 −静载压缩，压到 0.75 行程限位块）；</li>
 *   <li>{@code roadRotX} / {@code endRotX}：负重轮 / 端轮按行驶距离滚转（右侧 −、左侧 +，同汽车轮胎）；</li>
 *   <li>{@code linkBottomZ} / {@code linkTopZ}：上下履带板沿车身移动 px = ±(行驶距离 mod 节距)：贴地一段相对车身向后、上面一段向前；
 *       整排各格用同一个行驶距离（排尾那一格的），所以相邻格的履带板同相、不重叠不留缝。</li>
 * </ul>
 */
public final class TrackPose {
	/** 履带板节距 px（每格 4 块，第 i 块静止时在 z −8 + 4i .. −8 + 4i + LINK_LEN）。 */
	public static final double LINK_PITCH = 4.0, LINK_LEN = 3.0;

	public final double suspPosY, roadRotX, endRotX, linkBottomZ, linkTopZ;

	private TrackPose(double suspPosY, double roadRotX, double endRotX, double linkBottomZ, double linkTopZ) {
		this.suspPosY = suspPosY;
		this.roadRotX = roadRotX;
		this.endRotX = endRotX;
		this.linkBottomZ = linkBottomZ;
		this.linkTopZ = linkTopZ;
	}

	/** 履带板厚 px：轻 2 / 重 3（负重轮半径 = 接地半径 − 板厚）。 */
	public static double beltPx(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY ? 3.0 : 2.0;
	}

	/** 负重轮半径 m。 */
	public static double roadRadius(WheelKind kind) {
		return kind.radius - beltPx(kind) / 16.0;
	}

	/** 端轮中心沿 z 外移 px：重型端轮（半径 12 px）比半格大，整个放到外半边，才不压到相邻格的负重轮；轻型 0。 */
	public static double endOffset(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY ? 4.0 : 0.0;
	}

	/** 端轮中心 z px（{@code endw} 骨骼 posZ）：只有 −Z 端是外端 → −endOffset，只有 +Z 端 → +endOffset，单独一格（两端都是）→ 0。 */
	public static double endZ(WheelKind kind, boolean extNeg, boolean extPos) {
		if (extNeg == extPos) return 0.0;
		return extNeg ? -endOffset(kind) : endOffset(kind);
	}

	/**
	 * 第 i 块履带板的 posZ px：整段移动 {@code shift} 后，中心按格长 16 px 回绕到本格 [−8, 8) 里（4 块 × 节距 4 = 16，回绕后仍等距）。
	 * 每块最多跨出格界半块板长（1.5 px）；刚出界的那块在隔壁格同一位置出现（各格同相），所以接缝连续，相邻格压缩不同时也只差半块板。
	 */
	public static double linkZ(int i, double shift) {
		double rest = -8.0 + LINK_PITCH * i + LINK_LEN / 2.0;
		double z = (rest + shift + 8.0) % 16.0;
		if (z < 0) z += 16.0;
		return z - 8.0 - rest;
	}

	/**
	 * 端格外半边不画履带板（那边是端轮外圈画的履带）：第 i 块（按当前位置的中心，posZ 用 {@link #linkZ}）落在端轮中心外侧
	 * （模型 −Z 外端 extNeg / +Z 外端 extPos）就藏起来；中间格全显示。
	 */
	public static boolean linkVisible(WheelKind kind, int i, double posZ, boolean extNeg, boolean extPos) {
		double zc = -8.0 + LINK_PITCH * i + LINK_LEN / 2.0 + posZ;
		double ze = endZ(kind, extNeg, extPos);
		return !(extNeg && zc < ze) && !(extPos && zc > ze);
	}

	/** 安装板外侧面 x px（内侧板从 −8 到这里；履带宽度从这里 + 1 px 起）：轻 −1、重 −3。 */
	public static double plateFace(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY ? -3.0 : -1.0;
	}

	/** Create 半截轴只画到安装板里 1 px（不从板外侧面伸出来碰负重轮）：沿轴向缩放比 = (板外侧面 − 1 + 8) / 8。 */
	public static double shaftScale(WheelKind kind) {
		return (plateFace(kind) - 1.0 + 8.0) / 8.0;
	}

	/**
	 * @param compression 减震压缩 m（物理同口径）
	 * @param distance    行驶距离 m（前进为正；整排取排尾那一格的）
	 * @param right       履带在车的右侧（模型不转）；左侧 = 模型绕 Y 转 180°
	 */
	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right) {
		double c = Double.isFinite(compression) ? compression : kind.sag * kind.travel;
		double d = Double.isFinite(distance) ? distance : 0.0;
		double sc = kind.sag * kind.travel;
		double off = WheelTuning.clamp((c - sc) * 16.0, -sc * 16.0, (0.75 * kind.travel - sc) * 16.0);
		double sign = right ? -1.0 : 1.0;
		double shift = d * 16.0 % LINK_PITCH;
		if (shift < 0) shift += LINK_PITCH;
		double bottom = right ? shift : -shift;
		return new TrackPose(off, sign * d / roadRadius(kind), sign * d / kind.driveRadius, bottom, -bottom);
	}
}
