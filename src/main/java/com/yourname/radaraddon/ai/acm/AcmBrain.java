package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.acm.maneuver.FighterCombatEnvelope;

import java.util.ArrayList;
import java.util.List;

/**
 * ACM air-to-air brain for one aircraft (stateful, pure). Priority: missile defense &gt; post-launch support
 * &gt; envelope attack / intercept &gt; search. Movement in intercept / WVR phases goes through the
 * {@link AcmManeuvers} hook when one is registered. Output: {@link AcmCommand} plus the radar lock it wants,
 * the missile kind to launch and the gun target, read by the Minecraft adapter after {@link #tick}.
 */
public final class AcmBrain {
	public static final int SEARCH = 0;
	public static final int INTERCEPT = 1;
	public static final int WVR = 2;
	public static final int SUPPORT = 3;
	public static final int DEFEND = 4;
	public static final int EXTEND = 5;
	private static final String[] MODE_NAMES = {"search", "intercept", "wvr", "support", "defend", "extend"};

	public static final double SPEED_CRUISE = FighterCombatEnvelope.CRUISE / AcmUnits.TICKS_PER_SECOND;
	public static final double SPEED_FAST = FighterCombatEnvelope.FAST / AcmUnits.TICKS_PER_SECOND;
	public static final double SPEED_MAX = FighterCombatEnvelope.MAX / AcmUnits.TICKS_PER_SECOND;
	public static final double SPEED_TURN = FighterCombatEnvelope.TURN / AcmUnits.TICKS_PER_SECOND;
	public static final double CRANK_DEG = 45.0;
	public static final double WVR_RANGE = 1500.0;
	public static final double GUN_RANGE = 250.0;
	public static final double GUN_DOT = 0.96;
	/** FCR-spiked and beyond this range (and not WVR): crank instead of pressing in. */
	public static final double SPIKED_CRANK_RANGE = 2500.0;
	public static final double ORBIT_RADIUS = 2500.0;
	public static final long DEFEND_HOLD = 10L;
	public static final long EXTEND_TICKS = 100L;
	public static final int DECOY_BUDGET = 10;
	public static final long DECOY_GAP_TERMINAL = 8L;
	public static final long DECOY_GAP = 30L;
	public static final double FLOOR_HARD = 24.0;
	public static final double FLOOR_SOFT = 36.0;
	public static final double CRUISE_AGL = 150.0;

	private final AcmShotBook book = new AcmShotBook();
	private final List<String> events = new ArrayList<>();
	private double aggression = AcmFireControl.DEFAULT_AGGRESSION;
	/** Tuned thresholds (AcmGenome); null = the constants above (pre-training behaviour). */
	private AcmGenome genome;
	private int mode = SEARCH;
	private long target;
	private boolean anchored;
	private double anchorX;
	private double anchorZ;
	private long lastThreatTick = Long.MIN_VALUE;
	private boolean defending;
	private int defenseMode = AcmDefense.NONE;
	private final AcmM39 m39 = new AcmM39();
	private final AcmBeamHold beamHold = new AcmBeamHold();
	private final AcmBeamHoldParams beamParams = new AcmBeamHoldParams();
	private int decoysUsed;
	private long lastDecoy = Long.MIN_VALUE;
	private long extendUntil = Long.MIN_VALUE;
	private double extendX;
	private double extendZ;
	private int crankSide;
	private long lockWanted;
	private int fireKind = AcmKinds.NONE;
	private long gunTarget;
	private double gunX;
	private double gunY;
	private double gunZ;
	private double gunVx;
	private double gunVy;
	private double gunVz;
	private AcmFireDecision lastDecision = AcmFireDecision.hold("idle");
	private final long[] kindBlockedUntil = new long[AcmKinds.COUNT];

	public static String modeName(int m) {
		return m >= 0 && m < MODE_NAMES.length ? MODE_NAMES[m] : "?";
	}

	public void aggression(double a) {
		if (Double.isFinite(a)) aggression = AcmGeo.clamp(a, 0.0, 1.0);
	}

	public double aggression() {
		return aggression;
	}

	/** The adapter sets the aircraft's genome every tick (null = constants). */
	public void genome(AcmGenome g) {
		genome = g;
	}

	public AcmGenome genome() {
		return genome;
	}

