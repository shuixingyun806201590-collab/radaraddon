package com.yourname.radaraddon.airc;

import java.util.Arrays;

/**
 * AIRC-2a: one hull's flooding, a tick at a time. Each step the whole network is solved at once and implicitly, as a system
 * that is linear in pieces: the unknowns are the head of every pool that takes part and the gauge pressure of every pocket of
 * trapped gas; the flow through each band of an opening is a coefficient times a drive that is linear in them, the coefficient
 * taken from the closed form of the square root law at the state the step starts from (a secant through the point of no
 * flow); a pool stores water along a table of its true volume about its level, with a sliver of storage under its floor and
 * over its top so that a dry or a full pool keeps a head. Which piece is in use (a pool dry, part full or full; a jet free or
 * drowned by the far side's level; bubbles passing or not; a gas held at a vacuum) is found by solving, checking every piece
 * and solving again; when changing all the failed pieces at once does not settle, the pieces are changed one at a time along
 * the straight line from the start of the step (the method for piecewise-linear networks). The new amounts come from the
 * flows of one solve, so water is conserved to rounding whatever happened.
 *
 * One per hull, used by one thread; its work arrays are kept, so a step in a steady run allocates nothing. No Minecraft types.
 */
public final class AircFlow {
	private static final int FULL = 1 << 20, DRY = -1, NODES = 5;
	private static final byte DROWNED = 0, JET = 1, GAS = 2, SWAP = 3;
	private static final double[] ABOUT = {-0.05, 0.05};

	// ---- one topology ----
	private AircTopology topo;
	private int pools, flows;
	private int[] fPortal = new int[0], fA, fB;
	private double[] fHi;
	/**
	 * Gas that comes into a full pool does not stay in it when the pool has an opening at its top that leads up (or out):
	 * it goes on through. Per pool: the pool the gas given to it ends in (itself: it stays; -1: the outside), found each step
	 * from where the highest opening of every full pool leads.
	 */
	private int[] thru, exitTo;
	private double[] exitHi;
	private boolean[] rose;
	private double[] ratio, guess, guessVol, guessArea, unitLo, unitReach;
	private byte[] jetLast, swapLast;
	private double seenUx = Double.NaN, seenUy, seenUz, seenH0, seenDt;
	private double heightUx = Double.NaN, heightUy, heightUz;
	private double[] bottomU, topU;
	private boolean quiet;
	private int seenVersion;
	private AircParams seenParams;

	// ---- one step: per pool ----
	private double[] bottom, top, phase, z0, head0, vol0, pg0, gasVol, dv;
	private int[] mode, mode0, parent, kOf, col;
	private boolean[] vented;
	// per pocket of trapped gas
	private double[] gN0, gVa0, gEps, gP0, gPg0, gPhi, gPhat, gSeenP, gSeenV, gSeenN, gDn, gZmin, gPn, gVnew, gRatio;
	private int[] gCol, gRefined, gCount;
	private boolean[] gVac, gSeen;
	// the pools and pockets solved for
	private int actives, sysGroups, unknowns;
	private int[] actPool = new int[0], sysGroup = new int[0], degree, queue, placed, near = new int[0];
	private int band;
	private final boolean plainSolve;

	public AircFlow() {
		this(false);
	}

	/** For the checks: with plain elimination (row exchanges over the whole matrix) in place of the banded one. */
	public AircFlow(boolean plainElimination) {
		plainSolve = plainElimination;
	}
	private double[] tz = new double[0], tv = new double[0], ts = new double[0];
	private int[] tn = new int[0];
	// elements
	private int elems;
	private byte[] eKind = new byte[0];
	private int[] eSrc, eDst, eFlow;
	private double[] eC, eH, eC1, eH1, eStart, eNow;
	private boolean[] eOn, eOn0, eTie;
	private byte[] eBr, eBr0;
	// margins
	private int[] mKind = new int[0], mRef, mAct;
	private double[] mVal, mVal0;
	private int[] pickKind = new int[0], pickRef, pickAct;
	private boolean[] tabooPool = new boolean[0], tabooElem = new boolean[0], tabooGroup = new boolean[0];
	// the linear system
	private double[] mat = new double[0], rhs = new double[0], y = new double[0], ya = new double[0], vacRow = new double[0];

	private final AircPortalFlow shape = new AircPortalFlow();
	private final double[] clip = new double[AircClip.SLOTS];
	// what stor() and terms() hand back
	private double sS, sV, sZ, slot;
	private int sKind;
	private int t1, t2;
	private double v1, v2, tc;

	private void bind(AircTopology t) {
		topo = t;
		pools = t.pools();
		int n = 0;
		for (AircPortal p : t.portals) if (!t.internal(p)) n++;
		flows = n;
		fPortal = new int[n];
		fA = new int[n];
		fB = new int[n];
		fHi = new double[n];
		thru = new int[t.pools()];
		exitTo = new int[t.pools()];
		exitHi = new double[t.pools()];
		n = 0;
		for (int i = 0; i < t.portals.length; i++) {
			AircPortal p = t.portals[i];
			if (t.internal(p)) continue;
			fPortal[n] = i;
			fA[n] = t.poolA(p);
			fB[n++] = t.poolB(p);
		}
		rose = new boolean[pools];
		Arrays.fill(rose, true);
		ratio = new double[pools];
		Arrays.fill(ratio, 1.0);
		guess = new double[pools];
		Arrays.fill(guess, Double.NaN);
		guessVol = new double[pools];
		guessArea = new double[pools];
		unitLo = new double[t.units.length];
		unitReach = new double[t.units.length];
		jetLast = new byte[flows];
		swapLast = new byte[flows];
		Arrays.fill(jetLast, (byte) -1);
		Arrays.fill(swapLast, (byte) -1);
		bottomU = new double[pools];
		topU = new double[pools];
		heightUx = Double.NaN;
		quiet = false;
		int p = pools;
		bottom = new double[p];
		top = new double[p];
		phase = new double[p];
		z0 = new double[p];
		head0 = new double[p];
		vol0 = new double[p];
		pg0 = new double[p];
		gasVol = new double[p];
		dv = new double[p];
		mode = new int[p];
		mode0 = new int[p];
		parent = new int[p];
		kOf = new int[p];
		col = new int[p];
		vented = new boolean[p];
		gN0 = new double[p];
		gVa0 = new double[p];
		gEps = new double[p];
		gP0 = new double[p];
		gPg0 = new double[p];
		gPhi = new double[p];
		gPhat = new double[p];
		gSeenP = new double[p];
		gSeenV = new double[p];
		gSeenN = new double[p];
		gDn = new double[p];
		gZmin = new double[p];
		gPn = new double[p];
		gVnew = new double[p];
		gRatio = new double[p];
		gCol = new int[p];
		gRefined = new int[p];
		gCount = new int[p];
		gVac = new boolean[p];
		gSeen = new boolean[p];
		int e = 4 * flows;
		eKind = new byte[e];
		eSrc = new int[e];
		eDst = new int[e];
		eFlow = new int[e];
		eC = new double[e];
		eH = new double[e];
		eC1 = new double[e];
		eH1 = new double[e];
		eStart = new double[e];
		eNow = new double[e];
		eOn = new boolean[e];
		eOn0 = new boolean[e];
		eTie = new boolean[e];
		eBr = new byte[e];
		eBr0 = new byte[e];
		tabooElem = new boolean[e];
	}

	/** Forget what the last steps left (which way levels were moving, the sleep): after the state was set from outside. */
	public void reset() {
		if (topo == null) return;
		Arrays.fill(rose, true);
		Arrays.fill(ratio, 1.0);
		Arrays.fill(guess, Double.NaN);
		Arrays.fill(jetLast, (byte) -1);
		Arrays.fill(swapLast, (byte) -1);
		quiet = false;
	}

