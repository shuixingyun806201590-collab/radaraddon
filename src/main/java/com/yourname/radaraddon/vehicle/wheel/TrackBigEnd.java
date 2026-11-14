package com.yourname.radaraddon.vehicle.wheel;

/**
 * BE-1 大诱导轮 / 大主动轮（新方块 {@code track_big_idler} / {@code track_big_sprocket}，纯 Java，顶层类；art/track/bigend.py 同式）。
 * <p>
 * 用户 11-10「做更大的履带主动轮和诱导轮，半径大概 0.75，不用做侧裙，只需要悬挂和轮主体」「单独的端轮方块」「主动轮玩家自定义想放哪放哪」
 * 「物理同重型履带」「其实也不需要内侧的那个板子」：方块放在重型履带排车头格正前方 / 车尾格正后方一格（同朝向同侧），那一头的端轮就换成大轮
 * （角色按方块：车头放大主动轮 = 前驱）。端轮几何按端可换（{@link TrackPose#endRho} 等，code {@link #IDLER} / {@link #SPROCKET}）：
 * 节圆 {@link #TEETH} 齿 × 节距 / 2π ≈ 13.4 px（轮缘 / 齿尖 ≈ 11.8 px ≈ 0.75 格），轮心在大轮方块中心（离端格中心 {@link #DZ} px，再加扳手 dz）、
 * 高 {@link #Y}（+ 扳手 dy）；大轮随端格上下（同小端轮），跟负重轮一起下移（TU-1 / VVSS 自带下移）。
 * <p>
 * 画面骨骼（{@link #NAMES}）：轮子（两种方块各藏一只）+ 不转的轮毂座 + 曲柄（端轮座在轮心下 {@link #MOUNT_DY}，随 dy / dz / 下移一起挪，曲柄只随减震伸缩）
 * + 端轮座。模型前后对称，装在车头格前面 / 车尾格后面只差姿态里 z 往哪边挪。
 */
public final class TrackBigEnd {
	public static final int NONE = 0, IDLER = TrackPose.BIG_IDLER, SPROCKET = TrackPose.BIG_SPROCKET;
	public static final int TEETH = TrackPose.BIG_TEETH;
	public static final double Y = TrackPose.BIG_Y, DZ = TrackPose.BIG_DZ, MOUNT_DY = 6.0;
	public static final String[] NAMES = {"big_sprocket", "big_idler", "big_hub", "big_arm", "big_seat"};
	public static final int SPR = 0, IDL = 1, HUB = 2, ARM = 3, SEAT = 4;

	public final double[] posY = new double[NAMES.length], posZ = new double[NAMES.length], rotX = new double[NAMES.length],
			scaleZ = {1.0, 1.0, 1.0, 1.0, 1.0};
	public final boolean[] hidden = new boolean[NAMES.length];

	private TrackBigEnd() {}

	/** 节圆（履带中心线）半径 px。 */
	public static double rho() {
		return TrackPose.bigRho();
	}

	/** 轮缘 / 齿尖外接圆 px（离履带内表面 0.05；只有重型排能装）。 */
	public static double rimR() {
		return rho() - TrackPose.beltPx(WheelKind.TRACK_HEAVY) / 2.0 - 0.05;
	}

	/**
	 * 大端轮方块的骨骼姿态（bigend.pose 同式）。
	 *
	 * @param code          {@link #IDLER} / {@link #SPROCKET}
	 * @param frontAttached 装在车头格前面（排在本块 +z）；否则装在车尾格后面
	 * @param dy            端格扳手 dy
	 * @param dz            端格扳手 dz（往排外）
	 * @param lift          端格端轮随减震上下 px（{@link TrackPose#endLift}）
	 * @param drop          端格总下移 px（大轮跟负重轮一起下移）
	 * @param distance      行驶距离 m（主动轮按节圆、诱导轮按轮缘滚）
	 */
	public static TrackBigEnd of(int code, boolean frontAttached, boolean right, int dy, int dz, double lift, int drop, double distance) {
		TrackBigEnd b = new TrackBigEnd();
		double mz = right ? 1.0 : -1.0, sign = right ? -1.0 : 1.0;
		double wz = mz * (frontAttached ? -dz : dz), wy = dy + lift - drop, sy = dy - drop;
		boolean spr = code == SPROCKET;
		double rot = sign * (Double.isFinite(distance) ? distance : 0.0) * 16.0 / (spr ? rho() : rimR());
		b.set(SPR, wy, wz, rot, !spr);
		b.set(IDL, wy, wz, rot, spr);
		b.set(HUB, wy, wz, 0.0, false);
		double py = Y - MOUNT_DY + sy, hy = Y + wy;
		b.set(ARM, sy, wz, TrackPose.aimRot(0.0, py, 0.0, hy), false);
		b.scaleZ[ARM] = TrackPose.aimScale(0.0, py, 0.0, hy, MOUNT_DY);
		b.set(SEAT, sy, wz, 0.0, false);
		return b;
	}

	private void set(int i, double y, double z, double rx, boolean hide) {
		posY[i] = y;
		posZ[i] = z;
		rotX[i] = rx;
		hidden[i] = hide;
	}
}