	/** Fire-control aggression after the genome's offset (equals {@link #aggression()} without a genome). */
	public double fireAggression() {
		if (genome == null) return aggression;
		return AcmGeo.clamp(aggression + genome.get(AcmGenome.FIRE_AGGR_OFFSET), 0.0, 1.0);
	}

	public int mode() {
		return mode;
	}

	public long target() {
		return target;
	}

	public long lockWanted() {
		return lockWanted;
	}

	public int fireKind() {
		return fireKind;
	}

	public long gunTarget() {
		return gunTarget;
	}

	public double[] gunAim() {
		return new double[] {gunX, gunY, gunZ, gunVx, gunVy, gunVz};
	}

	public AcmFireDecision lastDecision() {
		return lastDecision;
	}

	public AcmShotBook book() {
		return book;
	}

	/** Pending log lines (mode changes, launches, defense choices); the caller drains them. */
	public List<String> drainEvents() {
		List<String> out = new ArrayList<>(events);
		events.clear();
		return out;
	}

	private void event(String s) {
		if (events.size() < 16) events.add(s);
	}

	private void setMode(int m, AcmSelf self, String why) {
		if (m != mode) {
			event("mode " + modeName(mode) + "->" + modeName(m) + " tgt=" + target + (why == null ? "" : " " + why));
			mode = m;
		}
	}

	/** Adapter: the rack actually launched. */
	public void onLaunched(AcmSelf self, int kind, long tgt, double range, double targetAway, AcmMissileSpec spec,
			double rmax, double rne) {
		AcmMissileSpec s = spec == null ? AcmMissileSpec.defaults(kind) : spec;
		long tof = AcmShotBook.estimateTof(s, range, self.speed, targetAway, self.y);
		book.record(new AcmShot(tgt, kind, self.tick, self.x, self.y, self.z, range, self.speed, tof));
		event(String.format("launch %s tgt=%d r=%.0f rmax=%.0f rne=%.0f tof=%d", AcmKinds.name(kind), tgt, range,
				rmax, rne, tof));
	}

	/** Adapter: no rack of that kind would fire; stop asking for a while. */
	public void onLaunchFailed(int kind, long now) {
		onLaunchFailed(kind, now, false);
	}

	/**
	 * {@code rackLeft}: a loaded rack of that kind still exists, so the rejection was transient
	 * (DsFireGate per-ship cooldown, IR not yet captured) — back off briefly instead of 100 ticks.
	 */
	public void onLaunchFailed(int kind, long now, boolean rackLeft) {
		if (kind > 0 && kind < AcmKinds.COUNT) kindBlockedUntil[kind] = now + (rackLeft ? 20L : 100L);
	}

	public AcmCommand tick(AcmBrainInput in) {
		AcmSelf self = in.self;
		long now = self.tick;
		lockWanted = 0L;
		fireKind = AcmKinds.NONE;
		gunTarget = 0L;
		if (!anchored) {
			anchored = true;
			anchorX = self.x;
			anchorZ = self.z;
		}
		AcmContact tgt = pickTarget(in.contacts, self);
		long picked = tgt == null ? 0L : tgt.shipId;
		if (picked != target) crankSide = 0;
		target = picked;

		AcmCommand cmd;
		if (in.threat.present) {
			lastThreatTick = now;
			cmd = defend(in, tgt);
		} else if (defending && now - lastThreatTick <= AcmGenome.ticks(genome, AcmGenome.DEFEND_HOLD, DEFEND_HOLD)) {
			cmd = defend(in, tgt);
		} else {
			if (defending) afterDefense(in, tgt);
			if (extendUntil != Long.MIN_VALUE && now < extendUntil) {
				cmd = extend(self);
			} else {
				extendUntil = Long.MIN_VALUE;
				cmd = tgt == null ? search(in) : engage(in, tgt);
			}
		}
		return guard(self, cmd);
	}

	private AcmContact pickTarget(List<AcmContact> contacts, AcmSelf self) {
		AcmContact best = null;
		double bestScore = Double.POSITIVE_INFINITY;
		for (AcmContact c : contacts) {
			if (c == null || c.shipId == self.shipId) continue;
			double r = c.distanceTo(self.x, self.y, self.z);
			double score = r + 2.0 * c.uncertainty - (c.visual ? 300.0 : 0.0) - (c.radarTrack ? 150.0 : 0.0);
			if (c.shipId == target) score *= 0.8;
			if (score < bestScore) {
				bestScore = score;
				best = c;
			}
		}
		return best;
	}

