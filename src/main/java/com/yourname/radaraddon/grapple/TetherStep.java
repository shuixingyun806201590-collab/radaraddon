package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.DeckRegistry;
import com.yourname.radaraddon.vs2.TetherLink;
import com.yourname.radaraddon.vs2.TetherRegistry;
import com.yourname.radaraddon.vs2.TetherReport;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * GRP-1 / TK-021: one physics step of the grapple ropes a ship computes. No VS or game classes - the offline simulator
 * (tools/ai/test_grapple.py) runs exactly this, with {@link TetherRegistry} carrying snapshots and reactions between the
 * two simulated hulls in the real order. Top-level class.
 */
public final class TetherStep {
	private TetherStep() {}

	/** {@link #rope} result slots. */
	public static final int FX = 0, TX = 3, BX = 6, AX = 9, TENSION = 12, TCAP = 13, DIST = 14, LEFF = 15, BASE = 16, LEN = 17;

	/**
	 * One rope on the computing ship {@code self}: its anchor {@code selfAnchor} (shipyard), the other end either a ship
	 * snapshot {@code other} with its shipyard {@code otherAnchor}, or the fixed world point {@code fixedWorld} ({@code other}
	 * null); {@code reel} is the winch's reel-in speed (m/s, 0 while paused). Returns the force on {@code self} {fx,fy,fz},
	 * torque about its centre of mass, the other end's world point,
	 * this end's world point, tension, cap, distance and effective length; null when an input is not finite.
	 */
	@Nullable
	public static double[] rope(WheelBodyState self, WheelVec selfAnchor, @Nullable WheelBodyState other, @Nullable WheelVec otherAnchor,
			@Nullable WheelVec fixedWorld, double length, double reel, double tmax, int share, double dt) {
		if (self == null || selfAnchor == null || !(self.mass() > 0.0) || !Double.isFinite(self.mass())) return null;
		if (!Double.isFinite(length) || !Double.isFinite(reel) || !Double.isFinite(tmax) || !(dt > 0.0)) return null;
		WheelVec a = self.toWorld(selfAnchor), va = self.pointVelocity(a);
		WheelVec b, vb;
		if (other != null) {
			if (otherAnchor == null || !(other.mass() > 0.0) || !Double.isFinite(other.mass())) return null;
			b = other.toWorld(otherAnchor);
			vb = other.pointVelocity(b);
		} else {
			if (fixedWorld == null) return null;
			b = fixedWorld;
			vb = WheelVec.ZERO;
		}
		if (!a.finite() || !b.finite() || !va.finite() || !vb.finite()) return null;
		double[] out = new double[LEN];
		out[BX] = b.x; out[BX + 1] = b.y; out[BX + 2] = b.z;
		out[AX] = a.x; out[AX + 1] = a.y; out[AX + 2] = a.z;
		WheelVec span = b.sub(a);
		double d = span.length();
		out[DIST] = d;
		out[LEFF] = length;
		out[BASE] = length;
		if (d < 1.0e-6) return out;
		WheelVec dir = span.mul(1.0 / d);
		int n = Math.max(1, share);
		WheelVec armA = self.armShip(a, dir);
		double invA = TetherMath.pointInvMass(self.mass(), armA.dot(self.applyInvInertia(armA)));
		double invB = 0.0;
		boolean known = self.invInertiaShip() != null;
		double lighter = self.mass();
		if (other != null) {
			WheelVec armB = other.armShip(b, dir);
			invB = TetherMath.pointInvMass(other.mass(), armB.dot(other.applyInvInertia(armB)));
			known &= other.invInertiaShip() != null;
			lighter = Math.min(lighter, other.mass());
		}
		double mEff = TetherMath.reducedMass(invA, invB);
		double w = TetherMath.omega(dt, known);
		double k = TetherMath.stiffness(mEff, w, n), c = TetherMath.damping(mEff, w, n), cs = TetherMath.swingDamping(mEff, w, n);
		double cap = TetherMath.tcap(tmax, lighter, n);
		double leff = TetherMath.effectiveLength(length, d, cap, k);
		WheelVec rel = vb.sub(va);
		double t = TetherMath.tension(d - leff, rel.dot(dir) + Math.max(0.0, reel), k, c, cap);   // stretch rate against the winch
		out[TCAP] = cap;
		out[LEFF] = leff;
		if (!(t > 0.0)) return out;
		WheelVec f = dir.mul(t).add(rel.reject(dir).mul(cs));
		f = f.mul(TetherMath.capScale(f.length(), cap));
		WheelVec tq = a.sub(self.com()).cross(f);
		if (!f.finite() || !tq.finite()) return null;
		out[FX] = f.x; out[FX + 1] = f.y; out[FX + 2] = f.z;
		out[TX] = tq.x; out[TX + 1] = tq.y; out[TX + 2] = tq.z;
		out[TENSION] = t;
		return out;
	}