	/**
	 * Advance the state by dt seconds in this pose. The report is filled in every case; a step that is asleep (nothing changed
	 * in the last one and nothing has changed since) or that finds an empty hull with no opening under the sea does no work.
	 */
	public void step(AircTopology t, AircState st, AircPose pose, AircParams par, double dt, AircFlowReport rep) {
		if (t != topo) bind(t);
		final int n = pools;
		if (st.water.length != n) throw new IllegalArgumentException("a state of " + st.water.length + " pools for a hull of " + n);
		if (!(dt >= 0) || Double.isInfinite(dt)) throw new IllegalArgumentException("dt " + dt);
		rep.begin(t.portals.length, n);
		if (dt == 0) return;
		if (quiet && st.version() == seenVersion && par == seenParams && dt == seenDt && Math.abs(pose.h0 - seenH0) <= 1.0e-9
				&& Math.abs(pose.ux - seenUx) <= 1.0e-12 && Math.abs(pose.uy - seenUy) <= 1.0e-12 && Math.abs(pose.uz - seenUz) <= 1.0e-12) {
			rep.asleep = true;
			return;
		}
		quiet = false;
		final double[] water = st.water, air = st.air, cap = t.poolVolume;
		// an empty hull with no opening under the sea: nothing can happen (a sound hull afloat moves every tick, so this path,
		// not the sleep, is what keeps it free)
		boolean empty = true;
		for (int q = 0; q < n && empty; q++) empty = !(water[q] > 0) && air[q] == cap[q];
		if (empty) {
			boolean under = false;
			for (int f = 0; f < flows && !under; f++) {
				if (fA[f] < 0 || fB[f] < 0) under = AircPortalFlow.lowest(t.portals[fPortal[f]], pose) < 0;
			}
			if (!under) return;
		}
		final double atm = par.atmHead, h0 = pose.h0, lk = Double.isInfinite(par.airLeakSeconds) ? 0 : dt / par.airLeakSeconds;
		slot = par.slot;
		actives = sysGroups = elems = 0;

		// ---- the state the step starts from ----
		heights(t, pose);
		for (int q = 0; q < n; q++) {
			bottom[q] = bottomU[q] + h0;
			top[q] = topU[q] + h0;
			double v = water[q] > 0 ? water[q] : 0;
			vol0[q] = v;
			parent[q] = q;
			exitTo[q] = q;
			exitHi[q] = Double.NEGATIVE_INFINITY;
			vented[q] = false;
			col[q] = -1;
			dv[q] = 0;
			if (v >= cap[q]) {
				mode[q] = FULL;
				phase[q] = top[q];
				gasVol[q] = 0;
				rep.level[q] = top[q];
			} else {
				mode[q] = 0;
				gasVol[q] = cap[q] - v;
				if (v > 0) rep.level[q] = phase[q] = level(t, q, pose, v) + h0;
				else phase[q] = bottom[q];
			}
		}
		// pockets of gas: two pools share one where an opening between them has gas on both sides of some of it; one that has
		// such a way to the sky is at one atmosphere
		for (int f = 0; f < flows; f++) {
			AircPortal p = t.portals[fPortal[f]];
			shape.set(p, pose, par.band);
			fHi[f] = shape.hi;
			int a = fA[f], b = fB[f];
			// a full pool's way up for gas: its opening that reaches highest, if that is at its top and leads higher or out
			if (a >= 0 && mode[a] == FULL && shape.hi >= top[a] - par.band && shape.hi > exitHi[a] && (b < 0 || top[b] > top[a] + par.band)) {
				exitHi[a] = shape.hi;
				exitTo[a] = b;
			}
			if (b >= 0 && mode[b] == FULL && shape.hi >= top[b] - par.band && shape.hi > exitHi[b] && (a < 0 || top[a] > top[b] + par.band)) {
				exitHi[b] = shape.hi;
				exitTo[b] = a;
			}
			if (a >= 0 && b >= 0 && gasVol[a] > 0 && gasVol[b] > 0 && shape.hi >= Math.max(phase[a], phase[b])) {
				int ra = find(a), rb = find(b);
				if (ra != rb) parent[rb] = ra;
			}
		}
		for (int f = 0; f < flows; f++) {
			int a = fA[f], b = fB[f];
			int q = b < 0 ? a : a < 0 ? b : -1;
			if (q >= 0 && gasVol[q] > 0 && fHi[f] >= Math.max(phase[q], 0)) vented[find(q)] = true;
		}
		for (int q = 0; q < n; q++) {
			int r = exitTo[q];
			// (each step of the way leads to a pool whose top is higher: it ends)
			while (r >= 0 && r != q && exitTo[r] != r) r = exitTo[r];
			thru[q] = r;
		}
		int groups = 0;
		for (int q = 0; q < n; q++) {
			int r = find(q);
			if (vented[r]) {
				kOf[q] = -1;
				continue;
			}
			if (r == q) {
				gN0[groups] = gVa0[groups] = gEps[groups] = gRatio[groups] = 0;
				gZmin[groups] = Double.MAX_VALUE;
				gCount[groups] = 0;
				gCol[groups] = -1;
				kOf[q] = groups++;
			}
		}
		for (int q = 0; q < n; q++) {
			int r = find(q);
			if (vented[r]) {
				air[q] = gasVol[q];
				pg0[q] = 0;
				continue;
			}
			int k = kOf[r];
			kOf[q] = k;
			gN0[k] += air[q] > 0 ? air[q] : 0;
			gVa0[k] += gasVol[q];
			gEps[k] += par.gasFloor * cap[q];
			gRatio[k] += ratio[q];
			gCount[k]++;
			if (bottom[q] < gZmin[k]) gZmin[k] = bottom[q];
		}
		double hmax = 0;
		for (int k = 0; k < groups; k++) {
			gP0[k] = (gN0[k] + gEps[k]) / (gVa0[k] + gEps[k]);
			gPg0[k] = (gP0[k] - 1.0) * atm;
		}
		for (int q = 0; q < n; q++) {
			int k = kOf[q];
			if (k >= 0) pg0[q] = gPg0[k];
			// what a full pool holds over its volume is its head: a level over its top
			z0[q] = mode[q] == FULL ? top[q] + (vol0[q] / cap[q] - 1.0) / par.slot : phase[q];
			head0[q] = z0[q] + pg0[q];
			if (head0[q] > hmax) hmax = head0[q];
			rep.gauge[q] = pg0[q];
		}

		// ---- the elements, from the closed forms at this state ----
		int activePortals = 0;
		final double k0 = par.cd * Math.sqrt(2 * par.g);
		for (int f = 0; f < flows; f++) {
			int a = fA[f], b = fB[f];
			double za = a < 0 ? 0 : z0[a], zb = b < 0 ? 0 : z0[b];
			AircPortal p = t.portals[fPortal[f]];
			double low = AircPortalFlow.lowest(p, pose);
			// (a pool without water is no side to pour from, whatever rounding makes of its level against the opening's foot)
			boolean wa = a < 0 || vol0[a] > 0, wb = b < 0 || vol0[b] > 0;
			if (!((wa && za > low) || (wb && zb > low))) continue;
			shape.set(p, pose, par.band);
			double lo = shape.lo, hi = shape.hi;
			if (!((wa && za > lo) || (wb && zb > lo))) continue;
			int before = elems;
			double ha = a < 0 ? 0 : head0[a], hb = b < 0 ? 0 : head0[b];
			double pa = a < 0 ? 0 : pg0[a], pb = b < 0 ? 0 : pg0[b];
			boolean ga = a < 0 || mode[a] != FULL, gb = b < 0 || mode[b] != FULL;
			double m1 = Math.min(Math.max(Math.min(za, zb), lo), hi);      // below: water on both sides
			double m2 = Math.min(Math.max(Math.max(za, zb), lo), hi);      // up to here: water on the side with the higher level
			// ... unless the other side is a full pool: it has no gas, its water is at its head whatever the height
			if (m2 > m1 && !(za > zb ? gb : ga)) m1 = m2;
			if (m1 > lo) {
				double d = ha - hb;
				add(DROWNED, a, b, k0 * shape.areaBetween(lo, m1) / Math.sqrt(Math.max(Math.abs(d), par.smallHead)), 0, f);
			}
			if (m2 > m1) {
				boolean aWet = za > zb;
				int wq = aWet ? a : b, gq = aWet ? b : a;
				double wH = aWet ? ha : hb, gP = aWet ? pb : pa;
				double neutral = wH - gP;                 // under this height the water's head is over the gas, above it under
				double d1 = neutral - m1, d2 = neutral - m2;
				if (d1 > 0) {
					double q = k0 * shape.rootSum(m1, Math.min(m2, neutral), neutral, true);
					if (q > 0) {
						add(JET, wq, gq, q / Math.max(d1, par.smallHead), m1, f);
						// the band's bottom is the far side's own water (not the sill): its level will most likely rise in the
						// step, which is the drowned piece (the two pieces are the same at the start)
						if (gq >= 0 && Math.min(za, zb) >= m1) eBr[elems - 1] = jetLast[f] >= 0 ? jetLast[f] : (byte) (rose[gq] ? 1 : 0);
					}
				}
				if (d2 < 0) {
					double q = k0 * shape.rootSum(Math.max(m1, neutral), m2, neutral, false);
					if (q > 0) add(GAS, gq, wq, q / Math.max(-d2, par.smallHead), m2, f);
				}
			}
			if (shape.normalUp > 0 && par.exchange > 0) {
				int up = shape.bAbove ? b : a, dn = shape.bAbove ? a : b;
				double zu = up < 0 ? 0 : z0[up], zd = dn < 0 ? 0 : z0[dn];
				// water above the opening, gas below it
				double topW = Math.min(Math.max(zu, lo), hi), topG = Math.min(Math.max(zd, lo), hi);
				if (topW > topG && (dn < 0 || mode[dn] != FULL)) {
					double am = shape.areaBetween(topG, topW);
					double dia = Math.sqrt(4 * am / Math.PI);
					double q = par.exchange * Math.sqrt(par.g * dia * dia * dia * dia * dia) * shape.normalUp;
					double depth = zu - lo;
					if (q > 0 && dn >= 0) {
						// as much as the water over the opening allows, and as the gas left under the ceiling below it does (each
						// a ramp over the band): whichever is less
						double gap = top[dn] - zd;
						add(SWAP, up, dn, q / Math.max(depth, par.band), lo, f);
						eC1[elems - 1] = q / Math.max(gap, par.band);
						eH1[elems - 1] = top[dn];
						double f0 = Math.min(depth / par.band, 1.0), f1 = Math.min(gap / par.band, 1.0);
						if (f1 < f0) eBr[elems - 1] = 1;
						else if (f1 == f0) eTie[elems - 1] = true;
					} else if (q > 0) add(SWAP, up, dn, q / Math.max(depth, par.band), lo, f);
				}
			}
			if (elems > before) activePortals++;
		}
		rep.active = activePortals;
		if (elems == 0) {
			finish(t, st, par, rep, dt, lk, null, 0, false);
			remember(st, pose, par, dt, rep);
			return;
		}

		// ---- the unknowns: the head of every pool an element touches, the gauge pressure of every pocket such a pool is in ----
		actives = 0;
		if (actPool.length < n) {
			actPool = new int[n];
			sysGroup = new int[n];
			tn = new int[n];
			tz = new double[n * NODES];
			tv = new double[n * NODES];
			ts = new double[n * NODES];
			tabooPool = new boolean[n];
			tabooGroup = new boolean[n];
			degree = new int[n + 1];
			queue = new int[n];
			placed = new int[n];
		}
		if (near.length < 2 * elems) near = new int[2 * elems];
		for (int e = 0; e < elems; e++) {
			int a = eSrc[e], b = eDst[e];
			if (a >= 0 && col[a] < 0) {
				col[a] = actives;
				actPool[actives++] = a;
			}
			if (b >= 0 && col[b] < 0) {
				col[b] = actives;
				actPool[actives++] = b;
			}
			// the pool the element's gas ends in has its pocket's pressure among the unknowns too
			byte kind = eKind[e];
			int g = kind == GAS ? gasTo(b) : kind == SWAP ? gasTo(a) : -1;
			if (g >= 0 && col[g] < 0) {
				col[g] = actives;
				actPool[actives++] = g;
			}
		}
		order();
		sysGroups = 0;
		for (int i = 0; i < actives; i++) {
			int k = kOf[actPool[i]];
			if (k >= 0 && gCol[k] < 0) {
				gCol[k] = actives + sysGroups;
				sysGroup[sysGroups++] = k;
			}
		}
		final int m = unknowns = actives + sysGroups;
		rep.unknowns = m;
		if (mat.length < m * m) mat = new double[m * m];
		if (rhs.length < m) {
			rhs = new double[m];
			y = new double[m];
			ya = new double[m];
		}
		if (vacRow.length < sysGroups * (m + 1)) vacRow = new double[sysGroups * (m + 1)];
		int margins = 2 * actives + 2 * elems + sysGroups;
		if (mKind.length < margins) {
			mKind = new int[margins];
			mRef = new int[margins];
			mAct = new int[margins];
			mVal = new double[margins];
			mVal0 = new double[margins];
			pickKind = new int[margins];
			pickRef = new int[margins];
			pickAct = new int[margins];
		}
		for (int i = 0; i < actives; i++) table(t, pose, par, i, actPool[i]);
		for (int e = 0; e < elems; e++) {
			if (!eTie[e]) continue;
			// which of the two runs out first: the same volume leaves the water above and the gas below
			int up = eSrc[e], dn = eDst[e], f = eFlow[e];
			if (swapLast[f] >= 0) eBr[e] = swapLast[f];
			else if (up < 0) eBr[e] = 1;
			else {
				stor(col[dn], dn);
				double sd = sS * (top[dn] - z0[dn]);
				stor(col[up], up);
				eBr[e] = (byte) (sd < sS * (z0[up] - eH[e]) ? 1 : 0);
			}
		}
		// the gas law P v = n + e (v the gas volume with its floor e) is a curve; between the state the step starts from and
		// the one it ends in it is exactly  v0 dPg / atm + Phat dv = dn  with Phat the pressure at the end. The step first takes
		// Phat near the pressure it starts with (the tangent); if the pressure the law gives for the volume solved is not the
		// one solved, it takes that pressure and solves again. After a tangent the volume is under the true one and so that
		// pressure over it: from there on the line is never softer than the gas (no overshoot), and it closes in from one side.
		// Phi is the highest pressure anything in this hull could put on the gas; Phat stays between the start and it.
		for (int g = 0; g < sysGroups; g++) {
			int k = sysGroup[g];
			gPhi[k] = Math.max(2.0 * gP0[k], 1.0 + 1.25 * Math.max(hmax - gZmin[k], 0.0) / atm);
			gPhat[k] = Math.min(gP0[k] * Math.min(Math.max(gRatio[k] / gCount[k], 1.0), 2.0), gPhi[k]);
			gRefined[k] = 0;
			gSeen[k] = false;
			gVac[k] = false;
		}
		for (int i = 0; i < actives; i++) {
			int q = actPool[i];
			mode0[q] = mode[q];
			y[i] = ya[i] = head0[q];
		}
		for (int g = 0; g < sysGroups; g++) y[actives + g] = ya[actives + g] = gPg0[sysGroup[g]];
		for (int e = 0; e < elems; e++) {
			eOn0[e] = eOn[e];
			eBr0[e] = eBr[e];
		}

		// ---- solve, check the pieces, solve again ----
		final double tol = par.deadBand;
		boolean path = false, singular = false;
		int solves = 0, stuck = 0, unsettled = 0, changed;
		// along the line: how much of the way from the start to the step's end is still to go (1 at the start)
		double left = 1.0;
		for (int e = 0; e < elems; e++) eStart[e] = flowOf(e, y);
		clearTaboo();
		while (true) {
			solves++;
			assemble(par, dt, lk);
			if (!solve(m)) {
				singular = true;
				changed = 1;
				break;
			}
			int count = margins(y, mVal, atm);
			changed = 0;
			for (int i = 0; i < count; i++) if (mVal[i] < -tol) changed++;
			if (changed == 0) unsettled = 0;
			else unsettled++;
			if (changed > 0 && !path && unsettled >= par.jointSolves) {
				// the pieces do not settle when all that fail are changed at once (this many solves in a row; settling and then
				// being unsettled by a corrected gas pressure is not that): start again from the state the step starts with
				// (every piece is right there) and walk in a straight line towards each solution, changing only the piece
				// whose edge is met first, at the point where it is met
				path = true;
				for (int i = 0; i < actives; i++) {
					int q = actPool[i];
					mode[q] = mode0[q];
					ya[i] = head0[q];
				}
				for (int g = 0; g < sysGroups; g++) {
					gVac[sysGroup[g]] = false;
					ya[actives + g] = gPg0[sysGroup[g]];
				}
				for (int e = 0; e < elems; e++) {
					eOn[e] = eOn0[e];
					eBr[e] = eBr0[e];
				}
				stuck = 0;
				left = 1.0;
				clearTaboo();
				if (solves >= par.maxSolves) break;
				continue;
			}
			if (changed > 0 && path) {
				margins(ya, mVal0, atm);
				// the piece whose edge the line meets first. A piece changed at this very point is not changed back while the
				// line stays there (several edges meet in a corner: the others are tried in turn)
				double lam = 2.0;
				int pick = -1;
				for (int pass = 0; pass < 2 && pick < 0; pass++) {
					if (pass == 1) clearTaboo();
					for (int i = 0; i < count; i++) {
						if (!(mVal[i] < -tol) || taboo(mKind[i], mRef[i])) continue;
						double from = Math.max(mVal0[i], 0.0), l = from / (from - mVal[i]);
						if (l < lam) {
							lam = l;
							pick = i;
						}
					}
				}
				if (lam < 1.0e-12) {
					// a corner: every piece that stands on its edge here and fails is changed, not one a solve (a hull that starts
					// with every pool exactly full has them all on an edge)
					stuck++;
					int picks = 0;
					for (int i = 0; i < count;) {
						int j = i, worst = -1;
						for (; j < count && mKind[j] == mKind[i] && mRef[j] == mRef[i]; j++) {
							if (mVal[j] < -tol && !taboo(mKind[j], mRef[j]) && Math.max(mVal0[j], 0.0) < 1.0e-12 * (Math.max(mVal0[j], 0.0) - mVal[j])
									&& (worst < 0 || mVal[j] < mVal[worst])) worst = j;
						}
						if (worst >= 0) {
							pickKind[picks] = mKind[worst];
							pickRef[picks] = mRef[worst];
							pickAct[picks++] = mAct[worst];
						}
						i = j;
					}
					for (int i = 0; i < picks; i++) {
						setTaboo(pickKind[i], pickRef[i]);
						apply(pickKind[i], pickRef[i], pickAct[i]);
					}
				} else {
					for (int i = 0; i < m; i++) ya[i] += lam * (y[i] - ya[i]);
					left *= 1.0 - Math.min(lam, 1.0);
					stuck = 0;
					clearTaboo();
					setTaboo(mKind[pick], mRef[pick]);
					apply(mKind[pick], mRef[pick], mAct[pick]);
				}
				if (stuck > par.maxStuck) break;
			} else if (changed > 0) {
				// of each piece's ways to fail, the one failed by most
				int picks = 0;
				for (int i = 0; i < count;) {
					int j = i, worst = -1;
					for (; j < count && mKind[j] == mKind[i] && mRef[j] == mRef[i]; j++) {
						if (mVal[j] < -tol && (worst < 0 || mVal[j] < mVal[worst])) worst = j;
					}
					if (worst >= 0) {
						pickKind[picks] = mKind[worst];
						pickRef[picks] = mRef[worst];
						pickAct[picks++] = mAct[worst];
					}
					i = j;
				}
				for (int i = 0; i < picks; i++) apply(pickKind[i], pickRef[i], pickAct[i]);
			}
			if (changed == 0 && path) {
				System.arraycopy(y, 0, ya, 0, m);
				left = 0;
			}
			if (changed == 0 && sysGroups > 0) changed = refine(par, dt, lk, rep);
			if (changed == 0 || solves >= par.maxSolves) break;
		}
		rep.solves = solves;
		rep.converged = changed == 0;
		// ---- the new state, from the flows of one solve. A line that was given up has come part of the way: at that point the
		// network's equations hold with the flows it started with still weighing `left`, so the flows less that share of the
		// starting ones are a step that stores exactly what flowed (part of the way is made; nothing is overdrawn) ----
		// A step given up before its line had come half way (stuck in a corner, or not given the solves) takes the last solve
		// instead, every flow scaled down together until no pool is overdrawn or overfilled: less exact, but water in is water
		// held and the hull does not stand still.
		boolean partWay = !rep.converged && path && !singular && left <= 0.5;
		if (!partWay) left = 0;
		finish(t, st, par, rep, dt, lk, singular ? null : partWay ? ya : y, left, !rep.converged && !partWay);
		remember(st, pose, par, dt, rep);
	}