	private AcmCommand defend(AcmBrainInput in, AcmContact tgt) {
		AcmSelf self = in.self;
		long now = self.tick;
		if (!defending) {
			defending = true;
			decoysUsed = 0;
			lastDecoy = Long.MIN_VALUE;
		}
		setMode(DEFEND, self, null);
		AcmThreatView v = in.threat.present ? in.threat : null;
		AcmDefenseChoice c;
		if (v == null) {
			// Short hold after the threat vanished: keep the last defensive line.
			m39.reset();
			beamHold.reset();
			c = new AcmDefenseChoice(defenseMode, self.nx, Math.min(0.0, self.ny), self.nz, AcmDefense.SPEED_MAX, 0);
		} else {
			c = AcmDefense.choose(self, v, in.dragDefeats, in.threatKind, genome);
			if (c.mode == AcmDefense.M39 && AcmBeamHoldParams.enabled()) {
				m39.reset();
				c = beamHold.step(self, v, in.threatKind, c.decoy, beamParams);
			} else if (c.mode == AcmDefense.M39) {
				beamHold.reset();
				c = m39.step(self, v, c.decoy);
			} else {
				m39.reset();
				beamHold.reset();
			}
			if (c.mode != defenseMode) {
				event(String.format("defend %s ttg=%s range=%s radar=%b visual=%b chaff=%d m39=%s beam=%s", c.label(),
						fmt(v.timeToGo), fmt(v.range), v.radarGuided, v.visual, c.decoy, AcmM39.phaseName(m39.phase()),
						AcmBeamHold.phaseName(beamHold.phase())));
			}
			// #region agent log
			if (c.mode == AcmDefense.M39 && AcmBeamHoldParams.enabled()
					&& (beamHold.phaseChanged() || c.decoy != AcmCommand.DECOY_NONE)) {
				dbgBeam(self, v, c, "H1");
				beamHold.markLogged();
			} else if (c.mode == AcmDefense.M39 && (m39.phaseChanged() || c.decoy != AcmCommand.DECOY_NONE)) {
				dbgM39(self, v, c, "H1");
				m39.markLogged();
			}
			// #endregion
		}
		defenseMode = c.mode;
		int decoy = AcmCommand.DECOY_NONE;
		if (c.decoy != AcmCommand.DECOY_NONE && decoysUsed < DECOY_BUDGET) {
			long gap;
			if (c.mode == AcmDefense.BREAK) {
				gap = AcmGenome.ticks(genome, AcmGenome.DECOY_GAP_TERMINAL, DECOY_GAP_TERMINAL);
			} else if (c.mode == AcmDefense.M39 && AcmBeamHoldParams.enabled()) {
				gap = beamParams.decoyGap;
			} else {
				gap = AcmGenome.ticks(genome, AcmGenome.DECOY_GAP, DECOY_GAP);
			}
			if (lastDecoy == Long.MIN_VALUE || now - lastDecoy >= gap) {
				decoy = c.decoy;
				decoysUsed++;
				lastDecoy = now;
				if (c.mode == AcmDefense.M39 && AcmBeamHoldParams.enabled()) {
					beamHold.markReleased(now);
				}
			}
		}
		// Keep illuminating a supported shot only if the radar can still see it; the adapter drops it otherwise.
		if (tgt != null && book.needsSupport(tgt.shipId, now, tgt.x, tgt.y, tgt.z, in.specs) != null) {
			lockWanted = tgt.shipId;
		}
		String label = "defend-" + c.label();
		if (c.mode == AcmDefense.M39 && AcmBeamHoldParams.enabled()) {
			label = "defend-beam-" + AcmBeamHold.phaseName(beamHold.phase());
		} else if (c.mode == AcmDefense.M39) {
			label = "defend-m39-" + AcmM39.phaseName(m39.phase());
		}
		return new AcmCommand(c.dx, c.dy, c.dz, c.speed, false, 0L, decoy, label);
	}

