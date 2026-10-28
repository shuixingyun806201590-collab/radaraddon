package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-1 履带一格的画面姿态（R1 仿 M1 艾布拉姆斯；纯 Java，顶层类）：与 {@code art/track/geometry.py} 的 {@code pose()} 同式
 * （{@code tools/ai/test_track_assets.py} 逐值核对）。模型空间：原点 = 方块底面中心，车头 −Z，外侧 +X（左侧由渲染器绕 Y 转 180°，这里 z 取反）。
 * <ul>
 *   <li>格的种类按车头方向（与左右无关）：中间格 = 双负重轮 + 下 / 上段履带板；车头格 = 抬高的诱导轮；车尾格 = 抬高的带齿主动轮；
 *       单独一格 = 主动轮外包一整圈；</li>
 *   <li>{@code road}：posY = 减震（夹在画面范围），rotX 按地速 / 负重轮半径；{@code idler} / {@code sprocket}：静止位离本格 ±16 px，
 *       posZ 放回本格，rotX 按地速 / 诱导轮内圈 / 主动轮节圆；</li>
 *   <li>{@code link0..}：履带板池，每块按本格的履带路径放到弧长位置（posY / posZ 相对静止位 + rotX = 切线角）。下段相位
 *       {@code p = (2 + 行驶距离 px) mod 4} 在每个格界连续；端格从下段格界起按路径排（车头格倒着排到上段入口），上段离格界 4 px 内的不画
 *       （隔壁中间格上段的位置，藏在侧裙后面）。</li>
 * </ul>
 */
public final class TrackPose {
	public static final int MID = 0, FRONT_END = 1, REAR_END = 2, SINGLE = 3;
	public static final double HUB_Y = 2.0, LINK_PITCH = 4.0, P0 = 2.0, REST_Z = 16.0, TOP_HIDE = 4.0, FENDER_Y = 15.0;

	public final int type;
	public final double roadPosY, roadRotX, idlerRotX, sprocketPosY, sprocketRotX;
	/** 前 {@link #links} 块显示；posY / posZ 相对各自静止位，rotX 绝对角。 */
	public final double[] linkPosY, linkPosZ, linkRotX;
	public final int links;

	private TrackPose(int type, double roadPosY, double roadRotX, double idlerRotX, double sprocketPosY, double sprocketRotX,
			double[] linkPosY, double[] linkPosZ, double[] linkRotX, int links) {
		this.type = type;
		this.roadPosY = roadPosY;
		this.roadRotX = roadRotX;
		this.idlerRotX = idlerRotX;
		this.sprocketPosY = sprocketPosY;
		this.sprocketRotX = sprocketRotX;
		this.linkPosY = linkPosY;
		this.linkPosZ = linkPosZ;
		this.linkRotX = linkRotX;
		this.links = links;
	}

	private static boolean heavy(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY;
	}

	/** 履带板厚 px：轻 2 / 重 3（负重轮半径 = 接地半径 − 板厚）。 */
	public static double beltPx(WheelKind kind) {
		return heavy(kind) ? 3.0 : 2.0;
	}

	/** 负重轮半径 m。 */
	public static double roadRadius(WheelKind kind) {
		return kind.radius - beltPx(kind) / 16.0;
	}

	/** 上段履带中心线高 px。 */
	public static double topY(WheelKind kind) {
		return heavy(kind) ? 12.7 : 11.0;
	}

	/** 诱导轮处履带中心线半径 px。 */
	public static double idlerRho(WheelKind kind) {
		return heavy(kind) ? 8.5 : 6.0;
	}

	/** 主动轮齿数（一圈正好这么多块履带板）。 */
	public static int teeth(WheelKind kind) {
		return heavy(kind) ? 14 : 10;
	}

	/** 主动轮节圆（履带中心线）半径 px = 齿数 × 节距 / 2π = {@link WheelKind#driveRadius} × 16。 */
	public static double sprocketRho(WheelKind kind) {
		return teeth(kind) * LINK_PITCH / (2.0 * Math.PI);
	}

	/** 安装板外侧面 x px：轻 −4、重 −6。 */
	public static double plateFace(WheelKind kind) {
		return heavy(kind) ? -6.0 : -4.0;
	}

	/** Create 半截轴只画到安装板里 1 px：沿轴向缩放比 = (板外侧面 − 1 + 8) / 8。 */
	public static double shaftScale(WheelKind kind) {
		return (plateFace(kind) - 1.0 + 8.0) / 8.0;
	}

	/** 履带板骨骼数（每格最多要的块数）。 */
	public static int linkPool(WheelKind kind) {
		return heavy(kind) ? 14 : 11;
	}

	/** 下段履带中心线（静载）px。 */
	public static double bottomY(WheelKind kind) {
		return HUB_Y - kind.radius * 16.0 + beltPx(kind) / 2.0;
	}

