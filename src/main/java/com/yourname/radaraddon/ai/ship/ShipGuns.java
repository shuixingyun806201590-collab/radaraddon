package com.yourname.radaraddon.ai.ship;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.firecontrol.FireControlSolution;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The real guns of one hull the ship AI flies (SH-3): every ROSTER_EVERY ticks the hull's loaded shipyard chunks are walked for the guns
 * TAOV's cannon duck names (ShipGunCollector: CBC cannon mounts, TAOV structure turrets, our ordinance_tel); every tick with a target each
 * gun is laid on its own ballistic solution (FireControlSolver.solveCbc from its muzzle with what its breech holds: gun velocity in
 * blocks/tick, target velocity in m/s, the 10-29 lead convention) turned into ship-frame TAOV angles (ShipGunMath), and fired when laid,
 * loaded, reloaded and no protected hull is near its line (ShipTargetPolicy.friendInLine). Without a target, or without leave to fire
 * (rules of engagement), the guns are left alone. Server thread, server-authoritative; TAOV's own controller on the same mount would
 * write the same interfaces earlier in the tick (block entity tick), so this layer's command stands. Top-level class.
 */
public final class ShipGuns {
	static final long ROSTER_EVERY = 100;

	final List<ShipGunAccess> guns = new ArrayList<>();
	/** Tick of the last roster walk; -1 = walk on the next tick. */
	private long rosterAt = -1;
	/** For the core's screen and /radar_ai ship show: guns found, with a round in the breech, laid on target; shots this session. */
	public int total, loaded, laid, shots;
	public String why = "";

	ShipGuns() {
	}

	public List<ShipGunAccess> list() {
		return guns;
	}

	/** One tick: lay and fire at {@code t} (null = nothing to shoot at); {@code ownVel} is the hull's velocity (m/s). */
	void tick(ServerLevel l, Object ship, long sid, ShipTarget t, Vec3 ownVel, long now, ShipTargetPolicy policy, boolean track) {
		if (rosterAt < 0 || now - rosterAt >= ROSTER_EVERY) roster(l, ship, sid, now);
		total = guns.size();
		loaded = 0;
		laid = 0;
		if (guns.isEmpty()) {
			why = "无炮";
			return;
		}
		if (t == null || !track) {
			for (ShipGunAccess g : guns) {
				g.probe(now);
				if (g.loaded()) loaded++;
				g.idle();
			}
			why = t == null ? "无目标" : "禁止开火";
			return;
		}
		Vec3 omega = VS2ReflectionHelper.getShipOmega(ship);
		double omegaYDeg = omega == null ? 0 : Math.toDegrees(omega.y);
		Vec3 gunVelPerTick = ownVel.scale(ShipGunMath.perTick(1.0));
		int fired = 0;
		String no = null;
		for (ShipGunAccess g : guns) {
			if (!g.assembled()) {
				g.why = "未组装";
				continue;
			}
			g.probe(now);
			boolean ready = g.loaded();
			if (ready) loaded++;
			Vec3 muzzle = g.muzzle(l);
			double charge = g.load == null ? FireControlSolver.DEFAULT_CHARGE : g.load.charge();
			double gravity = g.load == null ? FireControlSolver.DEFAULT_GRAVITY : g.load.gravity();
			double drag = g.load == null ? FireControlSolver.DEFAULT_DRAG : g.load.cd();
			boolean quadratic = g.load != null && g.load.solverQuadratic();
			int ticks = g.load == null ? FireControlSolver.MAX_FLIGHT_TICKS : g.load.flightTicksNavalFc();
			// solveCbc: gun velocity in blocks/tick (added to the muzzle velocity), target velocity in m/s (lead = vel * tof seconds)
			FireControlSolution s = FireControlSolver.solveCbc(muzzle, gunVelPerTick, t.pos, t.vel, charge, gravity, drag, quadratic, ticks);
			if (s == null || !s.ok()) {
				g.why = "无弹道解" + (s == null ? "" : "（" + s.failReason() + "）");
				g.idle();
				no = g.why;
				continue;
			}
			Vec3 dir = FireControlSolver.aimDirection(s.yawDeg(), s.pitchDeg());
			Vec3 local = VsPhysics.directionToLocal(ship, dir, false);
			if (local == null) local = dir;
			double yaw = ShipGunMath.yawDeg(local.x, local.z), pitch = ShipGunMath.pitchDeg(local.x, local.y, local.z);
			g.lay(yaw, pitch, omegaYDeg);
			boolean on = g.onTarget();
			if (on) laid++;
			if (!ready) {
				g.why = "空膛";
				no = g.why;
				continue;
			}
			if (!on) {
				g.why = "转向中";
				no = g.why;
				continue;
			}
			if (policy.friendInLine(l, sid, muzzle, s.leadTarget(), t.shipId)) {
				g.why = "射线上有友军";
				no = g.why;
				continue;
			}
			double since = (now - g.lastFire) / 20.0;
			if (since < g.reloadS()) {
				g.why = "装填间隔";
				no = g.why;
				continue;
			}
			if (g.fire(now)) {
				fired++;
				shots++;
				g.why = "开火";
			}
		}
		why = fired > 0 ? "开火 ×" + fired + " → " + t.label() + " " + Math.round(t.dist) + " m" : no == null ? "就绪" : no;
	}

	/** Walk the hull's loaded shipyard chunks for guns; keeps the objects of guns still there (their last shot and command). */
	void roster(ServerLevel l, Object ship, long sid, long now) {
		rosterAt = now;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) return;
		ShipGunCollector c = new ShipGunCollector(l, sid);
		ExistingBlockEntities.forEachBox(l, (int) Math.floor(yard.minX) - 1, (int) Math.floor(yard.minY) - 1, (int) Math.floor(yard.minZ) - 1,
				(int) Math.ceil(yard.maxX) + 1, (int) Math.ceil(yard.maxY) + 1, (int) Math.ceil(yard.maxZ) + 1, c);
		List<ShipGunAccess> next = new ArrayList<>();
		for (int i = 0; i < c.found.size(); i++) {
			BlockEntity be = c.found.get(i);
			ShipGunAccess kept = null;
			for (ShipGunAccess g : guns) {
				if (g.pos.equals(be.getBlockPos()) && g.gun == be) {
					kept = g;
					break;
				}
			}
			next.add(kept != null ? kept : new ShipGunAccess((ICannonAccess) be, be.getBlockPos(), c.kinds.get(i)));
		}
		for (ShipGunAccess g : guns) if (!next.contains(g) && !g.gone()) g.idle();
		guns.clear();
		guns.addAll(next);
	}

	/** Let every gun go (nothing driven any more). */
	void release() {
		for (ShipGunAccess g : guns) if (!g.gone()) g.idle();
		guns.clear();
		total = loaded = laid = 0;
	}

	public String describe() {
		StringBuilder b = new StringBuilder();
		b.append(total).append(" 门（装填 ").append(loaded).append("，已瞄准 ").append(laid).append("，本局 ").append(shots).append(" 发）");
		for (ShipGunAccess g : guns) b.append("；").append(g.kindLabel()).append('@').append(g.pos.toShortString()).append(' ').append(g.why);
		return b.toString();
	}
}
