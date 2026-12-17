package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.AiHeliRotor;
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.vs2.KinematicShipVelocity;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * One helicopter flown by the attack-helicopter AI (HA-1). TAOV's ai_flight is a fixed-wing law (user 10-25: the old helicopters were
 * "非常僵硬"), so the hull is held static and posed every tick from {@link HeliBody} (VS2ShipOps.teleportKinematic, KinematicShipVelocity:
 * what AcePilot does through a figure), TAOV muted as {@link TaovPilotOwner#PROGRAM} with its flight ticket kept (AiFarKeep). Senses
 * targets (GaSense / HeliSense, every SCAN_EVERY ticks), {@link HeliPlanner#plan}, steps the body, poses the hull, fires the virtual
 * weapons: the fixed gun down the nose (AiNoseGun, continuous), AGMs (HeliWeapons.agm, salvo of two SALVO_GAP ticks apart, AGM_ROUNDS),
 * short-range AAMs (TacWeapons.missile, AAM_ROUNDS refilled AAM_REFILL s after the last), pod rockets (GaWeapons.rocket), flares.
 * Back to physics (static off, the body's velocity handed over) when released: off the list, gone, rotors or ai_flight shot off
 * ({@link #dead}), server stop. Top-level class.
 */
public final class HeliPilot {
	static final int AGM_ROUNDS = 16, SALVO_GAP = 20, AAM_ROUNDS = 4, ROCKET_EVERY = 3, SCAN_EVERY = 10, LOS_EVERY = 5, LOG_KEEP = 24;
	/** Resync the body from the hull when they drift this far apart (m: something else moved it); never closer than FLOOR_CLEAR m over the ground. */
	static final double RESYNC = 24, FLOOR_CLEAR = 6, AAM_REFILL = 60, SECOND_MAX = 1000;

	final long shipId;
	final int kind;
	final HeliMemory memory = new HeliMemory();
	final AiNoseGun gun = new AiNoseGun();
	final ArrayDeque<String> log = new ArrayDeque<>();
	HeliBody body;
	int agm, aam;
	double aamEmpty = -1;
	GaTarget target, air;
	List<GaTarget> seen = List.of();
	boolean los = true, dead, posed;
	long salvoAt = -1, lastRocket = Long.MIN_VALUE / 4, ticks;
	GaTarget salvoSecond;
	int side = 1, rotors;
	double span = 12;
	HeliCommand lastCmd;
	TacPicture last;
	long shotsAgm, shotsAam, rockets, gunRounds, flares;
	/** PL-014 R6: set only for a player-summoned friendly helicopter (HeliDriver.support); null for every other pilot. */
	GaSupport support;
	static final int LIFT=53;
	public com.yourname.radaraddon.campaign.AirTaxi taxi;
	private HeliOrder order;
	private HeliFlight flight=new HeliFlight();
	private TacV traffic=TacV.ZERO;
	private boolean guiding,onStation;
	public boolean transport(){return kind==LIFT;}
	public TacV waypoint(){return guiding?flight.waypoint():null;}
	public int eta(){
		return guiding && !flight.route.blocked && !flight.arrived && flight.remaining>=15 ?
			(int)Math.ceil(flight.remaining/(transport()?24:29)+5):0;
	}
	public boolean settled(long id){return order!=null && order.id()==id && (guiding && flight.arrived || onStation);}
	public String navigation(){return guiding?flight.phase+" "+Math.round(flight.remaining)+"m":"";}
	public void assign(HeliOrder next){
		if(next==null || order==null || next.id()!=order.id() || next.slot()!=order.slot() || next.count()!=order.count()){
			onStation=guiding=false;
			flight=new HeliFlight();
		}
		order=next;
	}
	public boolean carrying;
	public void occupied(boolean aboard){
		carrying=aboard;
		if(support!=null)support.passengers=aboard;
	}


	HeliPilot(long shipId, int kind) {
		this.shipId = shipId;
		this.kind = kind;
		agm = kind == HeliPlanner.KIND_AGM ? AGM_ROUNDS : 0;
		aam = kind == HeliPlanner.KIND_AA ? AAM_ROUNDS : 0;
		gun.continuous(true);
	}

	void tick(ServerLevel l, Object ship) {
		ticks++;
		long now = l.getGameTime();
		double t = now / 20.0;
		Vec3 wp = VsPhysics.worldPos(ship);
		if (wp == null) return;
		rotors = AiHeliRotor.keep(l, ship, shipId); // the old brain spun the rotors every tick; it stands down now
		if (rotors == 0 || TaovAirFlightBridge.flightParams(l, ship) == null) {
			dead = true;
			return;
		}
		if (body == null || wp.distanceTo(vec(body.pos)) > RESYNC) {
			Vec3 v = VsPhysics.pointVelocity(ship, wp);
			Vector3d n = rotation(ship).transform(new Vector3d(0, 0, 1));
			body = new HeliBody(TacSense.v(wp), TacSense.v(v), Math.atan2(n.x, n.z), Math.asin(Math.max(-1, Math.min(1, n.y))));
			flight=new HeliFlight();
			if (ticks > 1) note(l, "船体被移动，重新同步");
		}
		if (!posed || ticks % 20 == 0) {
			VsPhysics.setStatic(ship, true);
			if (!posed) note(l, "接管：船体静止，按直升机模型逐 tick 摆位");
			posed = true;
		}
		TaovAirFlightBridge.tickHoverYaw(l, ship, TaovPilotOwner.PROGRAM, 0.0); // TAOV muted, our lease kept
		if (ticks % 5 == 1) AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship)); // physics terrain ahead (AiFarKeep.terrain)
		Vec3 own = vec(body.pos);
		if(order!=null && order.until()<now)assign(null);
		boolean assigned=order!=null && (support==null || support.canStrike());
		if(assigned && body.pos.sub(order.destination(false)).flat().len()>48)onStation=false;
		if(transport() || assigned && !onStation){
			seen=List.of();air=null;target=null;
		} else {
		if (ticks % SCAN_EVERY == 1) {
			seen = com.yourname.radaraddon.campaign.CampaignAiPilots.flies(shipId) ? HeliSense.campaign(l, shipId, own)
					: support != null ? GaSupport.scan(l, ship, shipId, own, support) : GaSense.scan(l, ship, shipId, own);
			air = kind == HeliPlanner.KIND_AA ? HeliSense.air(l, ship, shipId, own) : null;
		} else if (air != null) air = GaSense.now(l, air, own);
		pick(l, own);
		}
		if (target == null) los = true;
		else if (ticks % LOS_EVERY == 0) los = GaSense.clear(l, own, target.pos);
		if (kind == HeliPlanner.KIND_AA && aam == 0) {
			if (aamEmpty < 0) aamEmpty = t;
			else if (t - aamEmpty >= AAM_REFILL) {
				aam = AAM_ROUNDS;
				aamEmpty = -1;
				note(l, "补满空空导弹");
			}
		}
		HeliPicture p = picture(l, ship, t);
		HeliMode was = memory.mode;
		HeliCommand c = HeliPlanner.plan(p, memory);
		HeliOrder leg=assigned?order:null;
		if(support!=null && (support.returning() || transport()) && leg==null)
			leg=new HeliOrder(support.returning()?-2:-3,support.centre(),support.returning()?"返航":"待命",0,1,0,Double.NaN,30,now);
		if(leg==null && c.mode==HeliMode.PATROL && !transport()){
			TacV orbit=body.pos.add(c.vel.flat().unit().scale(120));
			leg=new HeliOrder(-5,orbit,"巡逻",0,1,0,Double.NaN,HeliPlanner.PATROL_SPEED,now);
		}
		boolean guided=leg!=null && c.mode!=HeliMode.EVADE &&
			(!onStation || c.mode==HeliMode.PATROL || c.mode==HeliMode.FLOOR || c.mode==HeliMode.SEPARATE);
		if(guided){
			HeliSpace space=HeliSpace.of(l);
			flight.update(leg,p,space,now,transport(),flight.planning(now,leg) && space.reserve(),traffic,c);
			if(assigned && !transport() && flight.arrived)onStation=true;
		}else if(guiding)flight=new HeliFlight();
		guiding=guided;
		if(!transport() && !guided){
			aimGun(ship, c);
			aimRockets(l, ship, c);
		}
		if (c.mode != was) note(l, c.mode.label + "：" + c.why);
		if(transport())body.step(c.vel,c.yaw,c.pitch,true);
		else body.step(c.vel, c.yaw, c.pitch);
		double floor = TacSense.ground(l, body.pos.x, body.pos.z) + (transport()?1.0:FLOOR_CLEAR);
		if (body.pos.y < floor) {
			body.pos = new TacV(body.pos.x, floor, body.pos.z);
			if (body.vel.y < 0) body.vel = new TacV(body.vel.x, 0, body.vel.z);
		}
		Quaterniond q = new Quaterniond().rotationY(body.yaw).rotateX(-body.pitch).rotateZ(body.roll);
		Vec3 vel = vec(body.vel);
		VS2ShipOps.teleportKinematic(l, ship, vec(body.pos), q, vel);
		KinematicShipVelocity.put(shipId, vel);
		if(!transport() && !guided)fire(l, ship, c, now);
		lastCmd = c;
	}

	private HeliPicture picture(ServerLevel l, Object ship, double t) {
		HeliPicture p = new HeliPicture();
		p.t = t;
		p.pos = body.pos;
		p.vel = body.vel;
		p.yaw = body.yaw;
		p.pitch = body.pitch;
		p.agl = body.pos.y - TacSense.ground(l, body.pos.x, body.pos.z);
		double least = p.agl;
		for (int s = 1; s <= (int) HeliPlanner.LOOK; s++) {
			TacV at = body.pos.add(body.vel.scale(s));
			least = Math.min(least, at.y - TacSense.ground(l, at.x, at.z));
		}
		p.aglAhead = least;
		p.kind = kind;
		p.hasTarget = target != null;
		if (target != null) {
			p.tpos = TacSense.v(target.pos);
			p.tvel = TacSense.v(target.vel);
			p.tSpan = span;
            p.landTarget=overLand(l,target);
		}
		p.los = los;
		p.agm = agm;
		p.aam = aam;
		p.hasAir = air != null;
		if (air != null) {
			p.apos = TacSense.v(air.pos);
			p.avel = TacSense.v(air.vel);
		}
		TacPicture tp = new TacPicture();
		tp.pos = body.pos;
		tp.vel = body.vel;
		if (ticks % TacSense.THREAT_EVERY == 0 || last == null) {
			traffic=HeliSpace.of(l).traffic(shipId,target==null?0L:target.shipId,TacSense.radius(ship),tp);
			TacSense.threat(l, shipId, tp);
		} else {
			if (last.hasNear) {
				tp.hasNear = true;
				tp.npos = last.npos.add(last.nvel.scale(1 / 20.0));
				tp.nvel = last.nvel;
				tp.nearGap = last.nearGap;
			}
			if (last.hasThreat) {
				tp.hasThreat = true;
				tp.mpos = last.mpos.add(last.mvel.scale(1 / 20.0));
				tp.mvel = last.mvel;
			}
		}
		last = tp;
		p.hasThreat = tp.hasThreat;
		p.mpos = tp.mpos;
		p.mvel = tp.mvel;
		p.hasNear = tp.hasNear;
		p.npos = tp.npos;
		p.nvel = tp.nvel;
		p.nearGap = tp.nearGap;
		return p;
	}

	/** Holds the target while it is still seen; rseji-rk takes the nearest player first ("玩家仇恨优先"), the others VS hulls only. */
	private void pick(ServerLevel l, Vec3 own) {
		GaTarget want = null;
        if (com.yourname.radaraddon.campaign.CampaignAiPilots.flies(shipId)) {
            for (GaTarget g : seen) {
                if (want == null) want = g;
                if (target != null && g.same(target)) { want = g; break; }
            }
            target = HeliSense.now(l, shipId, want, own);
            span = HeliSense.span(l, target);
            return;
        }
		boolean players = kind == HeliPlanner.KIND_RK;
		for (GaTarget g : seen) if (players && g.shipId <= 0 && (want == null || g.dist < want.dist)) want = g;
		if (want == null) {
			for (GaTarget g : seen) {
				if (g.shipId <= 0) continue;
				if (target != null && g.same(target)) {
					want = g;
					break;
				}
				if (want == null) want = g;
			}
		}
		if (want != null && !want.same(target)) {
			note(l, "攻击目标 " + want.label() + "，" + Math.round(want.dist) + " m");
			span = HeliSense.span(l, want);
		}
		target = GaSense.now(l, want, own);
	}

    private static boolean overLand(ServerLevel level,GaTarget g){
        if(g.shipId<=0)return true;
        // VS also represents tanks. Check the surface below the contact without loading new chunks.
        var at=net.minecraft.core.BlockPos.containing(g.pos);
        var chunk=level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        if(chunk==null)return false;
        int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                at.getX()&15,at.getZ()&15);
        return y>=level.getMinBuildHeight() && chunk.getFluidState(at.atY(y)).isEmpty();
    }

    /** The planner chooses a run; the real muzzle/ballistics choose the nose attitude and the firing cone. */
    private void aimGun(Object ship, HeliCommand c) {
        GaTarget g=c.mode==HeliMode.AIR?air:target;
        if(c.gunAim==null||g==null)return;
        if(c.mode!=HeliMode.AIR && !los){c.fireGun=false;return;}
        Vec3 nose=vec(body.nose());
        Vec3 d=GaWeapons.gunLay(ship,nose,g.pos,g.vel,Math.PI);
        double range=g.pos.distanceTo(vec(body.pos));
        double max=c.mode==HeliMode.AIR?HeliPlanner.GUN_AIR:c.mode==HeliMode.RUN?HeliPlanner.GUN_RUN:HeliPlanner.GUN_HOVER;
        c.fireGun=d!=null&&range>=HeliPlanner.GUN_MIN&&range<=max&&nose.dot(d)>=Math.cos(HeliPlanner.GUN_CONE);
        // The rocket variant must keep its rocket run's attitude; its cannon still obeys the real cone.
        if(d!=null&&kind!=HeliPlanner.KIND_RK){c.yaw=Math.atan2(d.x,d.z);c.pitch=Math.atan2(d.y,Math.hypot(d.x,d.z));}
    }

	private void aimRockets(ServerLevel level, Object ship, HeliCommand c) {
		if (kind != HeliPlanner.KIND_RK || c.rocketAim == null || target == null) return;
		Vec3 nose = vec(body.nose());
		Vec3 d = HeliWeapons.rocketLay(level,ship,vec(body.pos),nose,target,-side);
		double r = target.pos.distanceTo(vec(body.pos));
		c.fireRockets = d != null && r >= HeliPlanner.ROCKET_MIN
				&& r <= (c.mode == HeliMode.RUN ? HeliPlanner.ROCKET_RUN : HeliPlanner.ROCKET_HOVER)
				&& nose.dot(d) >= Math.cos(HeliPlanner.ROCKET_CONE);
		if (d != null) { c.yaw = Math.atan2(d.x,d.z); c.pitch = Math.atan2(d.y,Math.hypot(d.x,d.z)); }
	}

	private void fire(ServerLevel l, Object ship, HeliCommand c, long now) {
		Vec3 own = vec(body.pos), nose = vec(body.nose());
		if (c.fireAgm && agm > 0 && target != null) {
			GaTarget second = target;
			for (GaTarget g : seen) {
				if (g.shipId > 0 && !g.same(target) && g.dist <= SECOND_MAX) {
					second = g;
					break;
				}
			}
			if (fireAgm(l, ship, target)) {
				salvoSecond = second;
				salvoAt = now + SALVO_GAP;
			}
		}
		if (salvoAt >= 0 && now >= salvoAt) {
			salvoAt = -1;
			if (agm > 0) fireAgm(l, ship, HeliSense.now(l, shipId, salvoSecond, own));
		}
		if (c.fireAam && aam > 0 && air != null && TacWeapons.missile(l, ship, shipId, air.shipId, own, nose, air.pos, true)) {
			aam--;
			shotsAam++;
			note(l, "发射空空导弹 → 船" + air.shipId + "，" + Math.round(air.dist) + " m，剩 " + aam);
		}
		if (c.fireRockets && c.rocketAim != null && now - lastRocket >= ROCKET_EVERY) {
			side = -side;
			if (HeliWeapons.rocket(l, ship, own, nose, target, side)) {
				lastRocket = now;
				rockets++;
			}
		}
		GaTarget gunTarget = c.mode == HeliMode.AIR ? air : target;
        Vec3 lay = c.fireGun && gunTarget != null ? GaWeapons.gunLay(ship, nose, gunTarget.pos, gunTarget.vel, HeliPlanner.GUN_CONE) : null;
        gun.lay(lay);
        if (c.fireGun && c.gunAim != null && lay != null) gunRounds += TacWeapons.gun(gun, l, ship, shipId, vec(c.gunAim));
		else gun.rest();
		if (c.flare) {
			TacWeapons.flares(l, ship, shipId, own, nose);
			flares++;
		}
	}

	private boolean fireAgm(ServerLevel l, Object ship, GaTarget t) {
		if (t == null || !HeliWeapons.agm(l, ship, shipId, t)) return false;
		agm--;
		shotsAgm++;
		note(l, "发射 AGM → " + t.label() + "，" + Math.round(t.dist) + " m，剩 " + agm);
		return true;
	}

	/** Back to physics: static off, the body's velocity handed over (a shot-off rotor falls), TAOV's lease released. */
	void release(ServerLevel l, Object ship, String why) {
		if(taxi!=null)taxi.close(l,this);
		if (ship != null) {
			if (posed) {
				VsPhysics.setStatic(ship, false);
				if (body != null) {
					Quaterniond q = new Quaterniond().rotationY(body.yaw).rotateX(-body.pitch).rotateZ(body.roll);
					VS2ShipOps.teleportKinematic(l, ship, vec(body.pos), q, vec(body.vel));
				}
			}
			TaovAirFlightBridge.release(l, ship, TaovPilotOwner.PROGRAM);
		}
		KinematicShipVelocity.remove(shipId);
		posed = false;
		gun.rest();
		note(l, "交还物理与 TAOV：" + why);
	}

	private static Quaterniond rotation(Object ship) {
		Quaterniond q = VsPhysics.rotation(ship);
		return q == null ? new Quaterniond() : q;
	}

	private static Vec3 vec(TacV v) {
		return new Vec3(v.x, v.y, v.z);
	}

	private void note(ServerLevel l, String line) {
		log.addLast(l.getGameTime() + " " + line);
		while (log.size() > LOG_KEEP) log.removeFirst();
		RadarAddonMod.LOGGER.debug("Attack helicopter ship {}: {}", shipId, line);
	}

	static String kindLabel(int kind) {
		return switch (kind) {
			case LIFT -> "CH-53 运输";
			case HeliPlanner.KIND_AGM -> "AGM 型";
			case HeliPlanner.KIND_AA -> "防空型";
			case HeliPlanner.KIND_RK -> "火箭型";
			default -> "机炮型";
		};
	}

	List<String> describe() {
		List<String> out = new ArrayList<>();
		HeliCommand c = lastCmd;
		if(guiding)out.add("  "+navigation()+" · 航线恢复 "+flight.recoveries);
		out.add("船" + shipId + "（" + kindLabel(kind) + "）：" + (c == null ? "未开始" : c.mode.label + "（" + c.why + "）") + "，阶段 " + memory.phase.label
				+ "，已通场 " + memory.passes + " 轮" + (kind == HeliPlanner.KIND_AGM ? "、跃升 " + memory.popups + " 次" : "") + "，旋翼 " + rotors);
		out.add("  目标 " + (target == null ? "无" : target.label() + " " + Math.round(target.dist) + " m" + (los ? "" : "（视线被挡）"))
				+ (air == null ? "" : "，空中目标 船" + air.shipId + " " + Math.round(air.dist) + " m")
				+ (kind == HeliPlanner.KIND_AGM ? "，AGM " + agm + "/" + AGM_ROUNDS : "") + (kind == HeliPlanner.KIND_AA ? "，空空导弹 " + aam + "/" + AAM_ROUNDS : "")
				+ "；累计 AGM " + shotsAgm + " 空空 " + shotsAam + " 火箭 " + rockets + " 炮弹 " + gunRounds + " 干扰 " + flares);
		if (body != null) out.add("  速度 " + Math.round(body.vel.len()) + " m/s，航向 " + Math.round(Math.toDegrees(body.yaw)) + "°，俯仰 "
				+ Math.round(Math.toDegrees(body.pitch)) + "°，横滚 " + Math.round(Math.toDegrees(body.roll)) + "°");
		for (String s : log) out.add("  " + s);
		return out;
	}
}