	public static double idlerY(WheelKind kind) {
		return topY(kind) - idlerRho(kind);
	}

	public static double sprocketY(WheelKind kind) {
		return topY(kind) - sprocketRho(kind);
	}

	/** 减震画面上限 px：0.75 行程，且负重轮顶不碰上段履带。 */
	public static double suspMax(WheelKind kind) {
		double sc = kind.sag * kind.travel;
		return Math.min((0.75 * kind.travel - sc) * 16.0, topY(kind) - beltPx(kind) / 2.0 - roadRadius(kind) * 16.0 - HUB_Y - 0.05);
	}

	/** 减震 px = (压缩 − 静载压缩) × 16，夹在 −静载 .. {@link #suspMax}。 */
	public static double susp(WheelKind kind, double compression) {
		double sc = kind.sag * kind.travel;
		double c = Double.isFinite(compression) ? compression : sc;
		return Math.max(-sc * 16.0, Math.min(suspMax(kind), (c - sc) * 16.0));
	}

	public static double linkRestY(WheelKind kind, int i) {
		return bottomY(kind);
	}

	/** 第 i 块静止位 z：0..3 在本格（−6, −2, 2, 6），其余向两边排开（10, −10, 14, −14 …）。 */
	public static double linkRestZ(int i) {
		if (i < 4) return -6.0 + 4.0 * i;
		int j = i - 4;
		return (10.0 + 4.0 * (j / 2)) * (j % 2 == 0 ? 1 : -1);
	}

	/** front / back：前 / 后一格是同一条履带（方块状态）。 */
	public static int cellType(boolean front, boolean back) {
		if (front && back) return MID;
		if (back) return FRONT_END;
		if (front) return REAR_END;
		return SINGLE;
	}

	/** 单独一格：圈底贴地（随减震），圈顶不碰挡泥板。 */
	public static double singleCentre(WheelKind kind, double u) {
		double rho = sprocketRho(kind);
		return Math.min(bottomY(kind) + u + rho, FENDER_Y - 0.8 - beltPx(kind) / 2.0 - rho);
	}

