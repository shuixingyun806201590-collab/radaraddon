package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-5 地上的一层履带板（纯 Java，顶层类；离线仿真 / 游戏 / 预览同一份）。甩掉的履带（{@link ThrownTrackEntity}）与正在铺的断带
 * （{@link TrackUnwind}）各一层；车轮接地采样取方块与链条较高者（{@link TrackChainProbe}）。
 * <p>
 * 每块：板心世界坐标（履带中心线）、水平走向 (hx, hz)（单位向量）、俯仰 rad（沿走向抬头为正）、标签（链上第几块，邻块不互相垫高用）。
 * 板沿走向长一个节距、宽一个履带板宽；平放时抓地齿尖压在地面上：下表面 = 板心 − ({@link #bottomOff})，上表面 = 板心 + {@link #topOff}
 * （负重轮压在上表面 = 原来的履带接地高度）。
 */
public final class TrackChainLayer {
	/** 抓地齿高 px（画面同 TrackSimProbe.measureDraw 的 0.25 px）。 */
	public static final double GROUSER_PX = 0.25;
	/** 板最陡俯仰 rad（坑边 / 墙面上的板竖着靠墙垂下 / 爬上）。 */
	public static final double MAX_PITCH = 1.45;
	/** 邻块俯仰超过这么多 rad 就不当支承（竖着 / 陡着的邻块只在销处连着，不会垫在下一块底下）。 */
	private static final double NEAR_PITCH = 0.6;

	public final WheelKind kind;
	/** 板半长（沿走向）/ 半宽 m；板心到上表面 / 到齿尖 m。 */
	public final double halfLen, halfWidth, topOff, bottomOff;
	private int n;
	private double[] x = new double[16], y = new double[16], z = new double[16], hx = new double[16], hz = new double[16],
			pitch = new double[16];
	private int[] tag = new int[16];
	private double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, minZ = Double.POSITIVE_INFINITY,
			maxZ = Double.NEGATIVE_INFINITY;

	public TrackChainLayer(WheelKind kind) {
		this.kind = kind;
		this.halfLen = TrackPose.LINK_PITCH / 32.0;
		this.halfWidth = TrackPose.beltWidth(kind) / 2.0;
		this.topOff = TrackPose.beltPx(kind) / 32.0;
		this.bottomOff = (TrackPose.beltPx(kind) / 2.0 + GROUSER_PX) / 16.0;
	}

	/** 平地上整层的高度 m（齿尖到上表面）：光负重轮压上去被顶起这么多。 */
	public static double height(WheelKind kind) {
		return (TrackPose.beltPx(kind) + GROUSER_PX) / 16.0;
	}

	public int count() { return n; }
	public double x(int i) { return x[i]; }
	public double y(int i) { return y[i]; }
	public double z(int i) { return z[i]; }
	public double headX(int i) { return hx[i]; }
	public double headZ(int i) { return hz[i]; }
	public double pitch(int i) { return pitch[i]; }
	public int tag(int i) { return tag[i]; }

	/** 加一块（走向不必归一，退化时取 +x）；返回下标。 */
	public int add(double px, double py, double pz, double headX, double headZ, double pitch, int t) {
		if (n == x.length) {
			int m = 2 * n;
			x = Arrays.copyOf(x, m);
			y = Arrays.copyOf(y, m);
			z = Arrays.copyOf(z, m);
			hx = Arrays.copyOf(hx, m);
			hz = Arrays.copyOf(hz, m);
			this.pitch = Arrays.copyOf(this.pitch, m);
			tag = Arrays.copyOf(tag, m);
		}
		double l = Math.sqrt(headX * headX + headZ * headZ);
		x[n] = px;
		y[n] = py;
		z[n] = pz;
		hx[n] = l > 1e-9 ? headX / l : 1.0;
		hz[n] = l > 1e-9 ? headZ / l : 0.0;
		this.pitch[n] = Double.isFinite(pitch) ? Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch)) : 0.0;
		tag[n] = t;
		double r = halfLen + halfWidth;
		minX = Math.min(minX, px - r);
		maxX = Math.max(maxX, px + r);
		minZ = Math.min(minZ, pz - r);
		maxZ = Math.max(maxZ, pz + r);
		return n++;
	}

	/** 挪第 i 块（断带时被车拽着横着滑的板，{@link TrackUnwind}）：位置 / 走向 / 俯仰同 {@link #add}，标签不变；包围盒只放大。 */
	public void set(int i, double px, double py, double pz, double headX, double headZ, double pitch) {
		if (i < 0 || i >= n) return;
		double l = Math.sqrt(headX * headX + headZ * headZ);
		x[i] = px;
		y[i] = py;
		z[i] = pz;
		if (l > 1e-9) {
			hx[i] = headX / l;
			hz[i] = headZ / l;
		}
		this.pitch[i] = Double.isFinite(pitch) ? Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch)) : 0.0;
		double r = halfLen + halfWidth;
		minX = Math.min(minX, px - r);
		maxX = Math.max(maxX, px + r);
		minZ = Math.min(minZ, pz - r);
		maxZ = Math.max(maxZ, pz + r);
	}

	/** 拿掉第 i 块（断带铺下的折回那块被链拽开，{@link TrackUnwind}）：最后一块挪到 i；返回挪过来那块的标签（i 本来就是最后一块 → -1）。 */
	public int remove(int i) {
		if (i < 0 || i >= n) return -1;
		int last = --n;
		if (i == last) return -1;
		x[i] = x[last];
		y[i] = y[last];
		z[i] = z[last];
		hx[i] = hx[last];
		hz[i] = hz[last];
		pitch[i] = pitch[last];
		tag[i] = tag[last];
		return tag[i];
	}

	public void clear() {
		n = 0;
		minX = minZ = Double.POSITIVE_INFINITY;
		maxX = maxZ = Double.NEGATIVE_INFINITY;
	}

	/** 整层水平包围盒 {minX, minZ, maxX, maxZ}（空层 = 无穷反向）。 */
	public double[] bounds() {
		return new double[]{minX, minZ, maxX, maxZ};
	}

	/** 世界点到整层任一块板心的最近距离 m（空层 = +∞）。 */
	public double distanceTo(double px, double py, double pz) {
		double best = Double.POSITIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			double dx = x[i] - px, dy = y[i] - py, dz = z[i] - pz;
			best = Math.min(best, dx * dx + dy * dy + dz * dz);
		}
		return Math.sqrt(best);
	}

	/**
	 * (qx, qz) 处这一层最高的上表面 m；没有板盖住 → NaN。{@code margin} &gt; 0 = 板脚印四边外再加一圈 margin 宽的斜边（从上表面斜到齿尖高；
	 * 物理采样用：原地转向时地形条带一 tick 才重采一次、横向又按无限宽算，横着挪上链条边那一下是顺着斜边被顶起，不是突然一个台阶）；
	 * margin ≤ 0 = 脚印四边各收窄 |margin|（铺板 / 量穿深用）。{@code skipTag} ≥ 0 时跳过标签在 skipTag ± 1 的块
	 * （铺板时自己的邻块不算地面，不然相邻两块脚印重叠处会互相垫高一层）。
	 */
	public double top(double qx, double qz, double margin, int skipTag) {
		return top(qx, qz, Math.min(0.0, margin), Math.max(0.0, margin), skipTag);
	}

	/**
	 * 同上，脚印四边放宽 {@code grow} m（负 = 收窄）再加 {@code ramp} m 宽的斜边。铺板时板落在已铺的板上用 grow 略大于 0：相邻两块正好隔一个
	 * 节距、脚印首尾相接，收窄会在每两块之间留一道缝，沿链采样一落一起把链路径拉长（铺得又密又乱）。
	 */
	public double top(double qx, double qz, double grow, double ramp, int skipTag) {
		return top(qx, qz, grow, ramp, skipTag, -1.0, Double.POSITIVE_INFINITY);
	}

	/**
	 * 铺板 / 量链条用：标签 = skipTag 的不算；skipTag ± 1（链上邻块）{@code nearShrink} ≥ 0 时脚印收窄这么多照算（折回叠在邻块上），
	 * &lt; 0 时不算；只算这一处板底（齿尖；竖着的板按最低点）不高过 {@code maxBottom} 的板（搭在更高处、"头顶上"的板不是这里的地面）。
	 */
	public double top(double qx, double qz, double grow, int skipTag, double nearShrink, double maxBottom) {
		return top(qx, qz, grow, 0.0, skipTag, nearShrink, maxBottom);
	}

	private double top(double qx, double qz, double grow, double ramp, int skipTag, double nearShrink, double maxBottom) {
		if (n == 0) return Double.NaN;
		ramp = Math.max(0.0, ramp);
		double g = Math.max(grow, 0.0) + ramp;
		if (qx < minX - g || qx > maxX + g || qz < minZ - g || qz > maxZ + g) return Double.NaN;
		double best = Double.NaN, r = halfLen + halfWidth + 2.0 * g, full = topOff + bottomOff;
		for (int i = 0; i < n; i++) {
			double dx = qx - x[i], dz = qz - z[i];
			if (dx > r || dx < -r || dz > r || dz < -r) continue;
			double c = Math.cos(pitch[i]), sn = Math.sin(pitch[i]);
			double el = halfLen + grow, ew = halfWidth + grow, elp = el * c + topOff * Math.abs(sn);
			if (skipTag >= 0 && Math.abs(tag[i] - skipTag) <= 1) {
				// 邻块：同一个销连着，只有平放的、收窄（也不算斜放时板厚伸出销外那一截）才算——折回平叠在它上面
				if (tag[i] == skipTag || nearShrink < 0.0 || Math.abs(pitch[i]) > NEAR_PITCH) continue;
				el = halfLen - nearShrink;
				ew = halfWidth - nearShrink;
				elp = el * c;
			}
			double u = dx * hx[i] + dz * hz[i], v = -dx * hz[i] + dz * hx[i];
			double ou = Math.max(0.0, Math.abs(u) - elp), ov = Math.max(0.0, Math.abs(v) - ew);
			double out = ou > 0.0 && ov > 0.0 ? Math.sqrt(ou * ou + ov * ov) : ou + ov;
			if (out > ramp || out > 0.0 && ramp <= 0.0) continue;
			// 斜放 / 竖着靠墙的板：水平脚印 = 半长 × cos + 板厚 × sin；上表面不高过板的上端
			double hlc = halfLen * c;
			double uc = Math.max(-hlc, Math.min(hlc, u));
			double h = Math.min(y[i] + uc * sn / Math.max(c, 1e-3) + topOff / Math.max(c, 1e-3), y[i] + halfLen * Math.abs(sn) + topOff * c);
			// 这一处板底（斜放的按这一处；竖着的按最低点）高过 maxBottom = 搭在头顶上的，不算
			if (maxBottom < Double.POSITIVE_INFINITY
					&& Math.max(y[i] - halfLen * Math.abs(sn) - bottomOff * c, h - full / Math.max(c, 1e-3)) > maxBottom) continue;
			if (out > 0.0) h -= full * out / ramp;
			if (!(h <= best)) best = h;
		}
		return best;
	}
}