	/**
	 * All ropes ship {@code shipId} computes this physics step: the other ship's fresh snapshot or the fixed point, the
	 * published length extrapolated at most 0.1 s, the ship's total pull capped at {@link TetherMath#A_MAX_G} of its own
	 * weight (only what this ship computes and the reactions it gives, never reactions it received - momentum), reactions
	 * posted to the other ships, a report per rope. Links owned by another ship are skipped. Returns the force and
	 * torque on this ship {fx,fy,fz,tx,ty,tz}, or null when nothing pulls.
	 */
	@Nullable
	public static double[] ship(long shipId, WheelBodyState self, Map<Long, TetherLink> links, long now, double dt) {
		if (self == null || links == null || links.isEmpty()) return null;
		int size = links.size(), n = 0;
		double fx = 0, fy = 0, fz = 0, tx = 0, ty = 0, tz = 0;
		long[] ids = new long[size], others = new long[size];
		double[][] rows = new double[size][];
		double[] micros = new double[size];
		for (TetherLink link : links.values()) {
			if (n >= size) break;
			if (link.computeShip != shipId || !TetherRegistry.fresh(link, now)) continue;
			WheelBodyState other = null;
			if (!link.otherFixed()) {
				other = TetherRegistry.body(link.otherShip, now);
				if (other == null) continue;                                     // stale and not fixed: let go this step
			}
			long t0 = System.nanoTime();
			double len = TetherMath.extrapolatedLength(link.length, link.speed, (now - link.nanos) / 1.0e9);
			double[] r = rope(self, link.selfAnchor, other, link.otherAnchor, link.fixedWorld, len, link.speed, link.tmax, link.share, dt);
			micros[n] = (System.nanoTime() - t0) / 1000.0;
			if (r == null) continue;
			fx += r[FX]; fy += r[FX + 1]; fz += r[FX + 2];
			tx += r[TX]; ty += r[TX + 1]; tz += r[TX + 2];
			ids[n] = link.id;
			others[n] = other == null ? 0 : link.otherShip;
			rows[n] = r;
			n++;
		}
		if (n == 0) return null;
		double scale = TetherMath.capScale(Math.sqrt(fx * fx + fy * fy + fz * fz), TetherMath.A_MAX_G * TetherMath.G * self.mass());
		for (int i = 0; i < n; i++) {
			double[] r = rows[i];
			if (others[i] > 0 && r[TENSION] > 0.0) {
				TetherRegistry.addReaction(others[i], new WheelVec(-r[FX] * scale, -r[FX + 1] * scale, -r[FX + 2] * scale),
						new WheelVec(r[BX], r[BX + 1], r[BX + 2]), now);
				DeckRegistry.link(shipId, others[i], now);
			}
			TetherRegistry.report(ids[i], new TetherReport(r[TENSION] * scale, r[TCAP], r[DIST], r[BASE], r[LEFF], r[AX], r[AX + 1], r[AX + 2],
					r[BX], r[BX + 1], r[BX + 2], micros[i], now));
		}
		double[] out = {fx * scale, fy * scale, fz * scale, tx * scale, ty * scale, tz * scale};
		for (double v : out) if (!Double.isFinite(v)) return null;
		return out;
	}
}