	private void remember(AircState st, AircPose pose, AircParams par, double dt, AircFlowReport rep) {
		seenVersion = st.version();
		seenParams = par;
		seenDt = dt;
		seenH0 = pose.h0;
		seenUx = pose.ux;
		seenUy = pose.uy;
		seenUz = pose.uz;
	}

	private int find(int i) {
		while (parent[i] != i) {
			parent[i] = parent[parent[i]];
			i = parent[i];
		}
		return i;
	}

	/**
	 * Every box's lowest point along the pose's up and how far it reaches above that, and from them every pool's lowest and
	 * highest point; kept while the hull does not turn.
	 */
	private void heights(AircTopology t, AircPose pose) {
		if (pose.ux == heightUx && pose.uy == heightUy && pose.uz == heightUz) return;
		final double ux = pose.ux, uy = pose.uy, uz = pose.uz, ax = Math.abs(ux), ay = Math.abs(uy), az = Math.abs(uz);
		final AircBox[] units = t.units;
		for (int q = 0; q < pools; q++) {
			double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
			for (int i : t.poolUnits[q]) {
				AircBox b = units[i];
				double l = ux * (ux >= 0 ? b.x0 : b.x1) + uy * (uy >= 0 ? b.y0 : b.y1) + uz * (uz >= 0 ? b.z0 : b.z1);
				double e = ax * (b.x1 - b.x0) + ay * (b.y1 - b.y0) + az * (b.z1 - b.z0);
				unitLo[i] = l;
				unitReach[i] = e;
				if (l < lo) lo = l;
				if (l + e > hi) hi = l + e;
			}
			bottomU[q] = lo;
			topU[q] = hi;
		}
		heightUx = ux;
		heightUy = uy;
		heightUz = uz;
	}

