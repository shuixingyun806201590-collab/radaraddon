package com.yourname.radaraddon.ai.ground.gun;

import com.yourname.radaraddon.firecontrol.FireControlSolution;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import net.minecraft.world.phys.Vec3;

/**
 * GV-3 L7: fire control of one AI tank's real turret (PL-007). Server only, 20 Hz, called by the tank's owner after the
 * block-entity tick (so the TEL applies a command on its next tick, one hull tick later).
 * <p>
 * Each tick: target extrapolated → line of sight from the current CBC spawn point → plus the ballistic offsets (lead,
 * superelevation, own velocity) of the last {@link FireControlSolver#solveCbc} (re-solved every {@link #SOLVE_GAP} ticks)
 * → stabiliser: world direction into the ship frame with the hull orientation predicted one tick ahead → azimuth to the
 * TEL servo, elevation rate-limited and clamped to the hull-clearance profile. Fires only when loaded, solved, on target
 * for {@link #STABLE_TICKS} ticks and the hull is not rolling fast. Reload: virtual magazine pushes a real AP shot and a full
 * big cartridge through CBC's own quick-firing breech loading (GroundTurretPort.insert); 7.5 s between rounds.
 * <p>
 * Interface for GV-4: {@link #aimAt}, {@link #hold}, {@link #ready}, {@link #fire}, {@link #aimError}, {@link #ammo}.
 * Imports only Vec3 from MC (FireControlSolver), so the offline closed loop compiles it with a Vec3 stub. Top-level class.
 */
public final class GroundGunnery {
	static final int SOLVE_GAP = 4;
	/** Command leads the hull by one tick (TEL applies it on its next block-entity tick). */
	static final double LEAD_S = 0.05;
	static final int STABLE_TICKS = 2;
	/** VS moves the hull on its own thread: the transform CBC fires with can be up to a physics step newer than ours. */
	static final double MAX_HULL_RATE_DPS = 8.0;
	static final double ERR_MIN_DEG = 0.05, ERR_MAX_DEG = 0.6, ERR_FRACTION = 0.7;
	/** Re-send the azimuth only past this change (each TEL target change is a block-entity packet). */
	static final double SEND_STEP_DEG = 0.05, SEND_FINE_DEG = 0.005, SEND_FINE_FRACTION = 0.2;
	static final int SEND_GAP = 2, SEND_GAP_TRAVEL = 4;
	static final double URGENT_GATES = 4.0;
	/** Solution this far past the elevation / depression limit = not engageable from here (GV-4 should move). */
	static final double LIMIT_SLACK_DEG = 0.05;
	/** Warm-start bank of FireControlSolver: one per tank, apart from the naval banks. */
	static final long BANK_SALT = 0x4756330000000000L;
	/** Breech cycle before the rammer pushes the next round (the CBC quick-firing loading cooldown runs after it). */
	static final int LOAD_START_TICKS = 20;
	public static final double DEFAULT_RADIUS = 1.5;
	/** Azimuth error above which the turret counts as traversing (depression clamp over the whole sweep). */
	static final double SWEEP_DEG = 0.5;

	private final GroundTurretPort port;
	private final GroundGunSpec spec;
	private final long bank;
	/**
	 * CREW-P3 Q9: the ship id {@link GroundGunHold} is keyed by; {@code crewHeld} = it was held last tick; {@code crew} = this is
	 * the crew back end's own fire control (the one writer while held), not the AI's.
	 */
	private final long tankId;
	private boolean crewHeld, crew;
	private String limit;
	private boolean badFrame;
	private boolean loadedCached;

	private boolean hasTarget;
	/** Explicit waiting mode for controllers that must keep the gun's physical pose between contacts. */
	private boolean holdingCurrent;
	private final double[] tPos = new double[3];
	private final double[] tVel = new double[3];
	private double tRadius = DEFAULT_RADIUS;
	private long tSet;

	private boolean solOk;
	private double offYaw, offPitch, tofSec, range;
	private long nextSolve = Long.MIN_VALUE;
	private long solves;

	private double cmdPitch;
	private boolean cmdInit;
	private double sentYaw = Double.NaN, sentPitch = Double.NaN;
	private long sentAt = Long.MIN_VALUE;

	private double aimErr = 180.0;
	/** GV-14: barrel heading (nav convention) after the last tick; NaN before the first / on a bad frame. */
	private double barrelHeading = Double.NaN;
	private double hullRate;
	private int stable;
	private final double[] want = new double[3];
	/** GV-21: where the round leaves the barrel (CBC spawn point), world, as of the last tick; muzzleOk false until known. */
	private final double[] muzzle = new double[3];
	private boolean muzzleOk;
	/** GV-21: the next shot loaded is HE (persons, cover) rather than AP. */
	private boolean wantHe;