	private void afterDefense(AcmBrainInput in, AcmContact tgt) {
		AcmSelf self = in.self;
		defending = false;
		defenseMode = AcmDefense.NONE;
		m39.reset();
		beamHold.reset();
		boolean armed = in.loadout.anyAam() || in.loadout.gun;
		if (armed && tgt != null && tgt.uncertainty < 400.0) {
			event("re-engage tgt=" + tgt.shipId);
			return;
		}
		double fx = in.threat.hasBearing() ? in.threat.bearingX : -self.nx;
		double fz = in.threat.hasBearing() ? in.threat.bearingZ : -self.nz;
		if (tgt != null) {
			fx = tgt.x - self.x;
			fz = tgt.z - self.z;
		}
		double[] h = AcmGeo.horiz(-fx, -fz);
		extendX = h[0];
		extendZ = h[2];
		extendUntil = self.tick + AcmGenome.ticks(genome, AcmGenome.EXTEND_TICKS, EXTEND_TICKS);
		event("extend");
	}

	private AcmCommand extend(AcmSelf self) {
		setMode(EXTEND, self, null);
		double dy = AcmGeo.slopeTo(self.y, self.groundY + CRUISE_AGL, 300.0, -0.15, 0.25);
		double[] d = AcmGeo.withSlope(extendX, extendZ, dy);
		return new AcmCommand(d[0], d[1], d[2], SPEED_MAX, false, 0L, 0, "extend");
	}

	private AcmCommand search(AcmBrainInput in) {
		AcmSelf self = in.self;
		setMode(SEARCH, self, null);
		double hx;
		double hz;
		double bearing = in.rwr.kind != AcmRwr.KIND_NONE ? in.rwr.bearing() : Double.NaN;
		double ax = anchorX - self.x;
		double az = anchorZ - self.z;
		if (Double.isFinite(bearing)) {
			hx = Math.cos(Math.toRadians(bearing));
			hz = Math.sin(Math.toRadians(bearing));
		} else if (Math.hypot(ax, az) > ORBIT_RADIUS) {
			hx = ax;
			hz = az;
		} else {
			double[] r = AcmGeo.rotateY(self.nx, self.nz, 8.0);
			hx = r[0];
			hz = r[2];
		}
		double want = Math.max(self.groundY + CRUISE_AGL, Math.min(self.y, self.groundY + 2.0 * CRUISE_AGL));
		double dy = AcmGeo.slopeTo(self.y, want, 300.0, -0.15, 0.25);
		double[] d = AcmGeo.withSlope(hx, hz, dy);
		return new AcmCommand(d[0], d[1], d[2], SPEED_CRUISE, false, 0L, 0, "search");
	}

