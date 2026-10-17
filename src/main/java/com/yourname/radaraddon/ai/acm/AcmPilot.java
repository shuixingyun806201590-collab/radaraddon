package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.AiAltitude;
import com.yourname.radaraddon.ai.TacticalWing;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;

/**
 * Per-aircraft ACM adapter owned by FighterAirPilot: gathers fair perception, asks {@link AcmBrain} and launches
 * through {@link AcmRacks}. FighterAirPilot applies the returned command (steering via
 * TaovAirFlightBridge.tickTakeover, decoys via its dispenser path, nose gun via its gun). Never spawns munitions.
 */
public final class AcmPilot {
	private static final Logger LOG = LogManager.getLogger("radaraddon-acm");
	public static final int LOADOUT_EVERY = 20;
	public static final long LOG_WINDOW = 100L;
	public static final int LOG_BUDGET = 8;

	private final AcmPerception perception = new AcmPerception();
	private final AcmThreat threat = new AcmThreat();
	private final AcmBrain brain = new AcmBrain();
	private final AcmRadar radar;
	private final long myId;
	private AcmLoadout loadout = AcmLoadout.EMPTY;
	private long lockedTarget;
	private long logWindowStart = Long.MIN_VALUE;
	private int logged;
	private boolean specsApplied;

	public AcmPilot(long myId) {
		this.myId = myId;
		this.radar = new AcmRadar(myId * 31L + 7L);
	}

	public AcmBrain brain() {
		return brain;
	}

	/**
	 * One ACM tick. {@code gun}: whether a gun is usable (nose gun ammo or RCWS). Returns null when the aircraft
	 * has no usable pose this tick (caller then falls back to its old path for this tick).
	 */
	public AcmCommand tick(ServerLevel sl, BlockPos worldPosition, Object ship, int tickCounter, boolean gun) {
		if (sl == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return null;
		long now = sl.getGameTime();
		Vec3 own = VsShipCache.getRadarWorldPos(sl, worldPosition);
		if (own == null) return null;
		AcmMissileSpec[] specs = AcmSpecs.all();
		if (!specsApplied) {
			for (int k = 0; k < AcmKinds.COUNT; k++) threat.spec(k, specs[k]);
			specsApplied = true;
		}
		Vec3 noseRaw = VS2ReflectionHelper.getShipNose(ship);
		if (noseRaw == null) noseRaw = VS2ReflectionHelper.getShipForward(ship);
		double nx = noseRaw == null ? 0.0 : noseRaw.x;
		double nz = noseRaw == null ? 1.0 : noseRaw.z;
		double groundY = AiAltitude.floorAhead(sl, own.x, own.z, nx, nz, nx, nz);
		long teamKey = TacticalWing.team(sl, myId);
		AcmSelf self = AcmSense.self(sl, ship, own, myId, now, (int) teamKey, groundY);
		if (self == null) return null;
		Vec3 velMps = new Vec3(self.vx * 20.0, self.vy * 20.0, self.vz * 20.0);
		Vec3 nose = new Vec3(self.nx, self.ny, self.nz);
		brain.aggression(AcmToggle.aggression());
		if (tickCounter % LOADOUT_EVERY == 0 || loadout == AcmLoadout.EMPTY) {
			loadout = AcmRacks.loadout(sl, myId, gun);
		}

		// Perception: radar (uses last tick's lock wish), eyes, RWR, team datalink.
		lockedTarget = radar.tick(sl, worldPosition, myId, own, nose, self.speed * 20.0, perception, now, tickCounter,
				brain.lockWanted());
		AcmSense.visual(sl, myId, own, self.speed * 20.0, perception, now, tickCounter);
		AcmRwr rwr = AcmSense.rwr(sl, myId, own, velMps, now);
		perception.rwr(rwr, own.x, own.y, own.z);
		String world = TacticalWing.world(sl);
		if (tickCounter % 10 == 0) {
			for (AcmObservation o : AcmDatalink.collect(world, teamKey, myId, now)) perception.observe(o);
		}
		List<AcmContact> contacts = perception.contacts(now);
		if (tickCounter % 10 == 5) AcmDatalink.publish(world, teamKey, myId, now, contacts);

		// Threats: RWR missile warning + visible motor plumes.
		threat.rwr(rwr);
		AcmSense.missiles(sl, myId, own, threat, now, tickCounter);
		AcmThreatView view = threat.evaluate(self, AcmDefense.SPEED_MAX);

		AcmBrainInput in = new AcmBrainInput(self, contacts, view, threat.dragDefeats(), view.visual
				? threat.threatKind() : AcmKinds.NONE, threat.spiked(now), rwr, loadout, lockedTarget,
				AcmWez.shared(), specs);
		AcmCommand cmd = brain.tick(in);

		if (cmd.fire && brain.fireKind() != AcmKinds.NONE && cmd.fireTarget != 0L) {
			int kind = brain.fireKind();
			AcmFireDecision dec = brain.lastDecision();
			if (AcmRacks.fire(sl, myId, kind, cmd.fireTarget)) {
				double away = 0.0;
				for (AcmContact c : contacts) {
					if (c.shipId == cmd.fireTarget) {
						double[] u = AcmGeo.norm(c.x - self.x, c.y - self.y, c.z - self.z);
						away = c.vx * u[0] + c.vy * u[1] + c.vz * u[2];
					}
				}
				brain.onLaunched(self, kind, cmd.fireTarget, dec.range, away, specs[kind], dec.rmax, dec.rne);
				loadout = AcmRacks.loadout(sl, myId, gun);
			} else {
				brain.onLaunchFailed(kind, now);
			}
		}
		flushLog(now);
		return cmd;
	}

	private void flushLog(long now) {
		List<String> lines = brain.drainEvents();
		if (lines.isEmpty()) return;
		if (logWindowStart == Long.MIN_VALUE || now - logWindowStart >= LOG_WINDOW) {
			logWindowStart = now;
			logged = 0;
		}
		for (String line : lines) {
			boolean launch = line.startsWith("launch");
			if (!launch && logged >= LOG_BUDGET) continue;
			logged++;
			LOG.info("[acm] ship={} {}", myId, line);
		}
	}

	public long gunTarget() {
		return brain.gunTarget();
	}

	/** {x,y,z, vx,vy,vz} of the gun target, velocity in blocks/tick. */
	public double[] gunAim() {
		return brain.gunAim();
	}

	public void release(ServerLevel sl, BlockPos worldPosition) {
		if (sl != null && worldPosition != null) radar.release(sl, worldPosition, myId);
		AcmDatalink.forget(myId);
		perception.clear();
		threat.clear();
		brain.reset();
		lockedTarget = 0L;
	}
}
