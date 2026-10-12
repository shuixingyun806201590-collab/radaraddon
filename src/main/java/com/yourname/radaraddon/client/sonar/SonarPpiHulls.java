package com.yourname.radaraddon.client.sonar;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.client.display.PixelCanvas;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 声纳 PPI 上的 VS 船体顶视轮廓。采样方式对齐 GPS 世界图（船坞柱 → 世界 XZ），
 * 着色用磷光而不是地形色。不改网络包：客户端能看到的船才画得出来。
 */
public final class SonarPpiHulls {

	private static final Map<Long, SonarPpiSnap> CACHE = new HashMap<>();
	private static final Map<Long, SonarPpiHit> GUI_HIT = new HashMap<>();
	private static final Map<Long, SonarPpiHit> UV_HIT = new HashMap<>();
	private static final int MAX_CELLS = 900;
	private static int drawnThisFrame;

	private SonarPpiHulls() {}

	public static void beginGuiFrame() {
		GUI_HIT.clear();
		drawnThisFrame = 0;
	}

	public static void beginWallFrame() {
		UV_HIT.clear();
		drawnThisFrame = 0;
	}

	public static Long hitGui(double mx, double my, List<SonarContact> contacts, long ownShipId) {
		return hitMap(GUI_HIT, mx, my, 5, contacts, ownShipId);
	}

	public static Long hitUv(double u, double v, List<SonarContact> contacts, long ownShipId) {
		return hitMap(UV_HIT, u, v, 0.03, contacts, ownShipId);
	}

	private static Long hitMap(Map<Long, SonarPpiHit> map, double x, double y, double pad,
	                           List<SonarContact> contacts, long ownShipId) {
		if (map.isEmpty() || contacts == null) return null;
		Long best = null;
		double bestD = Double.MAX_VALUE;
		for (SonarContact c : contacts) {
			if (ownShipId > 0 && c.shipId() == ownShipId) continue;
			if (c.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID) continue;
			SonarPpiHit h = map.get(c.shipId());
			if (h == null) continue;
			if (!h.contains(x, y, pad)) continue;
			double d = Math.hypot(x - h.cx, y - h.cy);
			if (d < bestD) {
				bestD = d;
				best = c.shipId();
			}
		}
		return best;
	}

	public static SonarPpiDraw drawGui(GuiGraphics g, long shipId, double originX, double originZ, double range,
	                           int cx, int cy, int usableR, int fill, int edge) {
		if (drawnThisFrame >= 28) return SonarPpiDraw.NONE;
		SonarPpiProj p = project(shipId, originX, originZ, range, cx, cy, usableR);
		if (p == null) return SonarPpiDraw.NONE;
		drawnThisFrame++;
		if (p == null) return SonarPpiDraw.NONE;
		remember(GUI_HIT, shipId, p);
		fillScreenPoly(g, p.hx, p.hy, p.hn, fill);
		for (int i = 0; i < p.n; i++) {
			int s = Math.max(1, p.dot);
			g.fill(p.sx[i] - s / 2, p.sy[i] - s / 2, p.sx[i] + (s + 1) / 2, p.sy[i] + (s + 1) / 2, fill);
		}
		outline(g, p.hx, p.hy, p.hn, edge);
		headingTick(g, p, edge);
		return new SonarPpiDraw(true, Math.round(p.cx), Math.round(p.cy), p.minX, p.minY, p.maxX, p.maxY);
	}

	public static SonarPpiDraw drawPixels(PixelCanvas c, long shipId, double originX, double originZ, double range,
	                              int cx, int cy, int usableR, int canvasSize, int fill, int edge) {
		if (drawnThisFrame >= 28) return SonarPpiDraw.NONE;
		SonarPpiProj p = project(shipId, originX, originZ, range, cx, cy, usableR);
		if (p == null) return SonarPpiDraw.NONE;
		drawnThisFrame++;
		if (p == null) return SonarPpiDraw.NONE;
		float inv = canvasSize > 0 ? 1f / canvasSize : 1f;
		rememberUv(shipId, p, inv);
		fillPolyPixels(c, p.hx, p.hy, p.hn, fill);
		for (int i = 0; i < p.n; i++) {
			int s = Math.max(1, p.dot);
			c.fill(p.sx[i] - s / 2, p.sy[i] - s / 2, p.sx[i] + (s + 1) / 2, p.sy[i] + (s + 1) / 2, fill);
		}
		for (int i = 0; i < p.hn; i++) {
			int j = (i + 1) % p.hn;
			c.line(p.hx[i], p.hy[i], p.hx[j], p.hy[j], edge);
		}
		headingTickPixels(c, p, edge);
		return new SonarPpiDraw(true, Math.round(p.cx), Math.round(p.cy), p.minX, p.minY, p.maxX, p.maxY);
	}