	private AcmCommand engage(AcmBrainInput in, AcmContact tgt) {
		AcmSelf self = in.self;
		long now = self.tick;
		double range = tgt.distanceTo(self.x, self.y, self.z);
		boolean radarAam = anyAvailable(in.loadout, now, true);
		if (radarAam && (tgt.radarTrack || tgt.visual)) lockWanted = tgt.shipId;

		AcmShot support = book.needsSupport(tgt.shipId, now, tgt.x, tgt.y, tgt.z, in.specs);
		if (support != null) {
			setMode(SUPPORT, self, null);
			lockWanted = tgt.shipId;
			return crank(self, tgt, "support");
		}
		boolean wvr = range <= AcmGenome.value(genome, AcmGenome.WVR_RANGE, WVR_RANGE) && tgt.visual;
		setMode(wvr ? WVR : INTERCEPT, self, String.format("r=%.0f", range));

		// Lead pursuit on the perceived track, using measured speed rather than instant maximum speed.
		double lead = FighterCombatEnvelope.interceptLeadSeconds(tgt.x - self.x, tgt.y - self.y, tgt.z - self.z,
				AcmUnits.toPerSecond(tgt.vx), AcmUnits.toPerSecond(tgt.vy), AcmUnits.toPerSecond(tgt.vz),
				AcmUnits.toPerSecond(self.speed)) * AcmUnits.TICKS_PER_SECOND;
		double ax = tgt.x + tgt.vx * lead;
		double ay = tgt.y + tgt.vy * lead;
		double az = tgt.z + tgt.vz * lead;
		double floorY = self.groundY + FLOOR_SOFT + 20.0;
		if (ay < floorY) ay = floorY;
		double[] d = AcmGeo.norm(ax - self.x, ay - self.y, az - self.z);
		double speed = wvr ? SPEED_TURN
				: AcmUnits.toPerTick(FighterCombatEnvelope.interceptSpeed(AcmUnits.toPerSecond(tgt.speed())));
		AcmCommand proposed = new AcmCommand(d[0], d[1], d[2], speed, false, 0L, 0, wvr ? "wvr" : "intercept");
		if (in.spiked && !wvr && range > AcmGenome.value(genome, AcmGenome.SPIKED_CRANK_RANGE, SPIKED_CRANK_RANGE)) {
			proposed = crank(self, tgt, "spiked-crank");
		}

		// Fire control on the fair track.
		AcmLoadout usable = usable(in.loadout, now);
		double off = Math.toDegrees(Math.acos(AcmGeo.clamp(AcmGeo.noseDot(self, tgt.x, tgt.y, tgt.z), -1.0, 1.0)));
		AcmFireInput fin = new AcmFireInput(now, tgt.shipId, range, AcmFireControl.aspectDeg(tgt, self.x, self.y, self.z),
				tgt.speed(), tgt.y - self.y, off, tgt.visual, in.lockedTarget == tgt.shipId, tgt.uncertainty, self.speed,
				fireAggression(), usable);
		AcmFireDecision dec = AcmFireControl.decide(fin, in.wez, book, in.specs);
		lastDecision = dec;
		if (dec.fire) {
			fireKind = dec.kind;
			proposed = new AcmCommand(proposed.dx, proposed.dy, proposed.dz, proposed.speed, true, tgt.shipId, 0,
					proposed.mode);
		}

		// Gun: visual, close and on the nose (gun-only aircraft, or inside missile minimum range).
		if (tgt.visual && range <= GUN_RANGE && AcmGeo.noseDot(self, tgt.x, tgt.y, tgt.z) >= GUN_DOT
				&& (in.loadout.gun || !in.loadout.anyAam())) {
			gunTarget = tgt.shipId;
			gunX = tgt.x;
			gunY = tgt.y;
			gunZ = tgt.z;
			gunVx = tgt.vx;
			gunVy = tgt.vy;
			gunVz = tgt.vz;
		}

		AcmManeuverHook hook = AcmManeuvers.get();
		if (hook != null && !proposed.mode.endsWith("crank")) {
			AcmCommand alt = null;
			try {
				alt = hook.maneuver(self, tgt, in.contacts, in.threat, proposed);
			} catch (RuntimeException ignored) {
				alt = null;
			}
			if (alt != null && alt.finite()) {
				proposed = proposed.steer(alt.dx, alt.dy, alt.dz, AcmGeo.clamp(alt.speed, 0.5, SPEED_MAX));
			}
		}
		return proposed;
	}

	/** Crank: keep the target ~45 deg off the nose (inside radar gimbal) to slow the closure. */
	private AcmCommand crank(AcmSelf self, AcmContact tgt, String label) {
		double lx = tgt.x - self.x;
		double lz = tgt.z - self.z;
		if (crankSide == 0) {
			double cross = self.nx * lz - self.nz * lx;
			crankSide = cross >= 0.0 ? -1 : 1;
		}
		double[] h = AcmGeo.rotateY(lx, lz, crankSide * AcmGenome.value(genome, AcmGenome.CRANK_DEG, CRANK_DEG));
		double dy = AcmGeo.slopeTo(self.y, Math.max(tgt.y, self.groundY + CRUISE_AGL * 0.6), 400.0, -0.2, 0.2);
		double[] d = AcmGeo.withSlope(h[0], h[2], dy);
		return new AcmCommand(d[0], d[1], d[2], 2.6, false, 0L, 0, label);
	}

	private boolean anyAvailable(AcmLoadout l, long now, boolean radarOnly) {
		for (int k = 1; k < AcmKinds.COUNT; k++) {
			if (radarOnly && !AcmKinds.radar(k)) continue;
			if (l.count(k) > 0 && now >= kindBlockedUntil[k]) return true;
		}
		return false;
	}

	private AcmLoadout usable(AcmLoadout l, long now) {
		int[] c = new int[AcmKinds.COUNT];
		for (int k = 1; k < AcmKinds.COUNT; k++) c[k] = now >= kindBlockedUntil[k] ? l.count(k) : 0;
		return new AcmLoadout(c, l.gun);
	}