	private int ammo;
	private long lastShot = Long.MIN_VALUE;
	private long reloadDone = Long.MIN_VALUE;
	private int shots;
	private String block = "no tick yet";

	public GroundGunnery(GroundTurretPort port, GroundGunSpec spec, long tankId) {
		this(port, spec, tankId, spec.magazine);
	}

	public GroundGunnery(GroundTurretPort port, GroundGunSpec spec, long tankId, int ammo) {
		this.port = port;
		this.spec = spec;
		this.bank = BANK_SALT ^ tankId;
		this.tankId = tankId;
		this.ammo = Math.max(0, ammo);
	}

	/**
	 * CREW-P3 (code review r2 H2): a player gunner fired a round the AI had loaded from this magazine (it was in the breech when
	 * he took the gun) - count it as spent, so taking the gun over and over never gives free rounds beyond the magazine.
	 */
	public void chargeRound() {
		if (ammo > 0) ammo--;
	}

	/** CREW-P3 Q9: marks the crew back end's own fire control (not quieted by {@link GroundGunHold}). */
	public GroundGunnery crewOwned() {
		crew = true;
		return this;
	}

	/**
	 * CREW (user 11-19 "打高了"): the round actually in the breech - muzzle speed (b/t), gravity, drag, quadratic - instead of the
	 * spec's fixed numbers (a CBC AP shot has LINEAR drag; the spec's quadratic drag made the solver over-elevate: +5..+13 blocks
	 * high at 200..300 m on the bench). NaN muzzle = the spec's. Only the crew back ends set it.
	 */
	public GroundGunnery ballistics(double muzzleBpt, double gravity, double drag, boolean quadratic) {
		balMuzzle = muzzleBpt;
		balGravity = gravity;
		balDrag = drag;
		balQuadratic = quadratic;
		return this;
	}

	private double balMuzzle = Double.NaN, balGravity, balDrag;
	private boolean balQuadratic;

	// ---------------- GV-4 interface ----------------

	/** Track a world point; {@code velMps} = its world velocity in m/s (null = still). */
	public void aimAt(double[] worldPos, double[] velMps) {
		aimAt(worldPos, velMps, DEFAULT_RADIUS);
	}

	/** {@code radius}: half size of the target (m); the fire gate scales with its angular size. */
	public void aimAt(double[] worldPos, double[] velMps, double radius) {
		if (worldPos == null || !Double.isFinite(worldPos[0] + worldPos[1] + worldPos[2])) {
			hold();
			return;
		}
		if (holdingCurrent) {
			holdingCurrent = false;
			resetCommand();
		}
		boolean jump = !hasTarget || sq(worldPos[0] - tPos[0], worldPos[1] - tPos[1], worldPos[2] - tPos[2]) > 25.0;
		System.arraycopy(worldPos, 0, tPos, 0, 3);
		if (velMps != null) {
			System.arraycopy(velMps, 0, tVel, 0, 3);
		} else {
			tVel[0] = tVel[1] = tVel[2] = 0.0;
		}
		tRadius = Math.max(0.3, radius);
		tSet = port.gameTime();
		hasTarget = true;
		if (jump) {
			nextSolve = Long.MIN_VALUE;
			stable = 0;
		}
	}

	/** No target: turret back to the travel position (nose, level). */
	public void hold() {
		holdingCurrent = false;
		hasTarget = false;
		solOk = false;
		stable = 0;
	}

	/** No target: stop at the physical local pose while frame updates and the existing reload cycle continue.
	 * Unlike {@link #hold}, this does not send the turret to its travel position or preserve a stale target command.
	 */
	public void holdCurrent() {
		if (!holdingCurrent) resetCommand();
		holdingCurrent = true;
		hasTarget = false;
		solOk = false;
		stable = 0;
		nextSolve = Long.MIN_VALUE;
	}

	private void resetCommand() {
		cmdInit = false;
		sentYaw = sentPitch = Double.NaN;
		sentAt = Long.MIN_VALUE;
	}

	/** Loaded, solved, on target for {@link #STABLE_TICKS} ticks, hull steady. */
	/** GV-11: a round hit the gun (GroundTurretArmor): no fire before this game tick (the crew clears the breech / re-lays). */
	public long damagedUntil = Long.MIN_VALUE;

	public boolean ready() {
		return why() == null;
	}

