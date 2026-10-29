import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMath;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;

/**
 * Kinematic tracked-vehicle stand-in for the GV-2 closed loop (the GV-1 WheelVehicleSolver loop replaces it later): executes a
 * {@link GroundDriveIntent} at 60 Hz with the {@link GroundModel}'s limits (accel / brake, pivot rate falling with speed, lateral
 * acceleration, grade speed), and refuses what the real vehicle cannot do: a hull corner or the centre over a hard column (collision:
 * stays put), a step higher than the model's between consecutive centre cells (stall), a grade beyond the climb limit (stall), a side
 * slope beyond the limit (counted as a rollover violation, the vehicle still moves), water deeper than the ford depth (counted), unknown
 * columns (counted), hidden traps (stall; only the sim knows). Interpretation of the intent for the drive layer: DRIVE holds the ordered
 * speed and a yaw rate {@code curvature x max(|v|, 1 m/s)}; PIVOT turns in place to the ordered heading; STOP brakes.
 * The driver's stuck verdict: ordered |speed| ≥ 0.5 m/s and achieved |speed| < 0.1 m/s for 3 s.
 */
final class SimTank {
	static final double DT = 1.0 / 60.0;
	final GroundModel model;
	final GroundNavRules rules;
	final SynthTerrain terrain;
	final GroundNavState state = new GroundNavState();
	double x, z, y, h, v, omega;
	int collisions, stepStalls, slopeStalls, sideViolations, deepWater, unknownEntries, trapStalls;
	double maxCross, maxAlong;
	String firstSide = "";
	String why = "";
	double minClearance = Double.POSITIVE_INFINITY, travelled;
	int stuckCounter;
	long collisionTicks, movingTicks;

	SimTank(GroundModel model, GroundNavRules rules, SynthTerrain terrain, double x, double z, double heading) {
		this.model = model;
		this.rules = rules;
		this.terrain = terrain;
		this.x = x;
		this.z = z;
		this.h = heading;
		double hh = terrain.trueHeight(x, z);
		this.y = Double.isNaN(hh) ? 64 : hh;
		fill();
	}

	void fill() {
		state.set(x, z, y, h, v, omega);
	}

	/** One AI tick (3 physics substeps) under the intent. */
	void tick(GroundDriveIntent intent) {
		why = intent.why;
		for (int s = 0; s < 3; s++) substep(intent);
		fill();
		// driver stuck verdict
		double ordered = intent.mode == GroundDriveIntent.DRIVE ? Math.abs(intent.speed) : 0.0;
		if (ordered >= 0.5 && Math.abs(v) < 0.1) stuckCounter++;
		else stuckCounter = 0;
		state.driverStuck = false;
		if (stuckCounter >= 60) {
			state.driverStuck = true;
			stuckCounter = 0;
		}
		if (Math.abs(v) > 0.2) movingTicks++;
	}

