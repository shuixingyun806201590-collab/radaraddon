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
 * targets independently of navigation. HeliStores owns physical racks and HeliCombat owns trigger state.
 */
public final class HeliPilot {
    static final int SCAN_EVERY=10, LOG_KEEP=24;
    static final double RESYNC=24, FLOOR_CLEAR=6;
    final HeliStores stores=new HeliStores();
    final HeliCombat combat=new HeliCombat();
    final HeliMission mission=new HeliMission();
    Vec3 location(){return vec(body.pos);}
    Vec3 nose(){return vec(body.nose());}
    public boolean supplyAt(ServerLevel l,com.yourname.radaraddon.radionet.AirSupportSortie s,java.util.UUID base){
        return !transport() && base!=null && mission.start(l,this,s,base);
    }
    public boolean servicing(java.util.UUID base){
        return base!=null && mission.park && base.equals(mission.base) &&
                (mission.state==HeliMission.INBOUND || mission.state==HeliMission.SERVICE || mission.state==HeliMission.PARK);
    }
    /** Unloaded ground encounters share the real magazines. Live locks always take priority. */
    boolean seekingSight(long now){
        return Double.isNaN(memory.blockedSince) || now/20.0-memory.blockedSince<12;
    }
    public boolean remoteReady(){
        return !dead && !transport() && body!=null && stores.initialized && support!=null && support.canStrike()
                && !support.setup && !mission.hold && mission.state==HeliMission.STATION
                && mission.focus==null && target==null && combat.tracked==null;
    }
    public boolean remoteShot(boolean vehicle){
        if(!remoteReady())return false;
        HeliRack r=null;
        if(vehicle){
            r=stores.next(HeliPlanner.KIND_AGM,0,shipId);
            if(r==null)r=stores.next(HeliPlanner.KIND_TV,0,shipId);
            if(r==null)r=stores.next(HeliPlanner.KIND_KH,0,shipId);
        }
        if(r==null)r=stores.next(HeliPlanner.KIND_RK,-combat.side,shipId);
        if(r!=null){
            if(!stores.consume(r))return false;
            if(r.type==HeliPlanner.KIND_RK){combat.side=r.side;rockets++;}
            else shotsAgm++;
            return true;
        }
        gunRounds+=8;
        return true;
    }
    public boolean needsRepair(Object ship){return stores.damaged(ship);}
    public long outstandingService(){return mission.outstanding();}
    public boolean repairPaid(){return mission.paidRepair();}
    public long paidUntil(long now){
        return outstandingService()>0?outstandingService():
                mission.state==HeliMission.PARK || mission.state==HeliMission.OUTBOUND?now:0;
    }
    public boolean parked(){return mission.state==HeliMission.PARK;}
    public boolean parkAt(Vec3 pad){
        if(transport() || mission.state==HeliMission.SERVICE || pad==null || !Double.isFinite(pad.lengthSqr()))return false;
        mission.focus=null;mission.state=HeliMission.PARK;mission.fly(pad,true,"驻留");return true;
    }
    public void returnTo(Vec3 at,boolean hold){mission.resume(at,hold);}
    public boolean rebuilding(){return mission.state==HeliMission.SERVICE && mission.repair;}
    private final CityStrike strike=new CityStrike();
	final long shipId;
	final int kind;
	final HeliMemory memory = new HeliMemory();
	final AiNoseGun gun = new AiNoseGun(com.yourname.radaraddon.cannon.AircraftCannonProfile.ROTARY_20);
	final ArrayDeque<String> log = new ArrayDeque<>();
	HeliBody body;
	int agm, aam;

	GaTarget target, air;
	List<GaTarget> seen = List.of();
	boolean los = true, dead, posed;
	long ticks;

	int rotors;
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
		if(next!=null && (order==null || next.id()!=order.id()) && !transport()
                && mission.state==HeliMission.STATION && mission.focus==null)mission.leg=null;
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
		gun.virtual(true);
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
		HeliOrder leg=order!=null && (support==null || support.canStrike())?order:null;

