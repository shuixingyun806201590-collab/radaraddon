package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * GT-1 识别一条巨型履带（服务端，主动轮主块调）：沿主动轮的履带方向前后各 {@link GiantGeom#SCAN_ALONG} 格、上下 {@link GiantGeom#SCAN_UP} 格，
 * 只看主动轮那 4 格宽里最边上那一列（只读已加载区块），找同一竖直面、同一 4 格宽的部件。规则（用户「同一竖直面里随便摆、必须有悬挂才成形」）：
 * <ul>
 *   <li>主动轮一头，离它最近的诱导轮另一头（两边都有取近的）；</li>
 *   <li>两头之间只能是负重轮 / 悬挂，至少一只负重轮；每只负重轮正上方（同一段、底贴负重轮顶）必须有一个悬挂；</li>
 *   <li>高低远近随便（前高、高驱动、中间空几格都行）。</li>
 * </ul>
 * 不成形时结果的 layout 为 null、reason 说明原因（护目镜用）。
 */
public final class GiantScan {
	public static final int OK = 0, NO_IDLER = 1, NO_ROAD = 2, ROAD_NO_SUSP = 3, BLOCKED = 4;

	private GiantScan() {
	}

	public static GiantScanResult scan(Level level, BlockPos master, BlockState masterState) {
		Direction f = masterState.getValue(GiantParts.FACING);
		BlockPos sRoot = GiantParts.rootOf(master, masterState, GiantKind.SPROCKET);
		Direction.Axis latAxis = GiantParts.lateral(f).getAxis();
		int slabA = GiantGeom.coord(sRoot, latAxis), slabB = GiantGeom.coord(sRoot.relative(GiantParts.lateral(f), GiantKind.WIDTH - 1), latAxis);
		int slabMin = Math.min(slabA, slabB), slabMax = Math.max(slabA, slabB);
		Map<BlockPos, GiantFound> comps = new LinkedHashMap<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int t = -GiantGeom.SCAN_ALONG; t <= GiantGeom.SCAN_ALONG; t++) {
			for (int u = -GiantGeom.SCAN_UP; u <= GiantGeom.SCAN_UP; u++) {
				p.set(sRoot.getX() + f.getStepX() * t, sRoot.getY() + u, sRoot.getZ() + f.getStepZ() * t);
				if (!level.isLoaded(p)) continue;
				BlockState s = level.getBlockState(p);
				GiantKind k = GiantParts.kindOf(s);
				if (k == null) continue;
				Direction pf = s.getValue(GiantParts.FACING);
				if (pf.getAxis() != f.getAxis()) continue;
				BlockPos r = GiantParts.rootOf(p, s, k);
				if (comps.containsKey(r)) continue;
				int a = GiantGeom.coord(r, latAxis), b = GiantGeom.coord(r.relative(GiantParts.lateral(pf), GiantKind.WIDTH - 1), latAxis);
				if (Math.min(a, b) != slabMin || Math.max(a, b) != slabMax) continue;   // 不在同一 4 格宽
				comps.put(r, new GiantFound(r, pf, k));
			}
		}
		GiantFound sprocket = comps.get(sRoot);
		if (sprocket == null) return new GiantScanResult(null, BLOCKED);
		// 诱导轮：主动轮哪一头离得近取哪头（沿 f 的格坐标）
		int s0 = GiantGeom.footMin(sRoot, f, GiantKind.SPROCKET, f), s1 = s0 + GiantKind.SPROCKET.along;
		GiantFound idler = null;
		int best = Integer.MAX_VALUE;
		for (GiantFound c : comps.values()) {
			if (c.kind != GiantKind.IDLER) continue;
			int c0 = GiantGeom.footMin(c.root, c.facing, c.kind, f), c1 = c0 + c.kind.along;
			int gap = c0 >= s1 ? c0 - s1 : s0 >= c1 ? s0 - c1 : -1;
			if (gap >= 0 && gap < best) {
				best = gap;
				idler = c;
			}
		}
		if (idler == null) return new GiantScanResult(null, NO_IDLER);
		int i0 = GiantGeom.footMin(idler.root, idler.facing, idler.kind, f);
		Direction dir = i0 < s0 ? f : f.getOpposite();                                // 诱导轮 → 主动轮
		int lo = GiantGeom.footMin(idler.root, idler.facing, idler.kind, dir);
		int hi = GiantGeom.footMin(sRoot, f, GiantKind.SPROCKET, dir) + GiantKind.SPROCKET.along;
		List<GiantFound> span = new ArrayList<>();
		span.add(idler);
		for (GiantFound c : comps.values()) {
			if (c == idler || c == sprocket) continue;
			int c0 = GiantGeom.footMin(c.root, c.facing, c.kind, dir), c1 = c0 + c.kind.along;
			if (c1 <= lo || c0 >= hi) continue;
			if (c0 < lo || c1 > hi || c.kind == GiantKind.IDLER || c.kind == GiantKind.SPROCKET) return new GiantScanResult(null, BLOCKED);
			span.add(c);
		}
		span.add(sprocket);
		int roads = 0;
		for (GiantFound c : span) {
			if (c.kind != GiantKind.ROAD) continue;
			roads++;
			int c0 = GiantGeom.footMin(c.root, c.facing, c.kind, dir);
			boolean ok = false;
			for (GiantFound s : span) {
				if (s.kind == GiantKind.SUSP && GiantGeom.footMin(s.root, s.facing, s.kind, dir) == c0 && s.root.getY() == c.root.getY() + GiantKind.ROAD.up) {
					ok = true;
					break;
				}
			}
			if (!ok) return new GiantScanResult(null, ROAD_NO_SUSP);
		}
		if (roads == 0) return new GiantScanResult(null, NO_ROAD);
		// 只留有负重轮在下面的悬挂（多出来的悬挂不算这条履带的）
		span.removeIf(s -> s.kind == GiantKind.SUSP && span.stream().noneMatch(c -> c.kind == GiantKind.ROAD
				&& GiantGeom.footMin(c.root, c.facing, c.kind, dir) == GiantGeom.footMin(s.root, s.facing, s.kind, dir)
				&& s.root.getY() == c.root.getY() + GiantKind.ROAD.up));
		Direction l = GiantGeom.lateralOf(dir);
		int originLat = GiantGeom.footMin(sRoot, f, GiantKind.SPROCKET, l);
		int originY = Integer.MAX_VALUE;
		for (GiantFound c : span) originY = Math.min(originY, c.root.getY());
		int n = span.size();
		GiantKind[] kinds = new GiantKind[n];
		int[] along = new int[n], y = new int[n];
		BlockPos[] roots = new BlockPos[n];
		for (int i = 0; i < n; i++) {
			GiantFound c = span.get(i);
			kinds[i] = c.kind;
			along[i] = GiantGeom.footMin(c.root, c.facing, c.kind, dir) - lo;
			y[i] = c.root.getY() - originY;
			roots[i] = c.root;
		}
		return new GiantScanResult(new GiantLayout(dir, lo, originLat, originY, kinds, along, y, roots), OK);
	}
}
