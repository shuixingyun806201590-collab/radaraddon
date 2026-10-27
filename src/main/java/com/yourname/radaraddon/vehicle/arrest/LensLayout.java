package com.yourname.radaraddon.vehicle.arrest;

/**
 * 菲涅尔透镜多方块布局（纯 Java，顶层类）：方块（放置 / 拆除 / 形状）、渲染器（灯位）、art/arrest/build.py（模型）同一份，
 * tools/ai/test_arrest_assets.py 逐项核对。参照 IFLOLS：中间底座 + 两格高的透镜灯箱（竖排光格），光心高度两侧各伸出一条
 * 三格长的绿色基准灯臂，灯箱两侧上方是红色复飞灯竖排。宽 7 格、高 3 格、深 1 格。
 * <p>
 * 坐标：部件格 {右, 上} 相对根格（中间底下那格 = 玩家点的位置）；"右" = 迎面看透镜（飞行员视角）的右手。
 * 灯位用结构像素：x 向右（0 = 根格中线）、y 向上（0 = 根格底面）、z = 灯面离方块正面多深（px）。
 */
public final class LensLayout {
	private LensLayout() {}

	/** 部件格 {右, 上}；下标 = 方块状态 {@code part}（0 = 根格，带方块实体）。 */
	public static final int[][] CELLS = {{0, 0}, {0, 1}, {0, 2}, {-1, 1}, {1, 1}, {-1, 2}, {1, 2}, {-2, 1}, {2, 1}, {-3, 1}, {3, 1}};
	public static final int PARTS = CELLS.length;
	/**
	 * 各部件格的选择 / 碰撞框（模型朝北、格本地 px：x0, y0, z0, x1, y1, z1）= art/arrest/build.py 该格模型包围盒。
	 * 方块按朝向旋转使用。
	 */
	public static final double[][] SHAPES = {
			{1, 0, 1, 15, 16, 14}, {0, 0, 1, 16, 16, 14}, {0, 0, 0, 16, 15, 14}, {0, 4, 3, 16, 15, 10}, {0, 4, 3, 16, 15, 10},
			{0, 0, 2, 5, 14, 11}, {11, 0, 2, 16, 14, 11}, {0, 4, 3, 16, 15, 10}, {0, 4, 3, 16, 15, 10}, {0, 4, 3, 13, 15, 10},
			{3, 4, 3, 16, 15, 10}};

	/** 光球竖排：{@link ArrestTuning#LENS_CELLS} 格，横 ±CELL_HALF_W，竖从 CELL_Y0 起每格 CELL_H；灯面 z。 */
	public static final double CELL_HALF_W = 5.0, CELL_Y0 = 14.0, CELL_H = 3.0, LENS_FACE_Z = 1.0;
	/** 基准灯：光心高 DATUM_Y（= 正中格中心），两侧各一排，灯中心 |x| = DATUM_X，方灯半边长 DATUM_HALF；灯面 z。 */
	public static final double DATUM_Y = 27.5, DATUM_HALF = 2.5, ARM_FACE_Z = 3.0;
	public static final double[] DATUM_X = {16, 24, 32, 40, 48};
	/** 复飞灯：灯箱两侧各一竖排，中心 |x| = WAVE_X、y = WAVE_Y，方灯半边长 WAVE_HALF；灯面 z。 */
	public static final double WAVE_X = 10.0, WAVE_HALF = 1.75, WAVE_FACE_Z = 2.0;
	public static final double[] WAVE_Y = {35, 39, 43};

	public static int right(int part) { return CELLS[clampPart(part)][0]; }
	public static int up(int part) { return CELLS[clampPart(part)][1]; }

	/** {右, 上} 对应的部件下标；不是部件格返回 −1。 */
	public static int indexOf(int right, int up) {
		for (int i = 0; i < PARTS; i++) if (CELLS[i][0] == right && CELLS[i][1] == up) return i;
		return -1;
	}

	/** 左右镜像后的部件下标（布局左右对称）。 */
	public static int mirrored(int part) {
		int i = indexOf(-right(part), up(part));
		return i < 0 ? part : i;
	}

	private static int clampPart(int part) { return part < 0 ? 0 : (part >= PARTS ? PARTS - 1 : part); }
}