        if(!transport()){
            if(!stores.initialized && (ticks==1 || ticks%20==0))stores.scan(l,ship,shipId,kind);
            if(ticks%20==0)stores.verify(shipId);
            mission.tick(l,this,flight.arrived,now);
            if(mission.leg!=null)leg=mission.leg;
            if(mission.focus!=null)leg=null;
            if(leg!=null && body.pos.sub(leg.destination(false)).flat().len()>48)onStation=false;
            agm=stores.rounds(HeliPlanner.KIND_AGM)+stores.rounds(HeliPlanner.KIND_TV)+stores.rounds(HeliPlanner.KIND_KH);
            aam=stores.rounds(HeliPlanner.KIND_AA);
            boolean travelling=leg!=null && (!onStation || !flight.arrived ||
                    body.pos.sub(leg.destination(false)).flat().len()>=18);
            boolean silent=mission.state!=HeliMission.STATION || mission.hold && travelling
                    || support!=null && (support.returning() || support.setup);
            if(ticks%SCAN_EVERY==1 && mission.state==HeliMission.STATION)seen=HeliContacts.scan(l,this,ship,own);
            if(silent){target=null;air=null;if(mission.state!=HeliMission.STATION)seen=List.of();}
            else {
                if(ticks%SCAN_EVERY==1 || mission.focus!=null && !mission.focus.same(target))
                    target=HeliContacts.choose(l,this,own,travelling?leg:null);
                target=HeliContacts.refresh(l,this,own,target);
            if(ticks%SCAN_EVERY==1)strike.update(l,shipId,support!=null);
            if(!travelling && mission.focus==null && !transport() && strike.board!=null
                    && (target==null || !HeliContacts.flying(l,target) && !HeliContacts.playerHull(l,target)))target=strike.choose(l,shipId,own,true,target);
                los=HeliContacts.clear(l,own,target);
                if(!los && mission.focus!=null && (target==null || !seekingSight(now))){
                    mission.standby(own);leg=mission.leg;target=null;
                }
                air=target!=null && HeliContacts.flying(l,target)?target:null;
                if(target!=null && travelling && leg!=null && (!los || !HeliContacts.along(this,target,leg,air!=null))){
                    target=null;air=null;
                }
                if(ticks%SCAN_EVERY==1)span=HeliSense.span(l,target);
            }
        }else {seen=List.of();air=null;target=null;}
        HeliPicture p = picture(l, ship, t);
        if(!transport())p.podDirection=combat.sightPod(l,ship,this);
		HeliMode was = memory.mode;
		HeliCommand c = HeliPlanner.plan(p, memory);
		if(mission.focus!=null && target!=null && los && c.mode!=HeliMode.BREAK && target.dist>(air!=null?700:agm>0?850:550))
            leg=new HeliOrder(-120,TacSense.v(target.pos),"追击",0,1,0,Double.NaN,34,now);
		if(support!=null && (support.returning() || transport()) && leg==null)
			leg=new HeliOrder(support.returning()?-2:-3,support.centre(),support.returning()?"返航":"待命",0,1,0,Double.NaN,30,now);
		if(leg==null && c.mode==HeliMode.PATROL && !transport()){
			TacV orbit=body.pos.add(c.vel.flat().unit().scale(120));
			leg=new HeliOrder(-5,orbit,"巡逻",0,1,0,Double.NaN,HeliPlanner.PATROL_SPEED,now);
		}
		boolean guided=leg!=null && c.mode!=HeliMode.EVADE &&
            !(!p.los && (c.mode==HeliMode.POPUP || c.mode==HeliMode.MASK)) &&
			(mission.leg!=null || mission.focus!=null || !onStation || c.mode==HeliMode.PATROL || c.mode==HeliMode.FLOOR || c.mode==HeliMode.SEPARATE);
		if(guided){
			HeliSpace space=HeliSpace.of(l);
			flight.update(leg,p,space,now,transport(),flight.planning(now,leg) && space.reserve(),traffic,c);
			if(!transport())onStation=flight.arrived;
		}else if(guiding)flight=new HeliFlight();
		guiding=guided;
		if(!transport())combat.aim(l,ship,this,c,guided && !flight.arrived && mission.focus==null);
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
		if(!transport())combat.release(l,ship,this,c,now);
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
		p.kind = transport()?kind:air!=null?HeliPlanner.KIND_AA:
                target!=null && target.shipId>0 && agm>0?HeliPlanner.KIND_AGM:
                stores.rounds(HeliPlanner.KIND_RK)>0?HeliPlanner.KIND_RK:HeliPlanner.KIND_GUN;
		p.hasTarget = target != null;
		if (target != null) {
			p.tpos = TacSense.v(target.pos);
			p.tvel = TacSense.v(target.vel);
			p.tSpan = span;
            p.landTarget=overLand(l,target);
		}
		p.los = los && (target==null || !target.same(combat.masked));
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

	/** Back to physics: static off, the body's velocity handed over (a shot-off rotor falls), TAOV's lease released. */
	void release(ServerLevel l, Object ship, String why) {
		combat.reset(l);
        if(ship!=null && !transport() && support==null)stores.save(shipId);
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
			case HeliPlanner.KIND_TV, HeliPlanner.KIND_KH -> "图像制导型";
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
				+ (kind == HeliPlanner.KIND_AGM ? "，AGM " + agm : "") + (kind == HeliPlanner.KIND_AA ? "，空空导弹 " + aam : "")
				+ "；累计 AGM " + shotsAgm + " 空空 " + shotsAam + " 火箭 " + rockets + " 炮弹 " + gunRounds + " 干扰 " + flares);
		if (body != null) out.add("  速度 " + Math.round(body.vel.len()) + " m/s，航向 " + Math.round(Math.toDegrees(body.yaw)) + "°，俯仰 "
				+ Math.round(Math.toDegrees(body.pitch)) + "°，横滚 " + Math.round(Math.toDegrees(body.roll)) + "°");
		for (String s : log) out.add("  " + s);
		return out;
	}
}
