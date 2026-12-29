package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotAuthority;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;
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
	private long lastTick = Long.MIN_VALUE;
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

	private static boolean pilot(ServerLevel level, Object ship, long id, long tick) {
		var lease = TaovPilotAuthority.holder(TaovAirFlightBridge.worldKey(level), id);
		if (lease != null && lease.owner == TaovPilotOwner.SHIP) return false;
		if (lease != null && tick >= lease.lastTick && tick - lease.lastTick <= 2) return true;
		if (DsAirPilotClaim.driven(id, tick) || DsAirPilotClaim.driven(id, tick - 1)) return true;
		for (var player : level.players()) {
			if (CraftSessions.activeFlightSeat(player, id, ship)) return true;
		}
		return false;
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
		if (top == LoadedBlocks.NOT_LOADED) {
			reset();
			return;
		}
		WheelVec curr = body.vel(), prev = previous == null ? curr : previous;
		previous = curr;
		ImpactLimits limits = AircraftImpactConfig.limits();
		if (!pilot(level, ship, id, tick) || (evaluator.immunity() > 0 && !sliding)) {
			evaluator.step(limits, prev, curr, WheelVec.UP, WheelVec.ZERO, 0, 0, false, false,
					false, false, true, 0, body.mass(), 0.05);
			sliding = false;
			return;
		}
		var local = VsPhysics.localBounds(ship);
		var box = VsPhysics.worldBounds(ship);
		double span = AircraftImpactConfig.MAX_SPAN.get();
		if (local == null || box == null || !(Math.max(local.getXsize(), Math.max(local.getYsize(), local.getZsize())) <= span)) {
			reset();
			return;
		}
		var unit = CampaignRuntime.unit(level, id);
		if (unit != null && unit.shipId == id && (!unit.alive() || unit.shell || (unit.kind != CampaignKind.FIGHTER
				&& unit.kind != CampaignKind.BOMBER && unit.kind != CampaignKind.HELI))) {
			reset();
			return;
		}
		WheelVec forward = body.dirToWorld(gear.forwardShip()), up = body.dirToWorld(WheelVec.UP);
		double pitch = Math.toDegrees(Math.asin(WheelTuning.clamp(forward.y, -1, 1)));
		double roll = Math.toDegrees(Math.atan2(forward.cross(up).y, up.y));
		double agl = box.minY - top;
		int loadedIndex = f.loadedGear();
		boolean down = loadedIndex >= 0 ? f.specs()[loadedIndex].cmd().deployed() >= 1 : f.deployed();
		LandingSurface surface = null;
		if (loadedIndex >= 0) {
			surface = LandingSurface.wheelContact(level, f, loadedIndex);
			if (surface == null) { reset(); return; }
		} else if (sliding || agl <= 3 || nearDeck(level, id, box)) {
			surface = LandingSurface.hull(level, id, f, box);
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
				if (AircraftImpactConfig.CRASH_ENABLED.get()) CraftSessions.lostHull(level, id, ship, surface.point());
			} else if (result == AircraftImpact.HARD_LANDING_DAMAGE) {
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
