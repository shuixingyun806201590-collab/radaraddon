package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.vs2.KinematicShipVelocity;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** One per wheel attachment. Physics publishes only existing immutable solver data, never reads the level. */
public final class AircraftLanding {
	private final AircraftImpactEvaluator evaluator = new AircraftImpactEvaluator();
	private final AtomicReference<LandingFrame> firstTouch = new AtomicReference<>();
	private volatile LandingFrame latest;
	private boolean loaded; // physics thread only
	private long lastTick = Long.MIN_VALUE, lastHull;
	private WheelVec previous;
	private boolean sliding, severe;

	public void publish(LandingFrame frame) {
		boolean now = frame.result().contacts() > 0 && frame.loadedGear() >= 0;
		if (now && !loaded) firstTouch.compareAndSet(null, frame);
		loaded = now;
		latest = frame;
	}

	public void reset() {
		evaluator.reset();
		previous = null;
		sliding = severe = false;
		firstTouch.set(null);
	}

	private static boolean eligibleSize(Object ship) {
		var bounds = VsPhysics.localBounds(ship);
		return bounds != null && Math.max(bounds.getXsize(), Math.max(bounds.getYsize(), bounds.getZsize()))
				<= AircraftImpactConfig.MAX_SPAN.get();
	}

	public static boolean campaignAircraft(com.yourname.radaraddon.campaign.CampaignUnit u) {
		return u != null && u.alive() && u.live()
				&& (u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.BOMBER || u.kind == CampaignKind.HELI);
	}

	private static void crash(ServerLevel level, Object ship, long id, LandingSurface surface, double sink, double threshold) {
		if (!AircraftImpactConfig.CRASH_ENABLED.get()) return;
		long other = surface.other();
		Object peer = other > 0 && other != id && sink > threshold ? VsPhysics.loadedShipById(level,other) : null;
		if (peer != null) {
			double mass = VsPhysics.inertiaMassOrNaN(peer);
			if (!(mass > 0 && mass <= AircraftImpactConfig.MASS.get()) || !eligibleSize(peer)
					|| !KinematicShipVelocity.has(other) && (VsPhysics.isStaticHeld(other) || VsPhysics.isStaticNow(peer))
					|| !CraftSessions.tracksDamage(level,other)) peer = null;
		}
		CraftSessions.lostHull(level,id,ship,surface.point());
		if (peer != null) CraftSessions.lostHull(level,other,peer,surface.point());
	}