	/**
	 * The water a pool holds under the level plane u.x = eta; the free surface there (the slope of that volume) into
	 * clip[AREA]. A box wholly under the plane is its volume and no more work: of a pool's boxes few are cut by one plane.
	 */
	private double volumeAt(AircTopology t, int q, AircPose p, double eta) {
		final double ux = p.ux, uy = p.uy, uz = p.uz;
		final AircBox[] units = t.units;
		final double[] low = unitLo, reach = unitReach;
		double v = 0, area = 0;
		for (int i : t.poolUnits[q]) {
			double d = eta - low[i];
			if (d <= 0) continue;
			AircBox b = units[i];
			if (d >= reach[i]) {
				v += (double) (b.x1 - b.x0) * (b.y1 - b.y0) * (b.z1 - b.z0);
				continue;
			}
			AircClip.signed(b.x1 - b.x0, b.y1 - b.y0, b.z1 - b.z0, ux, uy, uz, d, clip);
			v += clip[AircClip.VOL];
			area += clip[AircClip.AREA];
		}
		clip[AircClip.AREA] = area;
		return v;
	}

	/**
	 * The level (as u.x) a pool's water stands at: Newton on the volume with the free surface as its slope, kept inside a
	 * bracket, started from the last step's level, until a step is under 1e-13 m. That far, not to a tolerance on the volume:
	 * what such a tolerance leaves would be a small flow in every step of a hull at rest, which then would never sleep.
	 */
	private double level(AircTopology t, int q, AircPose pose, double v) {
		// (the last level is kept as a height over the pool's lowest point: that barely moves as the hull turns, u.x does; and
		// it is moved on by what the water has changed by since, over the free surface there was)
		double lo = bottomU[q], hi = topU[q], g = guess[q] + lo + (guessArea[q] > 0 ? (v - guessVol[q]) / guessArea[q] : 0);
		double eta = g > lo && g < hi ? g : lo + (hi - lo) * (v / t.poolVolume[q]);
		for (int i = 0; i < 80; i++) {
			double f = volumeAt(t, q, pose, eta) - v;
			if (f == 0) break;
			if (f > 0) hi = eta;
			else lo = eta;
			double area = clip[AircClip.AREA], next = area > 0 ? eta - f / area : Double.NaN;
			if (!(next > lo && next < hi)) {
				if (hi - lo <= 1.0e-13) break;
				next = 0.5 * (lo + hi);
			}
			boolean done = Math.abs(next - eta) <= 1.0e-13;
			eta = next;
			if (done) break;
		}
		guess[q] = eta - bottomU[q];
		guessVol[q] = v;
		guessArea[q] = clip[AircClip.AREA];
		return eta;
	}

