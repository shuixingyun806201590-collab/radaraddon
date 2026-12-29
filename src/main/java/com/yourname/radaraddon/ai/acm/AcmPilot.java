package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.AiAltitude;
import com.yourname.radaraddon.ai.TacticalWing;
import com.yourname.radaraddon.ai.acm.maneuver.AcmBfm;
import com.yourname.radaraddon.ai.acm.maneuver.AcmManeuverBrain;
import com.yourname.radaraddon.ai.acm.maneuver.AcmPersona;
import com.yourname.radaraddon.ai.acm.maneuver.AcmPilotMemory;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsHooks;
import com.yourname.radaraddon.deadlystrike.DsNodeKind;
import com.yourname.radaraddon.deadlystrike.DsProgram;
import com.yourname.radaraddon.deadlystrike.DsTaovTuneApply;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-aircraft ACM adapter owned by FighterAirPilot: gathers fair perception, asks {@link AcmBrain} and launches
 * through {@link AcmRacks}. FighterAirPilot applies the returned command (steering via
 * TaovAirFlightBridge.tickTakeover, decoys via its real rack dispensers, nose gun via its gun). Never spawns munitions.
 * <ul>
 *   <li>Installs the A3/A4 maneuver brain (idempotent) and gives it the server difficulty tier; the pilot persona
 *   (ship id + tier) also sets this aircraft's fire-control aggression (AcmFireControl.personaAggression).
 *   When a genome is active for this ship (AcmGenomes: bench side assignment, else tiers.json tier) the persona
 *   comes from it and its thresholds go to the brain / threat picture; otherwise the constants apply.</li>
 *   <li>Energy is binding: every tick the maneuver layer's energy account is stepped (hook or
 *   {@link AcmManeuverBrain#account}) and its allowed turn rate is written into TAOV ai_flight omega
 *   (DsTaovTuneApply.writeTurnOmega, AcmTurnLimit mapping); {@link #release} puts the airframe's omega back.</li>
 * </ul>
 */
public final class AcmPilot {
	private static final Logger LOG = LogManager.getLogger("radaraddon-acm");
	public static final int LOADOUT_EVERY = 20;
	public static final long LOG_WINDOW = 100L;
	public static final int LOG_BUDGET = 8;
	public static final int AIRFRAME_EVERY = 20;
	/** DsTaovTuneApply.apply rewrites the airframe omega every 40 ticks in FighterAirPilot.tickAcm. */
	public static final int OMEGA_FORCE_EVERY = 40;
	public static final int STATUS_EVERY = 200;

	private final AcmPerception perception = new AcmPerception();
	private final AcmThreat threat = new AcmThreat();
	private final AcmBrain brain = new AcmBrain();
	private final AcmRadar radar;
	private final long myId;
	/** First omega read per ship this session: a recreated pilot must not capture an already limited value as "original". */
	private static final ConcurrentHashMap<Long, double[]> ORIGINAL_OMEGA = new ConcurrentHashMap<>();
	/** Pilots whose TAOV omega is currently limited; restored on server stop so a save never keeps the limit. */
	private static final ConcurrentHashMap<Long, AcmPilot> LIMITED = new ConcurrentHashMap<>();
	private ServerLevel limitedLevel;
	private AcmLoadout loadout = AcmLoadout.EMPTY;
	private long lockedTarget;
	private long logWindowStart = Long.MIN_VALUE;
	private int logged;
	private boolean specsApplied;
	private AcmManeuverBrain maneuver;
	private double airframeYawDeg = Double.NaN;
	private double pitchKnob = Double.NaN;
	private boolean omegaCaptured;
	private boolean omegaTouched;
	private double origYawOmega = Double.NaN;
	private double origPitchOmega = Double.NaN;
	private double lastYawOmega = Double.NaN;
	private double lastPitchOmega = Double.NaN;
	private String lastManeuver = "";
	private final java.util.ArrayList<String> notes = new java.util.ArrayList<>();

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
		if (maneuver == null) maneuver = AcmManeuverBrain.install();
		maneuver.setDifficultyTier(AcmToggle.tier());
		if (tickCounter % AIRFRAME_EVERY == 0 || !Double.isFinite(airframeYawDeg)) refreshAirframe();
		AcmPersona persona = maneuver.persona(myId);
		brain.aggression(AcmFireControl.personaAggression(AcmToggle.aggression(), persona.aggression));
		// Tuned thresholds of this aircraft (bench side genome / tiers.json tier; null = constants).
		AcmGenome genome = maneuver.genome(myId);
		brain.genome(genome);
		threat.genome(genome);
		if (tickCounter % LOADOUT_EVERY == 0 || loadout == AcmLoadout.EMPTY) {
			loadout = AcmRacks.loadout(sl, myId, gun);
		}

		// Perception: radar (uses last tick's lock wish), eyes, RWR, team datalink.
		lockedTarget = radar.tick(sl, worldPosition, myId, own, nose, velMps, self.speed * 20.0, perception, now, tickCounter,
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
		// Energy account for ticks the maneuver hook was not consulted (defense / search / crank / extend).
		cmd = maneuver.account(self, cmd);
		applyTurnLimit(sl, tickCounter);
		noteManeuver(cmd, persona, tickCounter);

		if (cmd != null && com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(myId)) {
			cmd = new AcmCommand(cmd.dx, cmd.dy, cmd.dz, cmd.speed, false, 0L, AcmCommand.DECOY_NONE, "hold");
		}
		if (cmd.fire && brain.fireKind() != AcmKinds.NONE && cmd.fireTarget != 0L) {
			int kind = brain.fireKind();
			AcmFireDecision dec = brain.lastDecision();
			long target = cmd.fireTarget;
			double away = 0.0;
			for (AcmContact c : contacts) {
				if (c.shipId == target) {
					double[] u = AcmGeo.norm(c.x - self.x, c.y - self.y, c.z - self.z);
					away = c.vx * u[0] + c.vy * u[1] + c.vz * u[2];
				}
			}
			double targetAway = away;
			AcmMissileSpec shotSpec = kind == AcmKinds.IR && loadout.closeSpec != null ? loadout.closeSpec : specs[kind];
			AcmLaunchEvents.QUEUE.offer(sl, this, now, () -> {
				// 队列在世界 tick 里统一提交：一架机的异常不能炸掉世界 tick 或吞掉其余待发请求。
				boolean fired;
				try {
					fired = (!AcmKinds.radar(kind) || radar.canFire(sl, target))
							&& AcmRacks.fire(sl, myId, kind, target);
				} catch (RuntimeException e) {
					LOG.warn("[acm] ship={} launch kind={} tgt={} failed", myId, kind, target, e);
					fired = false;
				}
				if (fired) {
					brain.onLaunched(self, kind, target, dec.range, targetAway, shotSpec, dec.rmax, dec.rne);
					loadout = AcmRacks.loadout(sl, myId, gun);
				} else {
					loadout = AcmRacks.loadout(sl, myId, gun);
					brain.onLaunchFailed(kind, now, loadout.count(kind) > 0);
				}
				flushLog(now);
			});
		}
		flushLog(now);
		return cmd;
	}

	/** Airframe yaw (CFG_YAW_RATE, deg/tick) aligns the energy model's turn curve; pitch knob for the omega map. */
	private void refreshAirframe() {
		DsProgram prog = DsHooks.programOf(myId);
		float yaw = prog == null ? Float.NaN : DsGraphProgram.knobOf(prog, DsNodeKind.CFG_YAW_RATE, Float.NaN);
		float pitch = prog == null ? Float.NaN : DsGraphProgram.knobOf(prog, DsNodeKind.CFG_PITCH_RATE, Float.NaN);
		airframeYawDeg = AcmTurnLimit.airframeYawDeg(yaw);
		pitchKnob = pitch;
		maneuver.setMaxTurn(myId, airframeYawDeg);
	}

	/** Writes the energy-allowed turn rate into TAOV (same setters / conversion as DsTaovTuneApply). */
	private void applyTurnLimit(ServerLevel sl, int tickCounter) {
		AcmPilotMemory m = maneuver.memory(myId);
		if (m.energy == null || m.state == null) return;
		if (!omegaCaptured) {
			double[] o = ORIGINAL_OMEGA.computeIfAbsent(myId, k -> DsTaovTuneApply.readTurnOmega(sl, myId));
			origYawOmega = o[0];
			origPitchOmega = o[1];
			omegaCaptured = true;
		}
		double ratio = AcmTurnLimit.ratio(m.state.maxTurnDeg, m.energy.rMax);
		double yaw = AcmTurnLimit.yawOmega(m.state.maxTurnDeg);
		double pitch = AcmTurnLimit.limitedPitchOmega(
				AcmTurnLimit.basePitchOmega(pitchKnob, origPitchOmega, airframeYawDeg), ratio);
		boolean force = tickCounter % OMEGA_FORCE_EVERY == 0;
		if (force || AcmTurnLimit.changed(lastYawOmega, yaw) || AcmTurnLimit.changed(lastPitchOmega, pitch)) {
			DsTaovTuneApply.writeTurnOmega(sl, myId, yaw, pitch);
			lastYawOmega = yaw;
			lastPitchOmega = pitch;
			omegaTouched = true;
			limitedLevel = sl;
			LIMITED.put(myId, this);
		}
	}

	/** Server stopping (before the final save): put every limited airframe back to its own turn rate. */
	public static void restoreAll() {
		for (AcmPilot p : LIMITED.values()) {
			try {
				p.restoreTurnLimit(p.limitedLevel);
			} catch (RuntimeException e) {
				LOG.warn("[acm] omega restore failed ship={}: {}", p.myId, e.toString());
			}
		}
		LIMITED.clear();
	}

	/** After the server stopped: ship ids may be reused by the next world. */
	public static void clearSession() {
		LIMITED.clear();
		ORIGINAL_OMEGA.clear();
	}

	/** Puts the airframe's own omega back (captured value, else the knob mapping), then re-applies the program tune. */
	private void restoreTurnLimit(ServerLevel sl) {
		if (!omegaTouched || sl == null) return;
		double yaw = Double.isFinite(origYawOmega) && origYawOmega > 0.0 ? origYawOmega
				: AcmTurnLimit.yawOmega(Double.isFinite(airframeYawDeg) ? airframeYawDeg : AcmTurnLimit.DEFAULT_YAW_DEG);
		double pitch = Double.isFinite(origPitchOmega) && origPitchOmega > 0.0 ? origPitchOmega
				: AcmTurnLimit.basePitchOmega(pitchKnob, Double.NaN,
						Double.isFinite(airframeYawDeg) ? airframeYawDeg : AcmTurnLimit.DEFAULT_YAW_DEG);
		DsTaovTuneApply.writeTurnOmega(sl, myId, yaw, pitch);
		DsProgram prog = DsHooks.programOf(myId);
		if (prog instanceof DsGraphProgram) DsTaovTuneApply.apply(sl, myId, (DsGraphProgram) prog);
		omegaTouched = false;
		LIMITED.remove(myId, this);
		limitedLevel = null;
		lastYawOmega = Double.NaN;
		lastPitchOmega = Double.NaN;
	}

	/** [acm] lines for maneuver-mode changes (AcmBfm / AcmBvrTactics label) and a periodic energy status. */
	private void noteManeuver(AcmCommand cmd, AcmPersona persona, int tickCounter) {
		String label = cmd == null ? "" : cmd.mode;
		AcmPilotMemory m = maneuver.memory(myId);
		if (!label.equals(lastManeuver)) {
			notes.add("maneuver " + (lastManeuver.isEmpty() ? "-" : lastManeuver) + "->" + label + " bfm="
					+ AcmBfm.name(m.bfm.mode) + " brain=" + AcmBrain.modeName(brain.mode()));
			lastManeuver = label;
		}
		if (tickCounter % STATUS_EVERY == 0 && m.state != null && m.energy != null) {
			notes.add(String.format("energy v=%.1fb/s turn=%.2f/%.2fdeg/t omega=%.2f/%.2f tier=%s skill=%.2f react=%d aggr=%.2f fireAggr=%.2f mode=%s",
					m.state.speed, m.state.maxTurnDeg, m.energy.rMax, lastYawOmega, lastPitchOmega,
					AcmTier.name(persona.tier), persona.skill, persona.reactionTicks, persona.aggression,
					brain.fireAggression(), label));
		}
	}

	private void flushLog(long now) {
		List<String> lines = brain.drainEvents();
		if (!notes.isEmpty()) {
			lines.addAll(notes);
			notes.clear();
		}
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
		AcmLaunchEvents.QUEUE.cancel(sl, this);
		restoreTurnLimit(sl);
		if (maneuver != null) maneuver.forget(myId);
		lastManeuver = "";
		notes.clear();
		if (sl != null && worldPosition != null) radar.release(sl, worldPosition, myId);
		AcmDatalink.forget(myId);
		perception.clear();
		threat.clear();
		brain.reset();
		lockedTarget = 0L;
	}
}