	/** Fires if {@link #ready()}; false otherwise ({@link #blockReason()} says why). */
	public boolean fire() {
		String no = why();
		if (no != null) {
			block = no;
			return false;
		}
		if (!port.fire()) {
			block = "gun did not fire";
			return false;
		}
		long now = port.gameTime();
		shots++;
		ammo--;
		lastShot = now;
		reloadDone = now + spec.reloadTicks;
		stable = 0;
		block = "reloading";
		return true;
	}

	/** Angle between the gun and the solution, degrees (180 = no turret). */
	/** GV-14: where the barrel points (nav heading atan2(x, z), world); NaN unknown. The AI gunner's sight looks along it. */
	public double gunHeading() {
		return barrelHeading;
	}

	public double aimError() {
		return aimErr;
	}

	/** Rounds left in the virtual magazine (the one in the breech included). */
	public int ammo() {
		return ammo;
	}

	public boolean loaded() {
		return port.alive() && port.bore() == GroundTurretPort.BORE_READY && port.gameTime() >= reloadDone;
	}

	public boolean solved() {
		return hasTarget && solOk;
	}

	public double timeOfFlight() {
		return tofSec;
	}

	public double range() {
		return range;
	}

	public int shots() {
		return shots;
	}

	public long solves() {
		return solves;
	}

	public double hullRateDps() {
		return hullRate;
	}

	/** Gate threshold for the current target (deg). */
	public double errLimit() {
		double r = Math.max(1.0, range);
		double ang = Math.toDegrees(Math.atan(tRadius / r)) * ERR_FRACTION;
		return Math.max(ERR_MIN_DEG, Math.min(ERR_MAX_DEG, ang));
	}

	/** GV-21: the last solution lay past the elevation / depression limit (the hull should move or angle). */
	/** GV-21: the round's spawn point (world) as of the last tick, or null before the gun frame is known. */
	public double[] muzzle() {
		return muzzleOk && !badFrame ? muzzle : null;
	}

	/** GV-21: load HE (true) or AP (false) next; a round already in the breech stays. */
	public void loadHe(boolean he) {
		wantHe = he;
	}

	public boolean limited() {
		return limit != null;
	}

	public String blockReason() {
		String no = why();
		return no == null ? "ready" : no;
	}

	/** Desired world direction of the last tick (unit). */
	public double[] wanted() {
		return want.clone();
	}

	// ---------------- tick ----------------

	public void tick() {
		tick(true);
	}