	private void add(byte kind, int src, int dst, double c, double h, int flow) {
		int e = elems++;
		eKind[e] = kind;
		eSrc[e] = src;
		eDst[e] = dst;
		eC[e] = c;
		eH[e] = h;
		eC1[e] = 0;
		eH1[e] = 0;
		eOn[e] = true;
		eBr[e] = 0;
		eTie[e] = false;
		eFlow[e] = flow;
	}

	/**
	 * The level table of a pool: its true volume at its floor, its top, the level it starts with and a few levels about that;
	 * straight between them (a node between two pieces of one slope is dropped: a box upright has one piece).
	 */
	private void table(AircTopology t, AircPose pose, AircParams par, int i, int q) {
		final double zb = bottom[q], zt = top[q], cap = t.poolVolume[q];
		final double zc = Math.min(Math.max(z0[q], zb), zt);
		final int base = i * NODES;
		int cnt = 0, at = -1;
		tz[base + cnt++] = zb;
		for (int d = 0; d < ABOUT.length; d++) {
			if (d == ABOUT.length / 2 && zc > zb && zc < zt) {
				at = cnt;
				tz[base + cnt++] = zc;
			}
			double z = zc + ABOUT[d];
			if (z > zb && z < zt) tz[base + cnt++] = z;
		}
		tz[base + cnt++] = zt;
		for (int j = 0; j < cnt; j++) {
			if (j == 0) tv[base] = 0;
			else if (j == cnt - 1) tv[base + j] = cap;
			else if (j == at) tv[base + j] = Math.min(vol0[q], cap);
			else {
				tv[base + j] = Math.min(Math.max(volumeAt(t, q, pose, tz[base + j] - pose.h0), 0), cap);
			}
		}
		for (int j = 1; j < cnt - 1;) {
			double sl = (tv[base + j] - tv[base + j - 1]) / (tz[base + j] - tz[base + j - 1]);
			double sr = (tv[base + j + 1] - tv[base + j]) / (tz[base + j + 1] - tz[base + j]);
			if (Math.abs(sl - sr) <= 1.0e-9 * Math.max(sl, sr)) {
				for (int k = j; k < cnt - 1; k++) {
					tz[base + k] = tz[base + k + 1];
					tv[base + k] = tv[base + k + 1];
				}
				cnt--;
			} else j++;
		}
		// a piece flatter than the sliver (the tip of a wedge, where a tilted floor meets a wall) is joined to the one next to
		// it: the pieces must meet end to end, which a slope raised to a floor would not
		for (int j = 0; j < cnt - 1 && cnt > 2;) {
			if ((tv[base + j + 1] - tv[base + j]) / (tz[base + j + 1] - tz[base + j]) >= par.slot * cap) {
				j++;
				continue;
			}
			int gone = j + 1 < cnt - 1 ? j + 1 : j;
			for (int k = gone; k < cnt - 1; k++) {
				tz[base + k] = tz[base + k + 1];
				tv[base + k] = tv[base + k + 1];
			}
			cnt--;
			j = 0;
		}
		for (int j = 0; j < cnt - 1; j++) {
			ts[base + j] = Math.max((tv[base + j + 1] - tv[base + j]) / (tz[base + j + 1] - tz[base + j]), par.slot * cap);
		}
		tn[i] = cnt;
		if (mode[q] != FULL) {
			// the piece the level is in; on a node, the one under it if the water fell in the last step
			int j = 0;
			for (int k = 0; k < cnt - 1; k++) if (tz[base + k] <= zc) j = k;
			if (tz[base + j] == zc && j > 0 && !rose[q]) j--;
			mode[q] = j;
		}
	}

	/** The piece of a pool's storage in use: V = sV + sS (z - sZ); sKind 0 a piece of the table, 1 full, -1 dry. */
	private void stor(int i, int q) {
		final int base = i * NODES, md = mode[q];
		final double sliver = slot * topo.poolVolume[q];
		if (md == FULL) {
			sS = sliver;
			sV = topo.poolVolume[q];
			sZ = tz[base + tn[i] - 1];
			sKind = 1;
		} else if (md < 0) {
			sS = sliver;
			sV = 0;
			sZ = tz[base];
			sKind = -1;
		} else {
			sS = ts[base + md];
			sV = tv[base + md];
			sZ = tz[base + md];
			sKind = 0;
		}
	}

	private double coef(int e) {
		return eKind[e] == SWAP && eBr[e] == 1 ? eC1[e] : eC[e];
	}

	/** Where gas given to pool q ends (see {@link #thru}); the outside stays the outside. */
	private int gasTo(int q) {
		return q < 0 ? q : thru[q];
	}

	private int colPg(int q) {
		if (q < 0) return -1;
		int k = kOf[q];
		return k < 0 ? -1 : gCol[k];
	}

	/** The drive of an element as (unknown t1 times v1) + (unknown t2 times v2) + tc; -1 = no unknown (the sea, the sky). */
	private void terms(int e) {
		int a = eSrc[e], b = eDst[e];
		switch (eKind[e]) {
			case DROWNED -> {
				t1 = a < 0 ? -1 : col[a];
				v1 = 1;
				t2 = b < 0 ? -1 : col[b];
				v2 = -1;
				tc = 0;
			}
			case JET -> {
				// (Ha - max(Hb, Pgb + h)): piece 0 the far side's gas, piece 1 the far side's water
				t1 = a < 0 ? -1 : col[a];
				v1 = 1;
				v2 = -1;
				if (eBr[e] == 0) {
					t2 = colPg(b);
					tc = -eH[e];
				} else {
					t2 = b < 0 ? -1 : col[b];
					tc = 0;
				}
			}
			case GAS -> {
				// gas from src into the water of dst: (Pg_src + h - H_dst)
				t1 = colPg(a);
				v1 = 1;
				t2 = b < 0 ? -1 : col[b];
				v2 = -1;
				tc = eH[e];
			}
			default -> {
				// exchange: the water over the opening (z_up - h) = H_up - Pg_up - h; or the gas left under the ceiling below,
				// (top - z_dn) = top - H_dn + Pg_dn
				if (eBr[e] == 1) {
					t1 = b < 0 ? -1 : col[b];
					v1 = -1;
					t2 = colPg(b);
					v2 = 1;
					tc = eH1[e];
				} else {
					t1 = a < 0 ? -1 : col[a];
					v1 = 1;
					t2 = colPg(a);
					v2 = -1;
					tc = -eH[e];
				}
			}
		}
	}

	/** The flow of an element at the point pt by the piece it is on (water, or the volume of gas for a bubble element). */
	private double flowOf(int e, double[] pt) {
		double d = drive(e, pt);
		return eKind[e] == DROWNED ? eC[e] * d : coef(e) * Math.max(d, 0.0);
	}

	private double drive(int e, double[] pt) {
		terms(e);
		return (t1 >= 0 ? v1 * pt[t1] : 0) + (t2 >= 0 ? v2 * pt[t2] : 0) + tc;
	}

	private void put(int row, double c) {
		if (row < 0) return;
		final int m = unknowns;
		if (t1 >= 0) mat[row * m + t1] += c * v1;
		if (t2 >= 0) mat[row * m + t2] += c * v2;
		rhs[row] -= c * tc;
	}