	private static void remember(Map<Long, SonarPpiHit> map, long shipId, SonarPpiProj p) {
		map.put(shipId, new SonarPpiHit(p.cx, p.cy, p.minX, p.minY, p.maxX, p.maxY, p.hx, p.hy, p.hn));
	}

	private static void rememberUv(long shipId, SonarPpiProj p, float inv) {
		int[] ux = new int[p.hn];
		int[] uy = new int[p.hn];
		for (int i = 0; i < p.hn; i++) {
			ux[i] = p.hx[i];
			uy[i] = p.hy[i];
		}
		UV_HIT.put(shipId, new SonarPpiHit(p.cx * inv, p.cy * inv, p.minX * inv, p.minY * inv,
				p.maxX * inv, p.maxY * inv, toFloat(ux, inv), toFloat(uy, inv), p.hn));
	}

	private static float[] toFloat(int[] a, float inv) {
		float[] o = new float[a.length];
		for (int i = 0; i < a.length; i++) o[i] = a[i] * inv;
		return o;
	}

	private static SonarPpiProj project(long shipId, double originX, double originZ, double range,
	                            int cx, int cy, int usableR) {
		if (shipId <= 0 || shipId == SonarBlockEntity.PERISCOPE_CUE_ID) return null;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !VS2ReflectionHelper.isVS2Present()) return null;
		Object ship = VS2ReflectionHelper.getShipById(mc.level, shipId);
		if (ship == null) return null;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		SonarPpiSnap snap = yard == null ? null : snapOf(mc.level, shipId, yard);
		SonarPpiXform xf = SonarPpiXform.bind(ship);
		if (xf == null) return null;

		int cap = 64;
		if (snap != null) cap = Math.max(cap, snap.n * 4 + 8);
		int[] sx = new int[cap];
		int[] sy = new int[cap];
		int n = 0;
		double[] tmp = new double[3];
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
		double accX = 0, accY = 0;

		if (snap != null && snap.n >= 4) {
			for (int i = 0; i < snap.n && n < cap; i++) {
				if (!xf.apply(snap.sx[i] + 0.5, snap.sy[i] + 0.5, snap.sz[i] + 0.5, tmp)) continue;
				SonarPpiMap.Pix pix = SonarPpiMap.project(tmp[0], tmp[2], originX, originZ, range, cx, cy, usableR);
				if (pix == null) continue;
				sx[n] = pix.x();
				sy[n] = pix.y();
				minX = Math.min(minX, pix.x());
				minY = Math.min(minY, pix.y());
				maxX = Math.max(maxX, pix.x());
				maxY = Math.max(maxY, pix.y());
				accX += pix.x();
				accY += pix.y();
				n++;
			}
		}
		if (n < 4 && yard != null) {
			n = 0;
			accX = accY = 0;
			minX = minY = Integer.MAX_VALUE;
			maxX = maxY = Integer.MIN_VALUE;
			double midY = (yard.minY + yard.maxY) * 0.5;
			double[][] corners = {
					{yard.minX, yard.minZ}, {yard.maxX, yard.minZ},
					{yard.maxX, yard.maxZ}, {yard.minX, yard.maxZ}
			};
			for (double[] c : corners) {
				if (!xf.apply(c[0], midY, c[1], tmp)) continue;
				SonarPpiMap.Pix pix = SonarPpiMap.project(tmp[0], tmp[2], originX, originZ, range, cx, cy, usableR);
				if (pix == null) continue;
				sx[n] = pix.x();
				sy[n] = pix.y();
				minX = Math.min(minX, pix.x());
				minY = Math.min(minY, pix.y());
				maxX = Math.max(maxX, pix.x());
				maxY = Math.max(maxY, pix.y());
				accX += pix.x();
				accY += pix.y();
				n++;
			}
		}
		if (n < 3) return null;

		int[] hullIdx = convexHull(sx, sy, n);
		if (hullIdx == null || hullIdx.length < 3) return null;
		int[] hx = new int[hullIdx.length];
		int[] hy = new int[hullIdx.length];
		for (int i = 0; i < hullIdx.length; i++) {
			hx[i] = sx[hullIdx[i]];
			hy[i] = sy[hullIdx[i]];
		}

