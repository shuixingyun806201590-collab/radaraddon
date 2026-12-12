package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ground.tac.GroundGunPort;
import com.yourname.radaraddon.ai.ground.tac.GroundRcwsAim;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.GunPodCbc;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationMenu;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * GV-15 游戏侧：地面 AI 操纵步战车车顶的重型机炮遥控武器站（{@link RcwsStationBlockEntity}，用户 11-03）。实现战术层的
 * {@link GroundGunPort}，和台架的 BenchRcws 用同一个 {@link GroundRcwsAim}：
 * <ul>
 * <li>机炮：{@link GunPodBallistics#lead}（含本船速度）解方向 → 限速转动 → 每拍 {@code aimWorld(yard, …, false)}（武器站自己瞬间到位、不稳定，
 * 移动的船上必须每拍重发）；炮管实测方向在对准门内 + 射线上不是友船 → {@code fireGun(yard, null)}（10 刻一发，扣弹才算发出）。
 * 空箱 5 s 后 {@code loadGun} 换箱（备弹 {@link #RESERVE}）。</li>
 * <li>导弹：直接对准目标 → 炮管在 {@code lockTol} 内 → {@code lockAlongSight}，锁到的船必须是目标（不是就解锁）→ {@code fireHeat(yard, null)}
 * （扣弹才算发出；锁定模式的导弹自导）→ 制导期间每拍 {@code aimWorld} 让武器站的 {@code steer} 跟着锁定点 → 飞行时间到 {@code clearLock}。</li>
 * <li>玩家打开了这个武器站的界面：AI 让出（不瞄、不打、不起新导弹任务；已发出的导弹照飞）。玩家留下的锁定 / 激光在 AI 瞄准前清掉（锁定会让
 * {@code steer} 无视指令方向）。</li>
 * </ul>
 * 服务端主线程。顶层类，无 lambda。
 */
public final class GroundRcwsGun implements GroundGunPort {
	/** Spare autocannon rounds (boxes of {@link RcwsStationBlockEntity#CANNON_BOX}) and the time to change an empty box (ticks). */
	static final int RESERVE = 400, RELOAD_TICKS = 100;
	static final double LOCK_RANGE = 250.0;

	final ServerLevel level;
	final long shipId;
	final BlockPos stationYard;
	final GroundRcwsAim aim = new GroundRcwsAim();
	/** Hull heading (nav convention), set by the unit each tick: the travel / hold direction. */
	public double hullHeading = Double.NaN;
	int reserve = RESERVE;
	long reloadUntil = -1;
	double aimErr = 180.0, tol = 1.0, range, flightTicks;
	boolean sol;
	String why = "未就绪";

	public GroundRcwsGun(ServerLevel level, long shipId, BlockPos stationYard) {
		this.level = level;
		this.shipId = shipId;
		this.stationYard = stationYard;
	}

	/** IFV8: query only; never take control merely to inspect the native weapon. */
	public boolean available() { return station() != null; }

	public boolean manualControl() {
		RcwsStationBlockEntity st = station();
		return st != null && occupied(st);
	}

	public Vec3 muzzlePosition() {
		RcwsStationBlockEntity st = station();
		return st == null ? null : st.worldMuzzle();
	}

	/** Actual current barrel ray, after aimWorld; used for the final loaded-terrain/friendly-fire gate. */
	public Vec3 fireRayEnd() {
		RcwsStationBlockEntity st = station();
		double distance = Math.max(8.0, range); // exactly the same extent as fire(), including close targets
		if (st == null || !Double.isFinite(distance) || distance <= 0.0) return null;
		Vec3 muzzle = st.worldMuzzle(), look = st.worldLook();
		return muzzle == null || look == null || look.lengthSqr() < 1.0e-12 ? null : muzzle.add(look.normalize().scale(distance));
	}

	public boolean hasSolution() { return sol; }

	/** The native CBC shot inherits hull velocity and falls under gravity. At most eight segments, up to the solved intercept. */
	public Vec3[] firePath() {
		RcwsStationBlockEntity st = station();
		if (st == null || !sol || !Double.isFinite(flightTicks) || flightTicks <= 0.0 || flightTicks > GunPodBallistics.LIFE) return null;
		Vec3 muzzle = st.worldMuzzle(), look = st.worldLook();
		if (muzzle == null || look == null || look.lengthSqr() < 1.0e-12) return null;
		Vec3 own = GunPodCbc.shipVelPerTick(VsPhysics.shipById(level, shipId), muzzle);
		Vec3 spawn = muzzle.add(look.normalize().scale(0.45)); // GunPodCbc.fire's real entity spawn point
		RcwsBallistics.Vec3d start = v3(spawn.x, spawn.y, spawn.z);
		RcwsBallistics.Vec3d velocity = GunPodBallistics.launchVelocity(v3(look.x, look.y, look.z), v3(own.x, own.y, own.z));
		int segments = Math.max(1, Math.min(8, (int) Math.ceil(flightTicks / 3.0)));
		Vec3[] path = new Vec3[segments + 1];
		path[0] = muzzle;
		for (int i = 1; i <= segments; i++) {
			RcwsBallistics.Vec3d p = GunPodBallistics.position(start, velocity, flightTicks * i / segments);
			path[i] = new Vec3(p.x(), p.y(), p.z());
		}
		return path;
	}

	/** Native IFF check along the predicted curved path, including allied hulls outside explicit player-AI feeds. */
	public boolean friendlyHullInPath(Vec3[] path) {
		if (path == null || path.length < 2 || path.length > 9) return true;
		for (int i = 1; i < path.length; i++) {
			WorldShipRayHit hit = WorldShipRayClip.clipShips(level, path[i - 1], path[i], shipId);
			if (hit != null && hit.shipId() > 0 && hit.shipId() != shipId
					&& (IffRegistry.isFriend(level, shipId, hit.shipId()) || TaovAllyIff.isSameTeamOrAlly(level, shipId, hit.shipId()))) return true;
		}
		return false;
	}

	/** Drop this AI's fire solution without moving/reloading the station or changing a player's lock. */
	public void ceaseFire() {
		sol = false;
		aimErr = 180.0;
		why = "停火";
	}

	/** The heavy station at {@code stationYard} on this ship's shipyard, or null (not loaded / not there / a pod / the MG station). */
	RcwsStationBlockEntity station() {
		Object ship = VsPhysics.shipById(level, shipId);
		if (ship == null) return null;
		ServerLevel yard = com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (yard == null) yard = level;
		if (!yard.isLoaded(stationYard)) return null;
		BlockEntity be = yard.getBlockEntity(stationYard);
		return be instanceof RcwsStationBlockEntity st && st.heavy() && !st.pod() ? st : null;
	}

	/** A heavy RCWS somewhere on the ship's shipyard box (first found), or null. For hulls not built from the IFV blueprint. */
	public static BlockPos find(ServerLevel level, long shipId) {
		Object ship = VsPhysics.shipById(level, shipId);
		if (ship == null) return null;
		net.minecraft.world.phys.AABB box = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipyardAABB(ship);
		ServerLevel yard = com.yourname.radaraddon.vs2.VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		if (box == null || yard == null) return null;
		int x0 = (int) Math.floor(box.minX), y0 = (int) Math.floor(box.minY), z0 = (int) Math.floor(box.minZ);
		int x1 = (int) Math.ceil(box.maxX), y1 = (int) Math.ceil(box.maxY), z1 = (int) Math.ceil(box.maxZ);
		if ((long) (x1 - x0) * (y1 - y0) * (z1 - z0) > 200_000L) return null;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				for (int y = y0; y <= y1; y++) {
					p.set(x, y, z);
					if (!yard.isLoaded(p)) continue;
					BlockEntity be = yard.getBlockEntity(p);
					if (be instanceof RcwsStationBlockEntity st && st.heavy() && !st.pod()) return p.immutable();
				}
			}
		}
		return null;
	}

	/** A player has this station's screen open: manual control owns it. */
	boolean occupied(RcwsStationBlockEntity st) {
		return com.yourname.radaraddon.rcws.RcwsCrewControl.manual(st)
			|| st.getLevel() instanceof ServerLevel yard && com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(yard,st.getBlockPos());
	}

	private static RcwsBallistics.Vec3d v3(double x, double y, double z) {
		return new RcwsBallistics.Vec3d(x, y, z);
	}

	/** Common start of every call: the station, free of a player, of a stale lock / laser; the commanded direction seeded from its look. */
	private RcwsStationBlockEntity begin() {
		RcwsStationBlockEntity st = station();
		if (st == null) {
			why = "武器站不在 / 未加载";
			sol = false;
			return null;
		}
		if (occupied(st)) {
			why = "玩家在操作武器站";
			sol = false;
			return null;
		}
		if (!(st.getLevel() instanceof ServerLevel yard)) return null;
		if (aim.state != GroundRcwsAim.GUIDING) {
			if (st.lockShip() != 0L) st.clearLock();
			if (st.lasing()) st.toggleLaser(yard);
		}
		Vec3 look = st.worldLook();
		if (look != null) aim.seed(GroundRcwsAim.yawDeg(look.x, look.y, look.z), GroundRcwsAim.pitchDeg(look.x, look.y, look.z));
		reload(st);
		return st;
	}

	private void reload(RcwsStationBlockEntity st) {
		if (st.gunAmmo() > 0 || reserve <= 0) {
			reloadUntil = -1;
			return;
		}
		long now = level.getGameTime();
		if (reloadUntil < 0) reloadUntil = now + RELOAD_TICKS;
		if (now >= reloadUntil) {
			int box = Math.min(RcwsStationBlockEntity.CANNON_BOX, reserve);
			if (st.loadGun(box)) reserve -= box;
			reloadUntil = -1;
		}
	}

	/** Commands the station along the (rate-limited) commanded direction; returns the barrel's error from {@code (wx, wy, wz)} (deg). */
	private double lay(RcwsStationBlockEntity st, double wx, double wy, double wz) {
		aim.slew(GroundRcwsAim.yawDeg(wx, wy, wz), GroundRcwsAim.pitchDeg(wx, wy, wz));
		st.aimWorld((ServerLevel) st.getLevel(), (float) aim.cmdYaw, (float) aim.cmdPitch, false);
		Vec3 look = st.worldLook();
		return look == null ? 180.0 : GroundRcwsAim.angleDeg(look.x, look.y, look.z, wx, wy, wz);
	}

	@Override
	public void aimAt(double[] worldPos, double[] velMps, double radius) {
		RcwsStationBlockEntity st = begin();
		if (st == null) return;
		if (aim.busy()) {
			missile(null, 0.0, 0L);
			return;
		}
		Vec3 m = st.worldMuzzle();
		if (m == null || worldPos == null) {
			sol = false;
			why = "炮口位置未知";
			return;
		}
		Object ship = VsPhysics.shipById(level, shipId);
		Vec3 own = GunPodCbc.shipVelPerTick(ship, m);
		double vx = velMps == null ? 0.0 : velMps[0] / 20.0, vy = velMps == null ? 0.0 : velMps[1] / 20.0, vz = velMps == null ? 0.0 : velMps[2] / 20.0;
		GunPodBallistics.Solution s = GunPodBallistics.lead(v3(m.x, m.y, m.z), v3(worldPos[0], worldPos[1], worldPos[2]), v3(vx, vy, vz),
				v3(own.x, own.y, own.z));
		double dx = worldPos[0] - m.x, dy = worldPos[1] - m.y, dz = worldPos[2] - m.z;
		range = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (s == null) {
			sol = false;
			why = "射程外";
		} else {
			sol = true;
			flightTicks = s.ticks();
			why = "ready";
			dx = s.dir().x();
			dy = s.dir().y();
			dz = s.dir().z();
		}
		aimErr = lay(st, dx, dy, dz);
		tol = GroundRcwsAim.tolerance(range, radius);
	}

	@Override
	public void hold() {
		RcwsStationBlockEntity st = begin();
		if (st == null) return;
		if (aim.busy()) {
			missile(null, 0.0, 0L);
			return;
		}
		sol = false;
		why = "行军";
		if (Double.isNaN(hullHeading)) return;
		lay(st, Math.sin(hullHeading), 0.0, Math.cos(hullHeading));
	}

	@Override
	public boolean ready() {
		RcwsStationBlockEntity st = station();
		return st != null && sol && !aim.busy() && aimErr <= tol && st.gunAmmo() > 0 && st.gunLeft() == 0 && !occupied(st);
	}

	@Override
	public boolean fire() {
		RcwsStationBlockEntity st = station();
		if (st == null || !ready() || !(st.getLevel() instanceof ServerLevel yard)) return false;
		Vec3 m = st.worldMuzzle(), look = st.worldLook();
		if (m == null || look == null) return false;
		// friend in the line (a mate's hull, an allied ship): hold (the planner's lane rule covers the platoon; this covers the rest)
		WorldShipRayHit hit = WorldShipRayClip.clip(level, m, m.add(look.normalize().scale(Math.max(8.0, range))), shipId);
		if (hit != null && hit.shipId() > 0 && hit.shipId() != shipId
				&& (IffRegistry.isFriend(level, shipId, hit.shipId()) || TaovAllyIff.isSameTeamOrAlly(level, shipId, hit.shipId()))) {
			why = "射线上是友船";
			return false;
		}
		int before = st.gunAmmo();
		st.fireGun(yard, null);
		return st.gunAmmo() < before;
	}

	@Override
	public int ammo() {
		RcwsStationBlockEntity st = station();
		return (st == null ? 0 : st.gunAmmo()) + reserve;
	}

	@Override
	public double aimError() {
		return aimErr;
	}

	@Override
	public String blockReason() {
		return why;
	}

	@Override
	public double heading() {
		RcwsStationBlockEntity st = station();
		Vec3 look = st == null ? null : st.worldLook();
		if (look == null || Math.hypot(look.x, look.z) < 1.0e-6) return Double.NaN;
		return Math.atan2(look.x, look.z);
	}

	@Override
	public int missiles() {
		RcwsStationBlockEntity st = station();
		return st == null ? 0 : st.heatAmmo();
	}

	@Override
	public boolean missileReady() {
		RcwsStationBlockEntity st = station();
		return st != null && aim.ready(level.getGameTime(), st.heatAmmo()) && !occupied(st);
	}

	@Override
	public boolean missileBusy() {
		return aim.busy();
	}

	@Override
	public boolean missile(double[] pos, double radius, long targetId) {
		long now = level.getGameTime();
		RcwsStationBlockEntity st = station();
		if (st == null || !(st.getLevel() instanceof ServerLevel yard)) {
			if (aim.state == GroundRcwsAim.AIMING) aim.lockFailed(now);
			else if (aim.state == GroundRcwsAim.GUIDING) aim.end(now);
			return false;
		}
		if (occupied(st)) {
			// the player's now; a missile already away flies on (lock mode homes by itself)
			if (aim.state == GroundRcwsAim.AIMING) aim.lockFailed(now);
			else if (aim.state == GroundRcwsAim.GUIDING) aim.end(now);
			why = "玩家在操作武器站";
			return false;
		}
		if (aim.state == GroundRcwsAim.IDLE) {
			if (pos == null || !aim.ready(now, st.heatAmmo())) return false;
			aim.start(now, targetId);
			if (st.lockShip() != 0L) st.clearLock();
			if (st.lasing()) st.toggleLaser(yard);
		}
		Vec3 look = st.worldLook();
		if (look != null) aim.seed(GroundRcwsAim.yawDeg(look.x, look.y, look.z), GroundRcwsAim.pitchDeg(look.x, look.y, look.z));
		if (aim.state == GroundRcwsAim.AIMING) {
			if (pos == null || targetId != aim.jobTarget) {
				aim.lockFailed(now);
				st.clearLock();
				return false;
			}
			Vec3 m = st.worldMuzzle();
			if (m == null) return false;
			double dx = pos[0] - m.x, dy = pos[1] - m.y, dz = pos[2] - m.z;
			range = Math.sqrt(dx * dx + dy * dy + dz * dz);
			aimErr = lay(st, dx, dy, dz);
			why = "导弹：瞄准";
			if (aimErr <= aim.lockTol && range <= LOCK_RANGE) {
				st.lockAlongSight(yard);
				if (st.lockShip() == targetId) {
					int before = st.heatAmmo();
					st.fireHeat(yard, null);
					if (st.heatAmmo() < before) {
						aim.launched(now, range);
						why = "导弹：制导";
						return true;
					}
				} else if (st.lockShip() != 0L) {
					st.clearLock();   // the barrel ray met another hull first (a mate, a boat in between): not that one
				}
			}
			if (aim.aimTimedOut(now)) {
				aim.lockFailed(now);
				st.clearLock();
				why = "导弹：锁不上";
			}
			return false;
		}
		if (aim.state == GroundRcwsAim.GUIDING) {
			// the lock steers the station (steer() points the optic at the lock point on every aimWorld); the missile homes by itself
			st.aimWorld(yard, (float) aim.cmdYaw, (float) aim.cmdPitch, false);
			if (aim.guideDone(now)) {
				aim.end(now);
				st.clearLock();
				aim.cmdYaw = Double.NaN;   // re-seed from where the lock left the barrel
				aim.cmdPitch = Double.NaN;
			}
		}
		return false;
	}

}