	private void assemble(AircParams par, double dt, double lk) {
		final int m = unknowns;
		final double atm = par.atmHead;
		final double[] cap = topo.poolVolume;
		Arrays.fill(mat, 0, m * m, 0.0);
		Arrays.fill(rhs, 0, m, 0.0);
		for (int i = 0; i < actives; i++) {
			int q = actPool[i];
			stor(i, q);
			// V_new - V0 + dt (out - in) = 0;  z = H - Pg
			mat[i * m + i] += sS;
			int k = kOf[q], c = k < 0 ? -1 : gCol[k];
			if (c >= 0) mat[i * m + c] -= sS;
			rhs[i] += vol0[q] - sV + sS * sZ;
			if (c >= 0) {
				// the gas row. With the leak (towards one atmosphere in the gas's own volume) the gas law at the end of the
				// step, (1 + lk) P v - lk v = n0 + e + dn, about the start with the chord's pressure Phat for the change of
				// volume: (1 + lk) [P0 v0 + v0 (Pg - Pg0) / atm + Phat dv] - lk (v0 + dv) = n0 + e + dn, dv = -sum (V_new - V0)
				double cP = (1.0 + lk) * gPhat[k] - lk;
				double g0 = Math.min(vol0[q], cap[q]);            // the water that takes the gas's room: none of the sliver
				if (sKind == 0) {
					mat[c * m + i] -= cP * sS;
					mat[c * m + c] += cP * sS;
					rhs[c] += cP * (sV - g0 - sS * sZ);
				} else rhs[c] += cP * ((sKind == 1 ? cap[q] : 0.0) - g0);
			}
		}
		for (int g = 0; g < sysGroups; g++) {
			int k = sysGroup[g], c = actives + g;
			double vae = gVa0[k] + gEps[k];
			mat[c * m + c] += (1.0 + lk) * vae / atm;
			rhs[c] += (1.0 + lk) * vae * gPg0[k] / atm - (1.0 + lk) * gP0[k] * vae + lk * vae + (gN0[k] + gEps[k]);
		}
		for (int e = 0; e < elems; e++) {
			if (!eOn[e]) continue;
			terms(e);
			int a = eSrc[e], b = eDst[e];
			double c = dt * coef(e);
			byte kind = eKind[e];
			if (kind != GAS) {
				put(a < 0 ? -1 : col[a], c);
				put(b < 0 ? -1 : col[b], -c);
			}
			if (kind == GAS || kind == SWAP) {
				// gas: a bubble element from src to dst, an exchange from dst (below) to src (above); the amount is the volume
				// times the pressure of where it leaves
				int ga = kind == GAS ? a : b, gb = gasTo(kind == GAS ? b : a);
				double psrc = ga < 0 ? 1.0 : pg0[ga] / atm + 1.0;
				put(colPg(ga), c * psrc);
				put(colPg(gb), -c * psrc);
			}
		}
		for (int g = 0; g < sysGroups; g++) {
			int k = sysGroup[g], c = actives + g;
			if (!gVac[k]) continue;
			// held at a vacuum; the row the gas law gave is kept to see when the law would have it back above one
			System.arraycopy(mat, c * m, vacRow, g * (m + 1), m);
			vacRow[g * (m + 1) + m] = rhs[c];
			Arrays.fill(mat, c * m, c * m + m, 0.0);
			mat[c * m + c] = 1.0;
			rhs[c] = -atm;
		}
	}

	/**
	 * Numbers the pools solved for so that pools joined by an element are near each other (breadth first from a pool with
	 * few neighbours, then reversed): a hull is long and its rooms touch their neighbours only, so the matrix of the pools
	 * becomes a narrow band, and a step costs in proportion to the pools, not to their cube.
	 */
	private void order() {
		final int n = actives;
		Arrays.fill(degree, 0, n + 1, 0);
		for (int e = 0; e < elems; e++) {
			int a = eSrc[e], b = eDst[e];
			if (eKind[e] == GAS || a < 0 || b < 0) continue;
			degree[col[a] + 1]++;
			degree[col[b] + 1]++;
		}
		for (int i = 0; i < n; i++) degree[i + 1] += degree[i];
		// degree[i] = where pool i's neighbours start in near; placed[i] = how many are in
		Arrays.fill(placed, 0, n, 0);
		for (int e = 0; e < elems; e++) {
			int a = eSrc[e], b = eDst[e];
			if (eKind[e] == GAS || a < 0 || b < 0) continue;
			int ca = col[a], cb = col[b];
			near[degree[ca] + placed[ca]++] = cb;
			near[degree[cb] + placed[cb]++] = ca;
		}
		Arrays.fill(placed, 0, n, -1);
		int head = 0, tail = 0;
		while (tail < n) {
			int start = -1;
			for (int i = 0; i < n; i++) {
				if (placed[i] < 0 && (start < 0 || degree[i + 1] - degree[i] < degree[start + 1] - degree[start])) start = i;
			}
			placed[start] = tail;
			queue[tail++] = start;
			while (head < tail) {
				int i = queue[head++], first = tail;
				for (int k = degree[i]; k < degree[i + 1]; k++) {
					int j = near[k];
					if (placed[j] >= 0) continue;
					placed[j] = tail;
					// among the neighbours just found, those with fewer neighbours first
					int at = tail++, dj = degree[j + 1] - degree[j];
					while (at > first && degree[queue[at - 1] + 1] - degree[queue[at - 1]] > dj) {
						queue[at] = queue[at - 1];
						at--;
					}
					queue[at] = j;
				}
			}
		}
		// queue[i] = the old number of the pool that comes i-th; reversed
		for (int i = 0; i < n; i++) placed[i] = actPool[queue[n - 1 - i]];
		System.arraycopy(placed, 0, actPool, 0, n);
		for (int i = 0; i < n; i++) col[actPool[i]] = i;
		band = 0;
		for (int e = 0; e < elems; e++) {
			int a = eSrc[e], b = eDst[e];
			if (eKind[e] == GAS || a < 0 || b < 0) continue;
			band = Math.max(band, Math.abs(col[a] - col[b]));
		}
	}

	/**
	 * The linear system, in place; the answer into y. False: singular or not a number. The pools come first, numbered into a
	 * band, and are eliminated without exchanging rows: every column of theirs is its pool's storage plus the coefficients
	 * of the elements its head drives on the diagonal and minus those coefficients in the rows of the pools at the other
	 * ends, so the diagonal outweighs the rest of its column and stays so as columns are eliminated. The gas pockets (few,
	 * each tied to all its pools) are a border: carried along, then solved among themselves with row exchanges.
	 */
	private boolean solve(int m) {
		final double[] a = mat, b = rhs;
		final int n1 = plainSolve ? 0 : actives, w = band;
		for (int c = 0; c < n1; c++) {
			double d = a[c * m + c];
			if (!(Math.abs(d) > 1.0e-300)) return false;
			int last = Math.min(n1 - 1, c + w);
			for (int r = c + 1; r < m; r++) {
				if (r > last && r < n1) {
					r = n1 - 1;
					continue;
				}
				double f = a[r * m + c];
				if (f == 0) continue;
				f /= d;
				for (int j = c + 1; j <= last; j++) a[r * m + j] -= f * a[c * m + j];
				for (int j = n1; j < m; j++) a[r * m + j] -= f * a[c * m + j];
				b[r] -= f * b[c];
			}
		}
		for (int c = n1; c < m; c++) {
			int piv = c;
			double best = Math.abs(a[c * m + c]);
			for (int r = c + 1; r < m; r++) {
				double v = Math.abs(a[r * m + c]);
				if (v > best) {
					best = v;
					piv = r;
				}
			}
			if (!(best > 1.0e-300)) return false;
			if (piv != c) {
				for (int j = c; j < m; j++) {
					double s = a[c * m + j];
					a[c * m + j] = a[piv * m + j];
					a[piv * m + j] = s;
				}
				double s = b[c];
				b[c] = b[piv];
				b[piv] = s;
			}
			double d = a[c * m + c];
			for (int r = c + 1; r < m; r++) {
				double f = a[r * m + c];
				if (f == 0) continue;
				f /= d;
				for (int j = c + 1; j < m; j++) a[r * m + j] -= f * a[c * m + j];
				b[r] -= f * b[c];
			}
		}
		for (int r = m - 1; r >= 0; r--) {
			double s = b[r];
			if (r >= n1) for (int j = r + 1; j < m; j++) s -= a[r * m + j] * y[j];
			else {
				for (int j = r + 1, last = Math.min(n1 - 1, r + w); j <= last; j++) s -= a[r * m + j] * y[j];
				for (int j = n1; j < m; j++) s -= a[r * m + j] * y[j];
			}
			s /= a[r * m + r];
			if (!Double.isFinite(s)) return false;
			y[r] = s;
		}
		return true;
	}

