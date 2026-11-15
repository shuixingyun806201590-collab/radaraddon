package com.yourname.radaraddon.vehicle.wheel;

/**
 * GT-1 R3 巨型部件放置的纯算术（顶层类、不碰 Minecraft 类：{@link GiantParts#partPos} / {@link GiantPlacement} 用它，离线测试
 * test_track_giant 直接调）。坐标都是整数格，朝向 = 水平单位步 (fx, fz)；横向 = 朝向的顺时针那侧 (−fz, fx)（同 {@link GiantParts#lateral}）。
 */
public final class GiantSnap {
	/** 不接着摆时点的那格在宽度方向是第几格（0..3，横向居中）。 */
	public static final int CENTRE_C = 1;

	private GiantSnap() {
	}

	/** 部件第 part 格相对根格的偏移 {dx, dy, dz}：a 沿朝向、b 向上、c 沿横向。 */
	public static int[] offset(GiantKind k, int fx, int fz, int part) {
		int a = k.a(part), b = k.b(part), c = k.c(part);
		return new int[]{fx * a - fz * c, b, fz * a + fx * c};
	}

	/** 沿履带挨着接：新部件 k 接在 k0（根 r、朝向 f）前头（front）或后头时的根格 {x, y, z}（同朝向、横向对齐、高度按 {@link #dy}）。 */
	public static int[] along(GiantKind k0, int fx, int fz, int rx, int ry, int rz, boolean front, GiantKind k) {
		int d = front ? k0.along : -k.along;
		return new int[]{rx + fx * d, ry + dy(k0, k), rz + fz * d};
	}

	/** 上下叠：拿悬挂对负重轮 = 压在它上面、拿负重轮对悬挂 = 塞到它下面；别的组合 null。 */
	public static int[] stack(GiantKind k0, int rx, int ry, int rz, GiantKind k) {
		if (k == GiantKind.SUSP && k0 == GiantKind.ROAD) return new int[]{rx, ry + GiantKind.ROAD.up, rz};
		if (k == GiantKind.ROAD && k0 == GiantKind.SUSP) return new int[]{rx, ry - GiantKind.ROAD.up, rz};
		return null;
	}

	/** 沿履带挨着接时新部件底比旁边那件底高几格（标准摆法：诱导轮 / 主动轮比负重轮高 1 格，悬挂压在负重轮上）。 */
	public static int dy(GiantKind beside, GiantKind k) {
		int base = beside == GiantKind.SUSP ? -GiantKind.ROAD.up : 0;   // 挨着悬挂 = 按它下面那只负重轮
		GiantKind b = beside == GiantKind.SUSP ? GiantKind.ROAD : beside;
		boolean bEnd = b != GiantKind.ROAD, kEnd = k == GiantKind.SPROCKET || k == GiantKind.IDLER;
		if (k == GiantKind.SUSP) return base + (bEnd ? -1 : 0) + GiantKind.ROAD.up;
		if (bEnd == kEnd) return base;
		return base + (kEnd ? 1 : -1);
	}

	/**
	 * 接在前头还是后头：点的是它的前端面 / 后端面就是那头；点侧面 / 顶面 / 底面按点中位置在它沿履带的第几成（{@code frac} 0 = 后端、1 = 前端，
	 * 过半 = 前头）。
	 */
	public static boolean front(boolean faceFront, boolean faceBack, double frac) {
		return faceFront || (!faceBack && frac >= 0.5);
	}

	/**
	 * 点中位置在部件沿履带的第几成：{@code t} = 点中位置沿朝向离根格后边缘多少格（{@code inCell} = 点中位置确实在命中格里）；不在（VS 给的
	 * 世界坐标）就按命中格是第 {@code a} 排的中间。
	 */
	public static double frac(double t, boolean inCell, int a, GiantKind k0) {
		return inCell ? t / k0.along : (a + 0.5) / k0.along;
	}

	/** 不接着摆时的根格：点的那格在宽度方向是第 {@link #CENTRE_C} 格（横向居中）、沿朝向是第 0 排、高度是第 0 层。 */
	public static int[] free(int cx, int cy, int cz, int fx, int fz) {
		return new int[]{cx + fz * CENTRE_C, cy, cz - fx * CENTRE_C};
	}
}
