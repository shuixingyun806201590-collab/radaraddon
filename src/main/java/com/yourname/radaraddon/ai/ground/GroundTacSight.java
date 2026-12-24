package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.camp.GroundRayTrim;
import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * GV-4 游戏侧视线（PL-007 不变量 3：只读已加载区块，不发票）：{@link #ground} = MOTION_BLOCKING 高度图顶（墙 / 树在内，经 {@code getChunkNow}，
 * 未加载 NaN；GV-16：顶上是悬空的细东西——城镇电车的锁链接触网——且下面留 3 格以上净空时取下面的地面，{@link GroundColumnRead}）；{@link #rayClear} = 沿途世界与船体列都已加载才放行，缺数据按遮挡处理。
 * 一世界一份；{@link #of} 对 FakeLevel 返回 null。主线程。顶层类。
 * <p>GV-5（GV-4 风险"VS 下 clip 打到本车"）：VS 的 clip 含船体方块。GV-5 每车 tick 前 {@link #own} 设本车船号与世界包围盒：射线起点先跳过
 * 本车盒（{@link GroundRayTrim#passT}），再命中本车 → 从命中点往前再 clip（最多 {@link GroundRayTrim#MAX_RETRIES} 次）；命中别的船且射线终点
 * 在那条船的盒里（目标载具本身）→ 通；其余命中 → 挡（{@link GroundRayTrim#verdict}）。
 */
public final class GroundTacSight implements GroundSight {
	static final double PATH_STEP = 4.0;
	private final ServerLevel level;
	/** Report: rays this world ran (own-hull retries included in {@link #retries}). */
	public long rays, retries, ownSkips, targetHulls;
	/** GV-5: the tank whose sense runs now (0 = none) and its hull's world box. */
	private long ownShip;
	private long hitHull;

	/** Actual first non-self ship block hit by the last completed clear ray, if any.
	 * Read only immediately after rayClear returns true on the server thread. */
	public long hitHull() { return hitHull; }
	private double ox0, oy0, oz0, ox1, oy1, oz1;
	private boolean ownBox;

	/** GV-16: the ground under a thin overhang (tram wires 7–8 above town streets read as walls: "看不见" at 38 m). */
	private final GroundColumnRead column;
	/** Headroom (blocks) under a thin overhang for it not to count as the ground: the hull height of the nav terrain. */
	static final int HEADROOM = 3;

	private GroundTacSight(ServerLevel level) {
		this.level = level;
		this.column = new GroundColumnRead(level);
	}

	public static GroundTacSight of(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		return new GroundTacSight(level);
	}

	/** GV-5: before a tank's tick, its ship id and world box (null box = id only); {@code own(0, null)} after. */
	public void own(long shipId, AABB box) {
		ownShip = shipId;
		ownBox = box != null;
		if (box != null) {
			ox0 = box.minX - 0.25;
			oy0 = box.minY - 0.25;
			oz0 = box.minZ - 0.25;
			ox1 = box.maxX + 0.25;
			oy1 = box.maxY + 0.25;
			oz1 = box.maxZ + 0.25;
		}
	}

	@Override
	public double ground(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		LevelChunk c = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
		if (c == null) return Double.NaN;
		int top = c.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15);
		if (top < level.getMinBuildHeight()) return Double.NaN;
		return column.surface(c, bx, bz, top, HEADROOM) + 1.0;
	}

	@Override
	public boolean rayClear(double ax, double ay, double az, double bx, double by, double bz) {
        return rayClear(ax, ay, az, bx, by, bz, 0);
    }

    // A curved path can enter the intended hull and leave it before the sample endpoint.
    public boolean rayClear(double ax, double ay, double az, double bx, double by, double bz, long intended) {
		hitHull = 0;
		// spark 11-03: exact chunk-grid walk (4-block sampling missed corner chunks and VS's clip loaded them)
		CombatPerfProbe.count(CombatPerfProbe.SIGHT);
        if (!ChunkLineLoaded.all(ax, az, bx, bz, (cx, cz) -> level.getChunkSource().getChunkNow(cx, cz) != null)) {
            CombatPerfProbe.count(CombatPerfProbe.SIGHT_UNREADY);
            return false;
        }
		rays++;
		double sx = ax, sy = ay, sz = az;
		if (ownBox) {
			double t = GroundRayTrim.passT(ax, ay, az, bx, by, bz, ox0, oy0, oz0, ox1, oy1, oz1);
			if (t >= 1.0) return true;   // the target point is inside the own hull's box: nothing between
			if (t > 0.0) {
				ownSkips++;
				sx = ax + (bx - ax) * t;
				sy = ay + (by - ay) * t;
				sz = az + (bz - az) * t;
			}
		}
		Vec3 end = new Vec3(bx, by, bz);
		for (int retry = 0; ; retry++) {
			// A ready world column does not imply a ready VS shipyard column.
            Vec3 start = new Vec3(sx, sy, sz);
            int count=VS2ReflectionHelper.prepareRayShips(level,start,end);
            java.util.List<WorldShipRayTarget> targets=count==0?java.util.List.of():new java.util.ArrayList<>(count);
            for(int i=0;i<count;i++){
                Object ship=VS2ReflectionHelper.rayShip(i);
                if(ship!=null)targets.add(new WorldShipRayTarget(ship,VsPhysics.shipId(ship),VS2ReflectionHelper.rayBox(i)));
            }
            com.yourname.radaraddon.vs2.WorldShipRayHit h;
            try (ShipRayQuery ignored = ShipRayQuery.open()) {
                var check = WorldShipRayClip.clipMunition(level, start, end, -1L, targets);
                if (!check.complete()) {
                    CombatPerfProbe.count(CombatPerfProbe.SIGHT_UNREADY);
                    return false;
                }
                h = check.hit();
            }
            boolean hit = !h.miss();
            long hitShip = h.shipId();
            if (hit && intended > 0 && hitShip == intended && hitShip != ownShip) {
                targetHulls++;
                hitHull = hitShip;
                return true;
            }
            boolean endIn = false;
			if (hitShip != 0 && hitShip != ownShip) {
                for (var target : targets) if (target.id() == hitShip) {
                    AABB wb = target.bounds();
                    endIn = wb != null && GroundRayTrim.inside(bx, by, bz, wb.minX, wb.minY, wb.minZ, wb.maxX, wb.maxY, wb.maxZ, 1.0);
                    break;
                }
            }
            int v = GroundRayTrim.verdict(hit, hitShip, ownShip, endIn, retry);
			if (v == GroundRayTrim.CLEAR) {
				if (hit) { targetHulls++; hitHull = hitShip; }
				return true;
			}
			if (v == GroundRayTrim.BLOCKED) return false;
			// own hull hit (an odd corner the box skip missed): carry on from just past the hit point
			retries++;
			Vec3 at = h.location();
			double dx2 = bx - at.x, dy2 = by - at.y, dz2 = bz - at.z, len2 = Math.sqrt(dx2 * dx2 + dy2 * dy2 + dz2 * dz2);
			if (len2 <= GroundRayTrim.STEP_PAST) return true;
			sx = at.x + dx2 / len2 * GroundRayTrim.STEP_PAST;
			sy = at.y + dy2 / len2 * GroundRayTrim.STEP_PAST;
			sz = at.z + dz2 / len2 * GroundRayTrim.STEP_PAST;
		}
	}
}