	private void margin(int i, int kind, int ref, int act, double[] out, double v) {
		mKind[i] = kind;
		mRef[i] = ref;
		mAct[i] = act;
		out[i] = v;
	}

	/**
	 * Every way a piece in use can stop being the right one, at the point pt: which piece (kind 0 a pool, 1 an element, 2 a
	 * pocket), what to change it to, and by how many metres of head it still holds (negative: it has failed). The order
	 * depends on the pieces in use only.
	 */
	private int margins(double[] pt, double[] out, double atm) {
		int i = 0;
		final int m = unknowns;
		for (int a = 0; a < actives; a++) {
			int q = actPool[a], k = kOf[q];
			double z = pt[a] - (k >= 0 ? pt[gCol[k]] : 0.0);
			int md = mode[q], base = a * NODES, pieces = tn[a] - 1;
			if (md == FULL) margin(i++, 0, a, pieces - 1, out, z - tz[base + pieces]);
			else if (md < 0) margin(i++, 0, a, 0, out, tz[base] - z);
			else {
				double s = ts[base + md], v = tv[base + md] + s * (z - tz[base + md]);
				margin(i++, 0, a, md + 1 < pieces ? md + 1 : FULL, out, (tv[base + md + 1] - v) / s);
				margin(i++, 0, a, md - 1, out, (v - tv[base + md]) / s);
			}
		}
		for (int e = 0; e < elems; e++) {
			byte kind = eKind[e];
			if (kind == DROWNED) continue;
			int a = eSrc[e], b = eDst[e];
			boolean on = eOn[e];
			int br = eBr[e];
			if (kind == JET) {
				double ha = a < 0 ? 0 : pt[col[a]], hb = b < 0 ? 0 : pt[col[b]];
				int cb = colPg(b);
				double gb = (cb >= 0 ? pt[cb] : 0) + eH[e];
				if (!on) margin(i++, 1, e, 2 | (hb > gb ? 1 : 0), out, Math.max(hb, gb) - ha);
				else if (br == 0) {
					margin(i++, 1, e, 2 | 1, out, gb - hb);
					margin(i++, 1, e, 0, out, ha - gb);
				} else {
					margin(i++, 1, e, 2, out, hb - gb);
					margin(i++, 1, e, 1, out, ha - hb);
				}
			} else if (kind == SWAP && b >= 0) {
				int ca = colPg(a), cb = colPg(b);
				double f0 = eC[e] * ((a < 0 ? 0 : pt[col[a]]) - (ca >= 0 ? pt[ca] : 0) - eH[e]);
				double f1 = eC1[e] * (eH1[e] - pt[col[b]] + (cb >= 0 ? pt[cb] : 0));
				double sc = Math.max(eC[e], eC1[e]);
				if (!on) margin(i++, 1, e, 2 | (f1 < f0 ? 1 : 0), out, -Math.min(f0, f1) / sc);
				else {
					double fb = br == 1 ? f1 : f0, fo = br == 1 ? f0 : f1;
					margin(i++, 1, e, 2 | (1 - br), out, (fo - fb) / sc);
					margin(i++, 1, e, br, out, fb / sc);
				}
			} else {
				double dr = drive(e, pt);
				margin(i++, 1, e, (on ? 0 : 2) | br, out, on ? dr : -dr);
			}
		}
		for (int g = 0; g < sysGroups; g++) {
			int k = sysGroup[g], c = actives + g;
			if (!gVac[k]) margin(i++, 2, k, 1, out, pt[c] + atm);
			else {
				// the pressure the gas law would give with everything else as it is: back above a vacuum, the hold ends
				int base = g * (m + 1);
				double s = vacRow[base + m], d = vacRow[base + c];
				for (int j = 0; j < m; j++) if (j != c) s -= vacRow[base + j] * pt[j];
				margin(i++, 2, k, 0, out, d > 0 ? -atm - s / d : 0.0);
			}
		}
		return i;
	}

	private void apply(int kind, int ref, int act) {
		if (kind == 0) mode[actPool[ref]] = act;
		else if (kind == 1) {
			eOn[ref] = (act & 2) != 0;
			eBr[ref] = (byte) (act & 1);
		} else gVac[ref] = act == 1;
	}

	private boolean taboo(int kind, int ref) {
		return kind == 0 ? tabooPool[ref] : kind == 1 ? tabooElem[ref] : tabooGroup[ref];
	}

	private void setTaboo(int kind, int ref) {
		if (kind == 0) tabooPool[ref] = true;
		else if (kind == 1) tabooElem[ref] = true;
		else tabooGroup[ref] = true;
	}

	private void clearTaboo() {
		Arrays.fill(tabooPool, 0, Math.min(tabooPool.length, pools), false);
		Arrays.fill(tabooElem, 0, elems, false);
		Arrays.fill(tabooGroup, 0, Math.min(tabooGroup.length, pools), false);
	}

	/** The gas each pocket gains through the elements at the point pt, into gDn (amounts at one atmosphere). */
	private void gasMoved(double[] pt, double dt, double atm) {
		for (int g = 0; g < sysGroups; g++) gDn[sysGroup[g]] = 0;
		for (int e = 0; e < elems; e++) {
			byte kind = eKind[e];
			if (!eOn[e] || (kind != GAS && kind != SWAP)) continue;
			double f = coef(e) * Math.max(drive(e, pt), 0.0);
			int ga = kind == GAS ? eSrc[e] : eDst[e], gb = gasTo(kind == GAS ? eDst[e] : eSrc[e]);
			double amount = dt * f * (ga < 0 ? 1.0 : pg0[ga] / atm + 1.0);
			if (ga >= 0 && kOf[ga] >= 0) gDn[kOf[ga]] -= amount;
			if (gb >= 0 && kOf[gb] >= 0) gDn[kOf[gb]] += amount;
		}
	}

	/** The gas volume each pocket has gained at the point pt (its pools' water by the pieces in use), into gVnew. */
	private void gasRoom(double[] pt) {
		for (int g = 0; g < sysGroups; g++) gVnew[sysGroup[g]] = 0;
		for (int i = 0; i < actives; i++) {
			int q = actPool[i], k = kOf[q];
			if (k < 0) continue;
			stor(i, q);
			double g0 = Math.min(vol0[q], topo.poolVolume[q]);
			double v = sKind == 0 ? sV + sS * (pt[i] - pt[gCol[k]] - sZ) : sKind == 1 ? topo.poolVolume[q] : 0.0;
			gVnew[k] -= v - g0;
		}
	}