	/** Owned by one flight session or campaign unit. Installed gear keeps its original physics observer. */
	public boolean tickFlight(ServerLevel level, Object ship, long id) {
		long tick = level.getGameTime();
		if (lastTick == tick && lastHull == id) return false;
		if (lastTick != tick - 1 || lastHull != id) reset();
		lastTick = tick;
		lastHull = id;
		var wheels = VsPhysics.wheelControllerIfPresent(ship);
		if (!AircraftImpactConfig.ENABLED.get() || !AircraftImpactConfig.CRASH_ENABLED.get()
				|| !KinematicShipVelocity.has(id) && (wheels != null && wheels.any(WheelKind::isGear)
					|| VsPhysics.isStaticHeld(id) || VsPhysics.isStaticNow(ship))
				|| VsPhysics.loadedShipById(level,id) != ship || !eligibleSize(ship)) {
			reset();
			return false;
		}
		var com = VsPhysics.worldPos(ship);
		var box = VsPhysics.worldBounds(ship);
		double kg = VsPhysics.inertiaMassOrNaN(ship);
		if (com == null || box == null || !(kg > 0 && kg <= AircraftImpactConfig.MASS.get())) {
			reset();
			return false;
		}
		var pos = BlockPos.containing(com);
		int top = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX(),pos.getZ());
		double agl = top == LoadedBlocks.NOT_LOADED ? 0 : box.minY - top;
		var curr = LandingSurface.wheel(VsPhysics.linearVelocity(ship));
		var prev = previous == null ? curr : previous;
		previous = curr;
		var limits = AircraftImpactConfig.limits();
		var hit = evaluator.armed() ? LandingSurface.sweep(level,id,box,com,limits.incoming(prev,curr),limits.bellyCrash()) : null;
		var result = evaluator.step(limits,prev,curr,hit == null ? WheelVec.UP : hit.normal(),
				hit == null ? WheelVec.ZERO : hit.velocity(),0,0,false,hit != null,false,true,true,agl,kg,.05);
		if (result != AircraftImpact.CRASH || hit == null || hit.water()) return false;
		crash(level,ship,id,hit,evaluator.sink(),limits.bellyCrash());
		return true;
	}

	private static boolean nearDeck(ServerLevel level, long id, net.minecraft.world.phys.AABB box) {
		for (Object candidate : VsPhysics.rayShips(level, new net.minecraft.world.phys.Vec3(box.minX, box.minY - 1, box.minZ),
				new net.minecraft.world.phys.Vec3(box.maxX, box.maxY, box.maxZ))) {
			if (VsPhysics.shipId(candidate) != id) return true;
		}
		return false;
	}

	public void tick(ServerLevel level, Object ship, long id, long tick) {
		if (tick == lastTick) return;
		if (lastTick != tick - 1) reset();
		lastTick = tick;
		LandingFrame f = firstTouch.getAndSet(null);
		if (f == null) f = latest;
		if (!AircraftImpactConfig.ENABLED.get() || f == null || System.nanoTime() - f.nanos() > WheelTuning.STALE_NANOS
				|| VsPhysics.isStaticHeld(id) || VsPhysics.isStaticNow(ship)) {
			reset();
			return;
		}
		WheelBodyState body = f.body();
		WheelSpec gear = null;
		for (WheelSpec spec : f.specs()) {
			if (spec.kind().isGear()) { gear = spec; break; }
		}
		if (gear == null || !body.com().finite() || !body.vel().finite() || !(body.mass() > 0)
				|| body.mass() > AircraftImpactConfig.MASS.get()) {
			reset();
			return;
		}
		BlockPos pos = BlockPos.containing(body.com().x, body.com().y, body.com().z);
		int top = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
		WheelVec curr = body.vel(), prev = previous == null ? curr : previous;
		previous = curr;
		ImpactLimits limits = AircraftImpactConfig.limits();
		if (!CraftSessions.tracksDamage(level,id)
				|| (evaluator.immunity() > 0 && !sliding)) {
			evaluator.step(limits, prev, curr, WheelVec.UP, WheelVec.ZERO, 0, 0, false, false,
					false, false, true, 0, body.mass(), 0.05);
			sliding = false;
			return;
		}
		var box = VsPhysics.worldBounds(ship);
		if (box == null || !eligibleSize(ship)) {
			reset();
			return;
		}
		WheelVec forward = body.dirToWorld(gear.forwardShip()), up = body.dirToWorld(WheelVec.UP);
		double pitch = Math.toDegrees(Math.asin(WheelTuning.clamp(forward.y, -1, 1)));
		double roll = Math.toDegrees(Math.atan2(forward.cross(up).y, up.y));
		double agl = top == LoadedBlocks.NOT_LOADED ? 0 : box.minY - top;
		int loadedIndex = f.loadedGear();
		boolean down = loadedIndex >= 0 ? f.specs()[loadedIndex].cmd().deployed() >= 1 : f.deployed();
		double threshold = down ? limits.crash() : limits.bellyCrash();
		LandingSurface surface = evaluator.armed() ? LandingSurface.sweep(level,id,box,LandingSurface.vec(body.com()),
				limits.incoming(prev,curr),threshold) : null;
		if (surface == null && loadedIndex >= 0) {
			surface = LandingSurface.wheelContact(level, id, f, loadedIndex);
			if (surface == null) { reset(); return; }
		} else if (surface == null && (sliding || agl <= 3 || nearDeck(level,id,box))) {
			surface = LandingSurface.hull(level,id,f,box);
		}
		if (surface != null && evaluator.armed()) {
			// The suspension can use a fallback mass. Never authorize damage based on that fallback.
			double kg = VsPhysics.inertiaMassOrNaN(ship);
			if (!(kg > 0 && kg <= limits.maxMass())) { reset(); return; }
		}
		WheelVec n = surface == null ? WheelVec.UP : surface.normal();
		WheelVec ground = surface == null ? WheelVec.ZERO : surface.velocity();
		AircraftImpact result = evaluator.step(limits, prev, curr, n, ground, pitch, roll, loadedIndex >= 0,
				surface != null, down, true, true, agl, body.mass(), 0.05);
		if (surface == null || evaluator.immunity() > AircraftImpactEvaluator.COOLDOWN) {
			sliding = false;
			return;
		}
		if (surface.water()) {
			if (result != AircraftImpact.NONE) sliding = true;
		} else if (result == AircraftImpact.BELLY_SLIDE) {
			sliding = true;
			severe = evaluator.severeSlide();
		} else if (result != AircraftImpact.NONE) {
			sliding = false;
			if (result == AircraftImpact.CRASH) {
				crash(level, ship, id, surface, evaluator.sink(), threshold);
			} else if (result == AircraftImpact.HARD_LANDING_DAMAGE && loadedIndex >= 0) {
				LandingEffects.damage(level, id, f, loadedIndex, evaluator.sink(), limits);
			} else {
				LandingEffects.touch(level, surface.point());
			}
		}
		if (sliding && (surface.water() || !down))
			LandingEffects.slide(level, ship, surface, curr, tick, severe);
		else sliding = false;
	}
}
