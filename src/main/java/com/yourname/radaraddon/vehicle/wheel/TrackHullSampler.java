package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * TR-6 G R2 车体正面碾压的主线程采样（用户 10-30「他履带两侧能推倒中间没履带的部分推不倒那就没意义了」）。顶层类，无状态
 * （每船的东西挂在 {@link VsWheelInducer} 上，船卸载随附件一起没）。
 * <p>
 * 由履带方块实体每 tick 调（一船一 tick 只做一次）：隔 {@link #RESHAPE_TICKS} tick（或船坞外框变了）扫一遍本船有碰撞箱的方块
 * 建 {@link TrackHullShape}（船坞坐标，只读已加载区块，超 {@link TrackHullShape#SCAN_MAX} 格不建）；车沿车头在动就按物理线程最近
 * 的位姿采运动方向前方的世界格（{@link TrackHullFace#sample}，只读已加载区块）交给物理线程。世界格只按世界坐标读，船坞里的方块
 * （本船、别的船）不会被当成墙。
 */
public final class TrackHullSampler {
	/** 船形多久重扫一次 tick（装卸方块后最多这么久跟上）。 */
	public static final int RESHAPE_TICKS = 40;

	private TrackHullSampler() {}

	/** 履带方块实体（服务端主线程）调：forwardShip = 这格的车头（船坞坐标水平单位）。 */
	public static void tick(Level level, Object ship, VsWheelInducer ind, WheelVec forwardShip, long gameTime) {
		if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(level) || ship == null || ind == null) return;
		if (!ind.claimHullTick(gameTime)) return;
		// 车头的正负不要紧（船形前后两面都有，采哪面按车速、墙段按朝墙那面）：取正，各履带格朝向正反不一时不会每 tick 重扫
		int fx = Math.abs((int) Math.round(forwardShip.x)), fz = Math.abs((int) Math.round(forwardShip.z));
		TrackHullShape shape = ind.hullShape();
		AABB yard = VsPhysics.localBounds(ship);
		if (yard == null || Math.abs(fx) + Math.abs(fz) != 1) {
			ind.setHullShape(null);
			ind.setHullFace(null);
			return;
		}
		// Flat ground may never produce a wall candidate. This hook runs once per tracked hull.
		if (((gameTime ^ VsPhysics.shipId(ship)) & 1) == 0)
			TrackCrushService.entities(sl, ship, yard, ind.giantTrack());
		// 外框各边多扫一格（VS 船坞外框端点含不含不一定）
		int[] bounds = {(int) Math.floor(yard.minX) - 1, (int) Math.floor(yard.minY) - 1, (int) Math.floor(yard.minZ) - 1,
				(int) Math.ceil(yard.maxX) + 1, (int) Math.ceil(yard.maxY) + 1, (int) Math.ceil(yard.maxZ) + 1};
		// 过期 / 船坞外框变了（装卸方块）才重扫；车头轴不同的履带格混装时也只按时重扫（不每 tick 来回扫）
		if (shape == null || gameTime - shape.tick >= RESHAPE_TICKS || gameTime < shape.tick || !java.util.Arrays.equals(shape.bounds, bounds)) {
			ServerLevel yardLevel = VsPhysics.shipLevel(sl, ship) instanceof ServerLevel yl ? yl : sl;
			TrackHullShape next = scan(new TrackCrushLevel(yardLevel), bounds, fx, fz, gameTime);
			if (next != null || shape == null) shape = next;  // 区块没加载扫不全：先留着旧的
			ind.setHullShape(shape);
		}
		WheelBodyState pose = ind.lastState();
        TrackHullFace face = null;
        boolean giant = ind.giantTrack();
        GiantGrade drive = giant ? ind.grade() : null;
        long now = System.nanoTime();
        boolean pushing = drive != null && pose != null && now - drive.stamp() < 150_000_000L && pose.vel().dot(drive.heading()) > 0;
        if (shape!=null && pose!=null && TrackCrush.moving(Math.abs(pose.vel().dot(shape.heading(pose,true))), giant, pushing)) {
            TrackCrushLevel terrain = new TrackCrushLevel(sl, giant);
            face = TrackHullFace.sample(shape, pose, terrain, now, giant, pushing);
            // The normal queue drains after collision. Clear just the lower hull's next tick of fragile contacts first.
            if (!giant && face!=null && pose.mass()>=TrackCrush.REF_MASS && pose.rot().m11>.8 && clearFragile(sl,terrain,pose,face)) {
                ind.touchTerrain();
                face = TrackHullFace.sample(shape, pose, new TrackCrushLevel(sl), System.nanoTime());
            }
        }
        ind.setHullFace(face);
		// GT-1 R3 巨型履带推平软方块（树叶等，TrackFoliage）：车身贴着的 + 运动方向前方的，不看速度 / 厚度；R4 碰到车身的树整棵推倒；拆法同碾压（不掉落）
		if (shape != null && pose != null && ind.giantTrack()) {
			TrackCrushLevel lv = new TrackCrushLevel(sl);
			GiantGrade grade = ind.grade();
			if (grade != null && gradeBlocks(sl, lv, grade)) ind.touchTerrain();
			java.util.List<int[]> cells = TrackFoliage.cells(new TrackCrushLevel(sl), shape.extent, shape.fx, shape.fz, pose);
			// TC-1：碰到的树干 / 天然树叶按树去重（TreeTouch，审查 M2），每棵交倒树一次（整棵带动画倒下，树冠随树走）；
			// 这一 tick 倒了 / 预算满了的那棵的格不拆，倒不了 / 不是天然树的照 R3 / R4 原样拆
			com.yourname.radaraddon.vehicle.tree.TreeTouch touch = com.yourname.radaraddon.vehicle.tree.TreeTouch.of(lv, cells);
			long tick = sl.getServer().getTickCount();
			boolean[] keep = new boolean[touch.trunks().size()];
			for (int k = 0; k < keep.length; k++) keep[k] = fellGiant(sl, lv, pose, touch.trunks().get(k), tick);
			for (int i = 0; i < cells.size(); i++) {
				int[] c = cells.get(i);
				int t = touch.owner()[i];
				if (t >= 0 && keep[t]) continue;
				if (lv.part(c[0], c[1], c[2]) == com.yourname.radaraddon.vehicle.tree.TreePart.NONE) continue;  // 前面推倒的树已经带走了
				sl.destroyBlock(new BlockPos(c[0], c[1], c[2]), false);
			}
		}
	}

    private static boolean clearFragile(ServerLevel level, TrackCrushLevel terrain, WheelBodyState pose, TrackHullFace face) {
        var points = face.front ? face.shape.front : face.shape.rear;
        WheelVec dir = face.shape.heading(pose,face.front);
        int broken = 0;
        for (int i=0; i<points.length && broken<32; i+=3) {
            if (points[i+1] >= face.shape.extent[1]+2) continue;
            WheelVec p = pose.toWorld(new WheelVec(points[i],points[i+1],points[i+2]));
            double approach = pose.pointVelocity(p).dot(dir);
            if (!(approach>TrackCrush.SPEED_MIN)) continue;
            double reach = Math.min(1.1,approach*.05+TrackCrush.HULL_LEAD);
            int steps = (int)Math.ceil(reach/.2);
            for (int j=0;j<=steps;j++) {
                double d = j*reach/steps;
                int x=(int)Math.floor(p.x+dir.x*d), y=(int)Math.floor(p.y), z=(int)Math.floor(p.z+dir.z*d);
                if (!face.solid(x,y,z)) continue;
                BlockPos pos = new BlockPos(x,y,z);
                if (!terrain.loaded(x,y,z)) break;
                var state = level.getBlockState(pos);
                if (TrackCrushLevel.fragile(state) && TrackCrush.eligible(terrain.block(x,y,z,1))) {
                    com.yourname.radaraddon.campaign.CampaignScars.noteBreak(level,pos,state);
                    if (level.destroyBlock(pos,false)) broken++;
                }
                break;
            }
        }
        return broken>0;
    }

	/** TC-1 巨型履带推树：车重心速度为推向、碰到那格为接触点；推倒了（或预算用完、这一 tick 先留着）→ true。 */
	private static boolean gradeBlocks(ServerLevel sl, TrackCrushLevel lv, GiantGrade grade) {
		int[] xyz = new int[GiantGrade.MAX_BLOCKS * 3];
		int count = grade.sweep(lv, System.nanoTime(), xyz);
		boolean changed = false;
		for (int i = 0; i < count * 3; i += 3) {
			int x = xyz[i], y = xyz[i + 1], z = xyz[i + 2];
			// A falling block or update may have changed the column since planning.
			if (lv.solid(x, y + 1, z) || !GiantGrade.canCut(lv.block(x, y, z, 1))) continue;
			BlockPos p = new BlockPos(x, y, z);
			com.yourname.radaraddon.campaign.CampaignScars.noteBreak(sl, p, sl.getBlockState(p));
			changed |= sl.destroyBlock(p, false);
		}
		return changed;
	}

	static boolean fellGiant(ServerLevel sl, TrackCrushLevel lv, WheelBodyState pose, int[] trunk, long tick) {
		WheelVec v = pose.vel();
		String r = com.yourname.radaraddon.vehicle.tree.TreeFellService.fellAt(sl, new BlockPos(trunk[0], trunk[1], trunk[2]), v.x, v.z,
				trunk[0] + 0.5, trunk[2] + 0.5, pose.mass(), true, lv::guardedOrShip,
				(p, st) -> com.yourname.radaraddon.campaign.CampaignScars.noteBreak(sl, p, st), tick);
		return r.startsWith("fell") || r.equals("budget");
	}

	/** 船坞外框里有碰撞箱的方块 → 船形；太大 / 哪个区块没加载 → null。 */
	static TrackHullShape scan(TrackCrushWorld yard, int[] b, int fx, int fz, long tick) {
		long volume = (long) (b[3] - b[0] + 1) * (b[4] - b[1] + 1) * (b[5] - b[2] + 1);
		if (volume <= 0 || volume > TrackHullShape.SCAN_MAX) return null;
		int[] blocks = new int[96];
		int n = 0;
		for (int x = b[0]; x <= b[3]; x++) {
			for (int z = b[2]; z <= b[5]; z++) {
				if (!yard.loaded(x, b[1], z)) return null;
				for (int y = b[1]; y <= b[4]; y++) {
					if (!yard.solid(x, y, z)) continue;
					if (n + 3 > blocks.length) blocks = java.util.Arrays.copyOf(blocks, blocks.length * 2);
					blocks[n++] = x;
					blocks[n++] = y;
					blocks[n++] = z;
				}
			}
		}
		return TrackHullShape.of(java.util.Arrays.copyOf(blocks, n), fx, fz, b, tick);
	}
}