	/** Terrain guard and pitch limit applied to every command (also to hook output). */
	static AcmCommand guard(AcmSelf self, AcmCommand cmd) {
		double dx = cmd.dx;
		double dy = cmd.dy;
		double dz = cmd.dz;
		if (!cmd.finite()) {
			dx = self.nx;
			dy = 0.0;
			dz = self.nz;
		}
		double h = Math.hypot(dx, dz);
		if (h < 1.0e-6) {
			double[] n = AcmGeo.horiz(self.nx, self.nz);
			dx = n[0];
			dz = n[2];
			h = 1.0;
		}
		double slope = dy / h;
		double agl = self.y - self.groundY;
		if (agl < FLOOR_HARD) slope = Math.max(slope, 0.5);
		else if (agl < FLOOR_SOFT) slope = Math.max(slope, 0.15);
		slope = AcmGeo.clamp(slope, -1.2, 1.2);
		double[] d = AcmGeo.withSlope(dx, dz, slope);
		double speed = Double.isFinite(cmd.speed) ? AcmGeo.clamp(cmd.speed, 0.5, SPEED_MAX) : SPEED_CRUISE;
		return new AcmCommand(d[0], d[1], d[2], speed, cmd.fire, cmd.fireTarget, cmd.decoy, cmd.mode);
	}

	private static String fmt(double v) {
		if (Double.isNaN(v)) return "?";
		if (Double.isInfinite(v)) return "inf";
		return String.format("%.0f", v);
	}

	// #region agent log
	/** 纯类不引用 debug 包；与 DebugProbe.ON 同一系统属性。 */
	private static final boolean DEBUG_PROBE = Boolean.getBoolean("radaraddon.debugProbe");

	private void dbgM39(AcmSelf self, AcmThreatView v, AcmDefenseChoice c, String hyp) {
		if (!DEBUG_PROBE) return;
		try {
			String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"m39\",\"hypothesisId\":\"" + hyp
					+ "\",\"location\":\"AcmBrain.defend\",\"message\":\"m39\""
					+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{\"ship\":" + self.shipId
					+ ",\"phase\":\"" + AcmM39.phaseName(m39.phase()) + "\",\"decoy\":" + c.decoy
					+ ",\"use\":" + AcmDefense.useM39(genome) + ",\"chaffGene\":" + AcmDefense.chaffOn39(genome)
					+ ",\"ttg\":" + (v == null || Double.isNaN(v.timeToGo) ? -1.0 : v.timeToGo)
					+ ",\"range\":" + (v == null || Double.isNaN(v.range) ? -1.0 : v.range)
					+ ",\"radar\":" + (v != null && v.radarGuided) + ",\"y\":" + self.y + "}}\n";
			if (DEBUG_PROBE) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}

	private void dbgBeam(AcmSelf self, AcmThreatView v, AcmDefenseChoice c, String hyp) {
		if (!DEBUG_PROBE) return;
		try {
			double ang = 0.0;
			if (v != null && v.hasBearing()) {
				ang = AcmBeamHold.velThreatDeg(self, v.bearingX, v.bearingZ);
			}
			String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"beam\",\"hypothesisId\":\"" + hyp
					+ "\",\"location\":\"AcmBrain.defend\",\"message\":\"beam-hold\""
					+ ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{\"ship\":" + self.shipId
					+ ",\"phase\":\"" + AcmBeamHold.phaseName(beamHold.phase()) + "\",\"decoy\":" + c.decoy
					+ ",\"hold\":" + beamHold.holdTicks() + ",\"burst\":" + beamHold.burstReleased()
					+ ",\"ang\":" + ang + ",\"side\":" + beamHold.sideSign()
					+ ",\"ttg\":" + (v == null || Double.isNaN(v.timeToGo) ? -1.0 : v.timeToGo)
					+ ",\"range\":" + (v == null || Double.isNaN(v.range) ? -1.0 : v.range)
					+ ",\"radar\":" + (v != null && v.radarGuided) + ",\"y\":" + self.y + "}}\n";
			if (DEBUG_PROBE) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}
	// #endregion

	public void reset() {
		book.clear();
		events.clear();
		mode = SEARCH;
		target = 0L;
		anchored = false;
		defending = false;
		defenseMode = AcmDefense.NONE;
		m39.reset();
		beamHold.reset();
		extendUntil = Long.MIN_VALUE;
		lockWanted = 0L;
		fireKind = AcmKinds.NONE;
		gunTarget = 0L;
		crankSide = 0;
	}
}