	/**
	 * @param compression 减震压缩 m（物理同口径）
	 * @param distance    行驶距离 m（前进为正；整排取排尾那一格的）
	 * @param right       履带在车的右侧（模型不转）；左侧 = 模型绕 Y 转 180°（z 取反）
	 * @param front       前一格是同一条履带
	 * @param back        后一格是同一条履带
	 */
	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back) {
		int type = cellType(front, back);
		double u = susp(kind, compression);
		double d16 = (Double.isFinite(distance) ? distance : 0.0) * 16.0;
		double sign = right ? -1.0 : 1.0, mz = right ? 1.0 : -1.0;
		int pool = linkPool(kind);
		double[] ys = new double[pool], zs = new double[pool], rs = new double[pool];
		int n = placeLinks(kind, type, u, d16, ys, zs, rs);
		double restY = bottomY(kind);
		for (int i = 0; i < n; i++) {
			ys[i] -= restY;
			zs[i] = mz * zs[i] - linkRestZ(i);
			rs[i] *= mz;
		}
		double sprY = type == SINGLE ? singleCentre(kind, u) - sprocketY(kind) : 0.0;
		return new TrackPose(type, u, sign * d16 / (roadRadius(kind) * 16.0), sign * d16 / (idlerRho(kind) - beltPx(kind) / 2.0),
				sprY, sign * d16 / sprocketRho(kind), ys, zs, rs, n);
	}

	/** 右侧坐标的履带板中心 (y, z) 与 rotX，返回块数。 */
	private static int placeLinks(WheelKind kind, int type, double u, double d16, double[] ys, double[] zs, double[] rs) {
		double p = (P0 + d16) % LINK_PITCH;
		if (p < 0) p += LINK_PITCH;
		double yb = bottomY(kind) + u;
		double[] pt = new double[4];
		int n = 0;
		if (type == MID) {
			for (int i = 0; i < 4; i++) n = put(ys, zs, rs, n, yb, -8.0 + p + LINK_PITCH * i, 0.0);
			for (int i = 0; i < 4; i++) n = put(ys, zs, rs, n, topY(kind), 8.0 - p - LINK_PITCH * i, Math.PI);
			return n;
		}
		if (type == SINGLE) {
			double rho = sprocketRho(kind), cy = singleCentre(kind, u);
			for (int m = 0; m < teeth(kind) && n < ys.length; m++) {
				arcPoint(cy, rho, -Math.PI / 2 + (p + LINK_PITCH * m) / rho, pt);
				n = put(ys, zs, rs, n, pt[0], pt[1], angle(pt[2], pt[3]));
			}
			return n;
		}
		boolean frontEnd = type == FRONT_END;
		double[] path = endPath(kind, frontEnd, u);
		double l1 = path[7], l2 = path[8], total = path[7] + path[8] + path[9];
		double s = frontEnd ? total - (LINK_PITCH - p) : p;
		double step = frontEnd ? -LINK_PITCH : LINK_PITCH;
		while ((frontEnd ? s > 0.0 : s < total) && n < ys.length) {
			pathPoint(path, s, pt);
			boolean top = frontEnd ? s < l1 : s >= l1 + l2;
			if (!(top && Math.abs(pt[1]) >= 8.0 - TOP_HIDE)) n = put(ys, zs, rs, n, pt[0], pt[1], angle(pt[2], pt[3]));
			s += step;
		}
		return n;
	}

	private static int put(double[] ys, double[] zs, double[] rs, int n, double y, double z, double r) {
		if (n >= ys.length) return n;
		ys[n] = y;
		zs[n] = z;
		rs[n] = r;
		return n + 1;
	}

	/** 履带板 rotX：本地 +z → 切线、本地 −y（外表面）→ 外法线。 */
	private static double angle(double ty, double tz) {
		return Math.atan2(-ty, tz);
	}

	/** out = (y, z, ty, tz)：圆心 (cy, z 0)，角 th 从 +z 量向 +y，沿角增大方向走。 */
	private static void arcPoint(double cy, double rho, double th, double[] out) {
		out[0] = cy + rho * Math.sin(th);
		out[1] = rho * Math.cos(th);
		out[2] = Math.cos(th);
		out[3] = -Math.sin(th);
	}

	/**
	 * 端格路径 {yt, cy, rho, th0, th1, by, bz, l1, l2, l3}：车头（诱导轮）上段入口 (yt, 8) → −z 到轮顶 → 绕前沿（角 90° 增到 θT）→
	 * 直线到下段出口 B (by, 8)；车尾（主动轮）下段入口 B (by, −8) → 直线到切点 → 绕后沿（θT 增到 90°）→ −z 到上段出口 (yt, −8)。
	 */
	private static double[] endPath(WheelKind kind, boolean frontEnd, double u) {
		double rho = frontEnd ? idlerRho(kind) : sprocketRho(kind);
		double cy = frontEnd ? idlerY(kind) : sprocketY(kind);
		double by = bottomY(kind) + u, bz = frontEnd ? 8.0 : -8.0;
		double dz = bz, dy = by - cy;
		double dist = Math.sqrt(dz * dz + dy * dy);
		double beta = Math.atan2(dy, dz), gam = Math.acos(rho / dist);
		double tan = Math.sqrt(dist * dist - rho * rho);
		if (frontEnd) {
			double th = beta - gam;
			while (th < Math.PI / 2) th += 2.0 * Math.PI;
			return new double[]{topY(kind), cy, rho, Math.PI / 2, th, by, bz, 8.0, rho * (th - Math.PI / 2), tan};
		}
		double th = beta + gam;
		while (th > Math.PI / 2) th -= 2.0 * Math.PI;
		return new double[]{topY(kind), cy, rho, th, Math.PI / 2, by, bz, tan, rho * (Math.PI / 2 - th), 8.0};
	}

	/** 路径弧长 s 处 out = (y, z, ty, tz)。 */
	private static void pathPoint(double[] path, double s, double[] out) {
		double yt = path[0], cy = path[1], rho = path[2], th0 = path[3], th1 = path[4], by = path[5], bz = path[6];
		double l1 = path[7], l2 = path[8], l3 = path[9];
		boolean frontEnd = bz > 0;
		if (frontEnd) {
			if (s < l1) {
				out[0] = yt; out[1] = 8.0 - s; out[2] = 0.0; out[3] = -1.0;
				return;
			}
			if (s < l1 + l2) {
				arcPoint(cy, rho, th0 + (s - l1) / rho, out);
				return;
			}
			arcPoint(cy, rho, th1, out);
			double y0 = out[0], z0 = out[1];
			double ty = (by - y0) / l3, tz = (bz - z0) / l3, f = s - l1 - l2;
			out[0] = y0 + ty * f; out[1] = z0 + tz * f; out[2] = ty; out[3] = tz;
			return;
		}
		if (s < l1) {
			arcPoint(cy, rho, th0, out);
			double ty = (out[0] - by) / l1, tz = (out[1] - bz) / l1;
			out[0] = by + ty * s; out[1] = bz + tz * s; out[2] = ty; out[3] = tz;
			return;
		}
		if (s < l1 + l2) {
			arcPoint(cy, rho, th0 + (s - l1) / rho, out);
			return;
		}
		out[0] = yt; out[1] = -(s - l1 - l2); out[2] = 0.0; out[3] = -1.0;
	}
}