	public void tick(boolean allowReload) {
		// CREW-P3 (user 11-18 Q9): a player gunner has this gun - lay, reload, fire nothing; the wanted target keeps being taken
		// (aimAt / hold), so the gun is laid on it again from its own pose once he leaves
		if (!crew && GroundGunHold.held(tankId, port.gameTime())) {
			crewHeld = true;
			stable = 0;
			return;
		}
		if (crewHeld) {
			crewHeld = false;
			cmdInit = false;
			sentYaw = Double.NaN;
			sentPitch = Double.NaN;
			nextSolve = Long.MIN_VALUE;
		}
		if (!port.alive()) {
			barrelHeading = Double.NaN;
			aimErr = 180.0;
			stable = 0;
			return;
		}
		double[] mountPitch = port.pitchRange();
		if (mountPitch != null) spec.mountRange(mountPitch[0], mountPitch[1]);
		long now = port.gameTime();
		if (allowReload) reload(now);
		loadedCached = loaded();
		double[] q = port.shipRotation();
		double[] w = port.shipOmega();
		hullRate = Math.toDegrees(GroundGunFrame.length(w));
		double[] trunnion = port.trunnionWorld();
		badFrame = !GroundGunFrame.plausibleWorld(trunnion, port.shipWorld());
		if (badFrame) {
			// TK-001: never aim from a shipyard coordinate
			barrelHeading = Double.NaN;
			aimErr = 180.0;
			stable = 0;
			return;
		}
		double[] cur = GroundGunFrame.rotate(q, GroundGunFrame.dir(port.gunYawLocal(), port.gunPitchLocal()));
		double[] spawn = GroundGunFrame.add(trunnion, cur, spec.spawnOffset);
		System.arraycopy(spawn, 0, muzzle, 0, 3);
		muzzleOk = true;
		if (!hasTarget && holdingCurrent) {
			// Waiting is local to the real mount. Applying the stabilizer's hull prediction here would gradually turn
			// a stationary waiting gun; using the previous command would continue slewing toward the lost contact.
			double yaw = port.gunYawLocal(), pitch = port.gunPitchLocal();
			if (!Double.isFinite(yaw) || !Double.isFinite(pitch)) {
				barrelHeading = Double.NaN;
				aimErr = 180.0;
				muzzleOk = false;
				stable = 0;
				return;
			}
			cmdPitch = pitch;
			cmdInit = true;
			System.arraycopy(cur, 0, want, 0, 3);
			send(now, yaw, pitch);
			barrelHeading = Math.hypot(cur[0], cur[2]) > 1.0e-6 ? Math.atan2(cur[0], cur[2]) : Double.NaN;
			aimErr = 0.0;
			limit = null;
			stable = 0;
			return;
		}
		double[] wantDir;
		if (hasTarget) {
			double dt = (now - tSet) / 20.0;
			double[] p = {tPos[0] + tVel[0] * dt, tPos[1] + tVel[1] * dt, tPos[2] + tVel[2] * dt};
			double[] los = {p[0] - spawn[0], p[1] - spawn[1], p[2] - spawn[2]};
			range = GroundGunFrame.length(los);
			double losYaw = GroundGunFrame.yawDeg(los), losPitch = GroundGunFrame.pitchDeg(los);
			if (now >= nextSolve) {
				solve(spawn, p, losYaw, losPitch, q, w);
				nextSolve = now + SOLVE_GAP;
			}
			wantDir = GroundGunFrame.dir(losYaw + offYaw, losPitch + offPitch);
		} else {
			wantDir = GroundGunFrame.rotate(q, GroundGunFrame.dir(spec.hullYawLocal, 0.0));
		}
		System.arraycopy(wantDir, 0, want, 0, 3);
		double[] local = GroundGunFrame.localAim(q, w, LEAD_S, wantDir);
		double yawL = local[0];
		double curYaw = port.gunYawLocal();
		double relAz = GroundGunFrame.wrap(yawL - spec.hullYawLocal);
		double curAz = GroundGunFrame.wrap(curYaw - spec.hullYawLocal);
		double lowest = spec.minElev(relAz);
		limit = local[1] > spec.maxElev() + LIMIT_SLACK_DEG ? "above elevation limit"
				: local[1] < lowest - LIMIT_SLACK_DEG ? "below depression limit" : null;
		double pitchL = Math.max(lowest, Math.min(spec.maxElev(), local[1]));
		// While traversing, keep the barrel above the hull along the whole sweep (lift over the engine deck first).
		boolean sweeping = Math.abs(GroundGunFrame.wrap(yawL - curYaw)) > SWEEP_DEG;
		double pathMin = sweeping ? spec.minElevAlong(curAz, relAz) : spec.minElev(curAz);
		pitchL = Math.max(pitchL, pathMin);
		if (!cmdInit) {
			cmdPitch = port.gunPitchLocal();
			cmdInit = true;
		}
		double step = spec.elevSlewDps / 20.0;
		cmdPitch += Math.max(-step, Math.min(step, pitchL - cmdPitch));
		// The CBC mount takes the pitch at once; the TEL turns from its next tick. Hold the azimuth until the barrel clears.
		double yawCmd = cmdPitch < pathMin - 1.0e-6 ? curYaw : yawL;
		send(now, yawCmd, cmdPitch);
		double[] after = GroundGunFrame.rotate(q, GroundGunFrame.dir(port.gunYawLocal(), port.gunPitchLocal()));
		barrelHeading = Math.hypot(after[0], after[2]) > 1.0e-6 ? Math.atan2(after[0], after[2]) : Double.NaN;
		aimErr = GroundGunFrame.angleDeg(after, wantDir);
		if (hasTarget && solOk && limit == null && aimErr <= errLimit()) {
			stable++;
		} else {
			stable = 0;
		}
	}

	/**
	 * Each azimuth change is a TEL block-entity packet. About to fire (loaded, solved, within a few gate widths): every tick
	 * and to {@link #SEND_FINE_DEG}; otherwise at most every {@link #SEND_GAP} ticks (every {@link #SEND_GAP_TRAVEL} without a
	 * target) and only past {@link #SEND_STEP_DEG}, unless the change is large.
	 */
	private void send(long now, double yaw, double pitch) {
		boolean urgent = hasTarget && solOk && loadedCached && aimErr < URGENT_GATES * errLimit();
		double dy = Double.isNaN(sentYaw) ? 999.0 : Math.abs(GroundGunFrame.wrap(yaw - sentYaw));
		double dp = Double.isNaN(sentPitch) ? 999.0 : Math.abs(pitch - sentPitch);
		double stepMin = urgent ? Math.max(SEND_FINE_DEG, errLimit() * SEND_FINE_FRACTION) : SEND_STEP_DEG;
		int gap = urgent ? 1 : hasTarget ? SEND_GAP : SEND_GAP_TRAVEL;
		if (dy < stepMin && dp < stepMin || now - sentAt < gap && dy < 2.0) {
			return;
		}
		port.command(yaw, pitch, spec.yawSlewDps, urgent);
		sentYaw = yaw;
		sentPitch = pitch;
		sentAt = now;
	}