	/**
	 * The pieces have settled: is each squeezed gas at the pressure its law gives for the volume and the amount solved? If
	 * not, the pressure it is solved with is corrected. Returns how many were.
	 */
	private int refine(AircParams par, double dt, double lk, AircFlowReport rep) {
		final double atm = par.atmHead;
		int changed = 0;
		gasMoved(y, dt, atm);
		gasRoom(y);
		for (int g = 0; g < sysGroups; g++) {
			int k = sysGroup[g];
			if (gVac[k] || gRefined[k] >= par.maxRefines) continue;
			double room = gVnew[k], vae = gVa0[k] + gEps[k], vEnd = vae + room;
			double pm = y[actives + g] / atm + 1.0, nEnd = gN0[k] + gEps[k] + gDn[k];
			// only a gas that is squeezed, or one that gas comes into at a pressure above the one it is solved with (a pocket
			// just forming under the sea: its room grows, but at the pressure of the water round it, not at the one it began
			// with); one that simply expands is on its tangent, which is never softer than the gas. And only one that still has
			// gas: of a pocket that bubbled itself empty in this step the law says nothing
			if (!(room < 0 || (gDn[k] > 0 && pm > gPhat[k])) || !(nEnd > 0)) continue;
			double pt = vEnd > 0 ? Math.max((nEnd + lk * vEnd) / ((1.0 + lk) * vEnd), 0.0) : gPhi[k];
			if (!(Math.abs(pt - pm) * atm > Math.max(par.refineHead, par.refineShare * Math.abs(pm - gP0[k]) * atm))) continue;
			double next = Math.min(pt, gPhi[k]);
			if (gSeen[k] && Math.abs(pm - gSeenP[k]) > 1.0e-12 && vEnd > 0) {
				// two solves: within one set of pieces the network answers a pressure with a volume and an amount along a
				// straight line, and where that line meets the gas law is the end pressure itself
				double sv = (vEnd - gSeenV[k]) / (pm - gSeenP[k]), sn = (nEnd - gSeenN[k]) / (pm - gSeenP[k]);
				double a2 = (1.0 + lk) * sv, a1 = (1.0 + lk) * (vEnd - sv * pm) - lk * sv - sn, a0 = -lk * (vEnd - sv * pm) - (nEnd - sn * pm);
				double best = Double.NaN;
				if (Math.abs(a2) > 1.0e-300) {
					double disc = a1 * a1 - 4.0 * a2 * a0;
					if (disc >= 0) {
						double r = Math.sqrt(disc);
						for (int s = 0; s < 2; s++) {
							double root = (-a1 + (s == 0 ? r : -r)) / (2 * a2);
							if (root > 0 && vEnd + sv * (root - pm) > 0 && (Double.isNaN(best) || Math.abs(root - pt) < Math.abs(best - pt))) best = root;
						}
					}
				} else if (Math.abs(a1) > 1.0e-300 && -a0 / a1 > 0) best = -a0 / a1;
				if (best >= Math.min(pm, pt) && best <= Math.max(pm, pt)) next = Math.min(best, gPhi[k]);
			}
			// never softer than the tangent
			next = Math.max(next, gP0[k]);
			gSeen[k] = true;
			gSeenP[k] = pm;
			gSeenV[k] = vEnd;
			gSeenN[k] = nEnd;
			if (Math.abs(next - gPhat[k]) > 1.0e-12 * Math.max(next, 1.0)) {
				gPhat[k] = next;
				gRefined[k]++;
				rep.refines++;
				changed++;
			}
		}
		return changed;
	}

	/**
	 * The new amounts from the flows at the point pt (null: no element flowed, or no solve was to be had: only the seeping of
	 * trapped gas), the report, and what the next step wants remembered.
	 */
	private void finish(AircTopology t, AircState st, AircParams par, AircFlowReport rep, double dt, double lk, double[] pt, double left, boolean limit) {
		final double[] water = st.water, air = st.air, cap = t.poolVolume;
		final double atm = par.atmHead;
		final int n = pools;
		Arrays.fill(jetLast, (byte) -1);
		Arrays.fill(swapLast, (byte) -1);
		if (pt != null) {
			double scale = 1.0;
			for (int e = 0; e < elems; e++) eNow[e] = (eOn[e] ? flowOf(e, pt) : 0.0) - left * eStart[e];
			if (limit) {
				for (int e = 0; e < elems; e++) {
					if (eKind[e] == GAS) continue;
					if (eSrc[e] >= 0) dv[eSrc[e]] -= dt * eNow[e];
					if (eDst[e] >= 0) dv[eDst[e]] += dt * eNow[e];
				}
				for (int i = 0; i < actives; i++) {
					int q = actPool[i];
					double room = cap[q] * (1.0 + par.slot * 1.0e4) - vol0[q];
					// (an overdraft within rounding is no reason to hold the whole hull back: the clamp below takes it)
					if (dv[q] < -vol0[q] - 1.0e-9 * cap[q]) scale = Math.min(scale, vol0[q] / -dv[q]);
					else if (dv[q] > room) scale = Math.min(scale, Math.max(room, 0.0) / dv[q]);
					dv[q] = 0;
				}
			}
			for (int g = 0; g < sysGroups; g++) gDn[sysGroup[g]] = 0;
			for (int e = 0; e < elems; e++) {
				byte kind = eKind[e];
				double f = scale * eNow[e];
				if (f == 0) continue;
				int a = eSrc[e], b = eDst[e], fl = eFlow[e], pi = fPortal[fl];
				boolean forward = a == fA[fl];
				if (kind != GAS) {
					if (a >= 0) dv[a] -= dt * f;
					if (b >= 0) dv[b] += dt * f;
					rep.water[pi] += forward ? f : -f;
					if (kind == SWAP) rep.exchange[pi] += forward ? f : -f;
					if (a < 0 || b < 0) {
						if (a < 0 == f > 0) rep.seaIn += dt * Math.abs(f);
						else rep.seaOut += dt * Math.abs(f);
					}
					if (kind == JET && eOn[e]) jetLast[fl] = eBr[e];
					if (kind == SWAP && eOn[e]) swapLast[fl] = eBr[e];
				}
				if (kind == GAS || kind == SWAP) {
					int ga = kind == GAS ? a : b, gb = gasTo(kind == GAS ? b : a);
					double amount = dt * f * (ga < 0 ? 1.0 : pg0[ga] / atm + 1.0);
					if (ga == fA[fl]) rep.gasAB[pi] += f;
					else rep.gasBA[pi] += f;
					if (gb < 0 || kOf[gb] < 0) rep.gasOut += amount;
					if (ga >= 0 && kOf[ga] >= 0) gDn[kOf[ga]] -= amount;
					if (gb >= 0 && kOf[gb] >= 0) gDn[kOf[gb]] += amount;
				}
			}
		}
		boolean still = true, changed = false;
		double loss = 0;
		for (int g = 0; g < sysGroups && pt != null; g++) gVnew[sysGroup[g]] = gVa0[sysGroup[g]];
		for (int q = 0; q < n; q++) {
			double before = water[q];
			if (dv[q] != 0) {
				// over the volume: the sliver that is a full pool's head, kept. Under nothing: what a pool that ran dry inside
				// the step was short of (its head went under its floor), dropped and counted
				double v = vol0[q] + dv[q], c = Math.min(Math.max(v, 0.0), cap[q] * (1.0 + par.slot * 1.0e4));
				loss += Math.abs(c - v);
				water[q] = c;
				int k = kOf[q];
				if (k >= 0 && gCol[k] >= 0) gVnew[k] += (cap[q] - Math.min(c, cap[q])) - gasVol[q];
			}
			rose[q] = dv[q] >= 0;
			ratio[q] = 1.0;
			if (water[q] != before) {
				changed = true;
				if (Math.abs(water[q] - before) > par.quiet * cap[q]) still = false;
			}
		}
		rep.loss = loss;
		for (int g = 0; g < sysGroups && pt != null; g++) {
			int k = sysGroup[g];
			double eps = gEps[k], vg = Math.max(gVnew[k], 0.0);
			double nk = Math.max((gN0[k] + eps + gDn[k] + lk * (vg + eps)) / (1.0 + lk) - eps, 0.0);
			// no pocket keeps more gas than the highest pressure the hull could put on it would hold in its room
			double most = gPhi[k] * (vg + eps) - eps;
			if (nk > most) {
				rep.gasLoss += nk - most;
				nk = most;
			}
			gPn[k] = (nk + eps) / (vg + eps);
			gRatio[k] = gVac[k] || !(gP0[k] > 0) ? 1.0 : (pt[actives + g] / atm + 1.0) / gP0[k];
		}
		for (int q = 0; q < n; q++) {
			double before = air[q], room = cap[q] - Math.min(water[q] > 0 ? water[q] : 0, cap[q]);
			int k = kOf[q];
			if (k < 0) air[q] = room;
			else if (pt != null && gCol[k] >= 0) {
				double e = par.gasFloor * cap[q];
				air[q] = Math.max(gPn[k] * (room + e) - e, 0.0);
				ratio[q] = gRatio[k];
				rep.gauge[q] = (gPn[k] - 1.0) * atm;
			} else if (lk > 0) air[q] = ((air[q] > 0 ? air[q] : 0) + lk * room) / (1.0 + lk);
			if (Math.abs(air[q] - before) > par.quiet * cap[q]) still = false;
		}
		rep.changed = changed;
		quiet = still && rep.converged;
	}
}