		float pxPerM = (float) (usableR / Math.max(8.0, range));
		int step = snap != null ? snap.step : 4;
		int dot = Mth.clamp(Math.round(step * pxPerM), 1, 4);

		SonarPpiProj p = new SonarPpiProj();
		p.sx = sx;
		p.sy = sy;
		p.n = n;
		p.hx = hx;
		p.hy = hy;
		p.hn = hullIdx.length;
		p.minX = minX;
		p.minY = minY;
		p.maxX = maxX;
		p.maxY = maxY;
		p.cx = (float) (accX / n);
		p.cy = (float) (accY / n);
		p.dot = dot;
		Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
		Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
		AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
		if (fwd != null && pos != null && fwd.lengthSqr() > 1e-6) {
			double len = 12;
			if (worldBox != null) {
				len = Math.max(worldBox.getXsize(), worldBox.getZsize()) * 0.42;
			}
			Vec3 nrm = fwd.normalize();
			SonarPpiMap.Pix nose = SonarPpiMap.project(pos.x + nrm.x * len, pos.z + nrm.z * len,
					originX, originZ, range, cx, cy, usableR);
			if (nose != null) {
				p.noseX = nose.x();
				p.noseY = nose.y();
				p.hasNose = true;
			}
		}
		return p;
	}

	private static SonarPpiSnap snapOf(ClientLevel level, long id, AABB yard) {
		int fp = aabbFp(yard);
		long now = level.getGameTime();
		SonarPpiSnap old = CACHE.get(id);
		int ttl = (old != null && old.n > 0) ? 40 : 8;
		if (old != null && old.fp == fp && now - old.tick < ttl) return old;
		if (CACHE.size() > 48) CACHE.clear();
		SonarPpiSnap snap = sample(level, yard, fp, now);
		CACHE.put(id, snap);
		return snap;
	}

	private static int aabbFp(AABB y) {
		return Mth.floor(y.minX) * 31 + Mth.floor(y.minY) * 17 + Mth.floor(y.minZ)
				+ Mth.ceil(y.maxX) * 13 + Mth.ceil(y.maxY) * 7 + Mth.ceil(y.maxZ);
	}

	private static SonarPpiSnap sample(ClientLevel level, AABB yard, int fp, long now) {
		int minX = Mth.floor(yard.minX);
		int maxX = Mth.ceil(yard.maxX);
		int minZ = Mth.floor(yard.minZ);
		int maxZ = Mth.ceil(yard.maxZ);
		int minY = Mth.floor(yard.minY);
		int maxY = Mth.floor(yard.maxY);
		int spanX = Math.max(1, maxX - minX);
		int spanZ = Math.max(1, maxZ - minZ);
		int step = 1;
		while ((spanX / step) * (spanZ / step) > MAX_CELLS) step++;
		int cap = ((spanX / step) + 2) * ((spanZ / step) + 2);
		int[] xs = new int[cap];
		int[] ys = new int[cap];
		int[] zs = new int[cap];
		int n = 0;
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		for (int sz = minZ; sz < maxZ && n < cap; sz += step) {
			for (int sx = minX; sx < maxX && n < cap; sx += step) {
				int top = columnTop(level, sx, sz, minY, maxY, mp);
				if (top < minY) continue;
				xs[n] = sx;
				ys[n] = top;
				zs[n] = sz;
				n++;
			}
		}
		SonarPpiSnap s = new SonarPpiSnap();
		s.fp = fp;
		s.step = step;
		s.n = n;
		s.sx = xs;
		s.sy = ys;
		s.sz = zs;
		s.tick = now;
		return s;
	}

	private static int columnTop(ClientLevel level, int sx, int sz, int minY, int maxY,
	                             BlockPos.MutableBlockPos mp) {
		int y1 = Math.min(maxY, level.getMaxBuildHeight() - 1);
		int y0 = Math.max(minY, level.getMinBuildHeight());
		for (int y = y1; y >= y0; y--) {
			mp.set(sx, y, sz);
			if (solid(level.getBlockState(mp))) return y;
		}
		return minY - 1;
	}

	private static boolean solid(BlockState st) {
		if (st == null || st.isAir()) return false;
		if (!st.getFluidState().isEmpty() && !st.blocksMotion()) return false;
		var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock());
		if (id != null) {
			String p = id.getPath();
			if (p.equals("barrier") || p.equals("light") || p.equals("structure_void") || p.contains("particle")) {
				return false;
			}
		}
		return true;
	}

	private static int[] convexHull(int[] xs, int[] ys, int n) {
		Integer[] idx = new Integer[n];
		for (int i = 0; i < n; i++) idx[i] = i;
		Arrays.sort(idx, (i, j) -> {
			int c = Integer.compare(xs[i], xs[j]);
			return c != 0 ? c : Integer.compare(ys[i], ys[j]);
		});
		int[] lower = new int[n];
		int ls = 0;
		for (int k = 0; k < n; k++) {
			int i = idx[k];
			while (ls >= 2 && cross(xs, ys, lower[ls - 2], lower[ls - 1], i) <= 0) ls--;
			lower[ls++] = i;
		}
		int[] upper = new int[n];
		int us = 0;
		for (int k = n - 1; k >= 0; k--) {
			int i = idx[k];
			while (us >= 2 && cross(xs, ys, upper[us - 2], upper[us - 1], i) <= 0) us--;
			upper[us++] = i;
		}
		int hn = ls + us - 2;
		if (hn < 3) return null;
		int[] hull = new int[hn];
		System.arraycopy(lower, 0, hull, 0, ls - 1);
		System.arraycopy(upper, 0, hull, ls - 1, us - 1);
		return hull;
	}

	private static int cross(int[] xs, int[] ys, int a, int b, int c) {
		return (xs[b] - xs[a]) * (ys[c] - ys[a]) - (ys[b] - ys[a]) * (xs[c] - xs[a]);
	}

	private static void fillScreenPoly(GuiGraphics g, int[] xs, int[] ys, int n, int argb) {
		if (n < 3) return;
		Matrix4f mat = g.pose().last().pose();
		var vc = com.yourname.radaraddon.client.GuiShaderSafeMesh.quads(g);
		float r = ((argb >>> 16) & 0xFF) / 255f;
		float gg = ((argb >>> 8) & 0xFF) / 255f;
		float b = (argb & 0xFF) / 255f;
		float a = ((argb >>> 24) & 0xFF) / 255f;
		for (int i = 1; i < n - 1; i++) {
			com.yourname.radaraddon.client.GuiShaderSafeMesh.tri(vc, mat,
					xs[0], ys[0], xs[i], ys[i], xs[i + 1], ys[i + 1], r, gg, b, a);
		}
	}

	private static void outline(GuiGraphics g, int[] xs, int[] ys, int n, int col) {
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			line(g, xs[i], ys[i], xs[j], ys[j], col);
		}
	}

	private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
		int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1;
		int sy = y0 < y1 ? 1 : -1;
		int err = dx - dy;
		while (true) {
			g.fill(x0, y0, x0 + 1, y0 + 1, col);
			if (x0 == x1 && y0 == y1) break;
			int e2 = 2 * err;
			if (e2 > -dy) { err -= dy; x0 += sx; }
			if (e2 < dx) { err += dx; y0 += sy; }
		}
	}

	private static void headingTick(GuiGraphics g, SonarPpiProj p, int col) {
		if (!p.hasNose) return;
		line(g, Math.round(p.cx), Math.round(p.cy), p.noseX, p.noseY, col);
		g.fill(p.noseX - 1, p.noseY - 1, p.noseX + 2, p.noseY + 2, col);
	}

	private static void headingTickPixels(PixelCanvas c, SonarPpiProj p, int col) {
		if (!p.hasNose) return;
		c.line(Math.round(p.cx), Math.round(p.cy), p.noseX, p.noseY, col);
		c.fill(p.noseX - 1, p.noseY - 1, p.noseX + 2, p.noseY + 2, col);
	}

	private static void fillPolyPixels(PixelCanvas c, int[] xs, int[] ys, int n, int argb) {
		if (n < 3) return;
		int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
		for (int i = 0; i < n; i++) {
			minY = Math.min(minY, ys[i]);
			maxY = Math.max(maxY, ys[i]);
		}
		minY = Math.max(0, minY);
		maxY = Math.min(c.size - 1, maxY);
		int[] isect = new int[n];
		for (int y = minY; y <= maxY; y++) {
			int ni = 0;
			for (int i = 0; i < n; i++) {
				int j = (i + 1) % n;
				int y0 = ys[i], y1 = ys[j];
				if ((y0 <= y && y1 > y) || (y1 <= y && y0 > y)) {
					int x0 = xs[i], x1 = xs[j];
					int dy = y1 - y0;
					isect[ni++] = dy == 0 ? x0 : x0 + (int) ((long) (x1 - x0) * (y - y0) / dy);
				}
			}
			Arrays.sort(isect, 0, ni);
			for (int k = 0; k + 1 < ni; k += 2) {
				c.hLine(isect[k], isect[k + 1], y, argb);
			}
		}
	}
}