	private boolean indirect;
    private double arcSpeed;
    public double arcSpeed(){return arcSpeed;}
    public void indirect(boolean enable){
        if(indirect!=enable){indirect=enable;nextSolve=Long.MIN_VALUE;stable=0;}
    }
    private void solve(double[] spawn, double[] target, double losYaw, double losPitch, double[] q, double[] w) {
		solves++;
		double[] u = port.pointVelocity(spawn);
        if(indirect){
            double[] dir=new double[3];
            double[] delta={target[0]-spawn[0],target[1]-spawn[1],target[2]-spawn[2]};
            double t=GiantArc.solve(delta,u,tVel,dir);
            // A close observer mark can require more elevation than the CBC mount allows.
            // Try the other physical arc, still subject to all barrel, terrain and IFF gates.
            if(t>0 && GroundGunFrame.localAim(q,w,LEAD_S,dir)[1]>spec.maxElev())
                t=GiantArc.solve(delta,u,tVel,dir,false);
            if(t>0){
                arcSpeed=GiantArc.speed(delta);
                double pitch=GroundGunFrame.pitchDeg(dir);
                solOk=true;
                offYaw=GroundGunFrame.wrap(GroundGunFrame.yawDeg(dir)-losYaw);
                offPitch=pitch-losPitch;
                tofSec=t/20;
                return;
            }
            solOk=false;offPitch=offYaw=0;
            return;
        }
		// gunVel in blocks/tick (VS adds the hull's point velocity × 0.05 to a round spawned in the shipyard); targetVel in
		// blocks/second (the solver leads with it × time of flight in seconds).
		FireControlSolution s = FireControlSolver.solveCbcOrMaxWarm(bank, new Vec3(spawn[0], spawn[1], spawn[2]),
				new Vec3(u[0] / 20.0, u[1] / 20.0, u[2] / 20.0), new Vec3(target[0], target[1], target[2]),
				new Vec3(tVel[0], tVel[1], tVel[2]), Double.isNaN(balMuzzle) ? spec.muzzleBpt : balMuzzle,
				Double.isNaN(balMuzzle) ? spec.gravity : balGravity, Double.isNaN(balMuzzle) ? spec.drag : balDrag,
				Double.isNaN(balMuzzle) ? spec.solverQuadratic : balQuadratic, spec.maxFlightTicks, false);
		if (s == null || !s.ok() || FireControlSolver.MAX_RANGE_HINT.equals(s.failReason())) {
			solOk = false;
			offYaw = 0.0;
			offPitch = 0.0;
			return;
		}
		solOk = true;
		offYaw = GroundGunFrame.wrap(s.yawDeg() - losYaw);
		offPitch = s.pitchDeg() - losPitch;
		tofSec = s.timeOfFlight();
	}

	private void reload(long now) {
		if (ammo <= 0) {
			return;
		}
		int bore = port.bore();
		if (bore == GroundTurretPort.BORE_READY || bore == GroundTurretPort.BORE_UNKNOWN) {
			return;
		}
		if (lastShot != Long.MIN_VALUE && now - lastShot < LOAD_START_TICKS) {
			return;
		}
		port.insert(bore == GroundTurretPort.BORE_SHOT, wantHe);
	}

	public String aimBlockReason() { return why(false); }

	public boolean aimReady() {
		return why(false) == null;
	}

	private String why() { return why(true); }

	private String why(boolean checkLoad) {
		if (!crew && GroundGunHold.held(tankId, port.gameTime())) {
			return "crew has the gun";
		}
		if (!port.alive()) {
			return "no turret";
		}
		if (port.gameTime() < damagedUntil) {
			return "gun damaged";
		}
		if (badFrame) {
			return "turret position not in the world";
		}
		if (!hasTarget) {
			return "no target";
		}
		if (ammo <= 0) {
			return "out of ammo";
		}
		if (checkLoad && !loaded()) {
			return "reloading";
		}
		if (!solOk) {
			return "out of reach";
		}
		if (limit != null) {
			return limit;
		}
		if (stable < STABLE_TICKS) {
			return "laying";
		}
		if (hullRate > MAX_HULL_RATE_DPS) {
			return "hull rolling";
		}
		return null;
	}

	private static double sq(double x, double y, double z) {
		return x * x + y * y + z * z;
	}
}