	private void substep(GroundDriveIntent intent) {
		double vT, oT;
		if (intent.mode == GroundDriveIntent.DRIVE) {
			vT = GroundNavMath.clamp(intent.speed, -model.maxReverse(), model.maxSpeed());
			oT = intent.curvature * Math.max(Math.abs(v), 1.0);
		} else if (intent.mode == GroundDriveIntent.PIVOT) {
			vT = 0.0;
			oT = GroundNavMath.clampAbs(GroundNavMath.wrap(intent.heading - h) * 3.0, model.pivotRate(0.0));
		} else {
			vT = 0.0;
			oT = 0.0;
		}
		// grade limits the speed the drive can hold
		double gx = terrain.gradient(x, z, true), gz = terrain.gradient(x, z, false);
		double dirX = Math.sin(h), dirZ = Math.cos(h);
		if (vT < 0) {
			dirX = -dirX;
			dirZ = -dirZ;
		}
		double along = gx * dirX + gz * dirZ;
		double gradeCap = rules.slopeSpeed(along);
		if (Math.abs(vT) > gradeCap) vT = Math.signum(vT) * gradeCap;
		double lim = model.pivotRate(v);
		if (Math.abs(v) > 0.3) lim = Math.min(lim, model.lateralAccel / Math.abs(v));
		oT = GroundNavMath.clampAbs(oT, lim);
		// first-order approach with the model's limits
		double accel = model.accel, brake = model.brakeDecel;
		double nv;
		if (vT > v) nv = Math.min(vT, v + (v < 0 ? brake : accel) * DT);
		else nv = Math.max(vT, v - (v > 0 ? brake : accel) * DT);
		double no = oT > omega ? Math.min(oT, omega + 3.0 * DT) : Math.max(oT, omega - 3.0 * DT);
		double vm = 0.5 * (v + nv), om = 0.5 * (omega + no);
		double nh = h + om * DT, hm = 0.5 * (h + nh);
		double nx = x + Math.sin(hm) * vm * DT, nz = z + Math.cos(hm) * vm * DT;
		// feasibility of the new pose
		boolean moved = Math.abs(vm) * DT > 1e-9;
		if (moved || Math.abs(om) * DT > 1e-9) {
			int bad = check(nx, nz, nh, vm);
			if (bad != 0) {
				// stay, kill the speed (the real vehicle would push against the obstacle)
				v = 0.0;
				omega = bad == 4 ? no : 0.0;
				if (bad == 4) h = nh;
				return;
			}
		}
		if (moved) travelled += Math.abs(vm) * DT;
		// move
		double newCenter = terrain.trueHeight(nx, nz);
		if (!Double.isNaN(newCenter)) {
			double oldCenter = terrain.trueHeight(x, z);
			if (!Double.isNaN(oldCenter) && Math.abs(newCenter - oldCenter) > model.maxStepBlocks + 0.05 && moved) {
				stepStalls++;
				v = 0.0;
				omega = 0.0;
				return;
			}
			y = newCenter;
		}
		x = nx;
		z = nz;
		h = nh;
		v = nv;
		omega = no;
		// slope rules at the new pose (measured, not enforced except the climb stall)
		double gx2 = terrain.gradient(x, z, true), gz2 = terrain.gradient(x, z, false);
		double a2 = gx2 * dirX + gz2 * dirZ, c2 = Math.abs(gx2 * dirZ - gz2 * dirX);
		if (moved && a2 > model.tanClimb() * 1.001) {
			slopeStalls++;
			v = 0.0;
		}
		if (moved && c2 > maxCross) maxCross = c2;
		if (moved && a2 > maxAlong) maxAlong = a2;
		if (moved && c2 > model.tanSide() + 0.02) {
			if (sideViolations == 0) firstSide = String.format(java.util.Locale.ROOT, "(%.1f,%.1f)h=%.0f v=%.1f cross=%.3f why=%s", x, z, Math.toDegrees(h), v, c2, why);
			sideViolations++;
		}
		if (terrain.hardDist != null) {
			double c = cornerClearance(x, z, h);
			if (c < minClearance) minClearance = c;
		}
	}

	/** 0 ok, 1 collision with a hard column, 2 deep water, 3 unknown, 4 hidden trap. */
	private int check(double nx, double nz, double nh, double vm) {
		double fx = Math.sin(nh) * rules.halfLength, fz = Math.cos(nh) * rules.halfLength;
		double rx = -Math.cos(nh) * rules.halfWidth, rz = Math.sin(nh) * rules.halfWidth;
		int bad = 0;
		for (int i = 0; i < 5; i++) {
			double px = nx, pz = nz;
			if (i == 1) { px += fx + rx; pz += fz + rz; }
			if (i == 2) { px += fx - rx; pz += fz - rz; }
			if (i == 3) { px += -fx + rx; pz += -fz + rz; }
			if (i == 4) { px += -fx - rx; pz += -fz - rz; }
			int c = terrain.trueClass(px, pz);
			if (c == GroundCell.UNKNOWN) {
				unknownEntries++;
				bad = Math.max(bad, 3);
			} else if (GroundCell.hard(c)) {
				bad = Math.max(bad, 1);
			} else if (c == GroundCell.WATER && terrain.trueDepth(px, pz) > model.fordDepth + 1e-6) {
				deepWater++;
				bad = Math.max(bad, 2);
			}
		}
		if (bad == 1) {
			collisions++;
			collisionTicks++;
		}
		if (bad == 0 && terrain.trueTrap(nx, nz) && Math.abs(vm) > 1e-9) {
			trapStalls++;
			return 4;
		}
		return bad;
	}

	double cornerClearance(double px, double pz, double ph) {
		double fx = Math.sin(ph) * rules.halfLength, fz = Math.cos(ph) * rules.halfLength;
		double rx = -Math.cos(ph) * rules.halfWidth, rz = Math.sin(ph) * rules.halfWidth;
		double m = terrain.clearance(px + fx + rx, pz + fz + rz);
		m = Math.min(m, terrain.clearance(px + fx - rx, pz + fz - rz));
		m = Math.min(m, terrain.clearance(px - fx + rx, pz - fz + rz));
		m = Math.min(m, terrain.clearance(px - fx - rx, pz - fz - rz));
		return m;
	}
}
