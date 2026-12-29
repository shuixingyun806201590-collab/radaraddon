package com.yourname.radaraddon.ai.acm;

import java.io.FileInputStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Harness for tools/ai/test_acm_a1a2.py. Compiled together with the REAL pure ACM classes (and tiny Minecraft
 * stubs for the SavedData round trip). Usage: java ... AcmHarness <group|all> <wez.json path>.
 * Prints PASS/FAIL per check; exit 1 on any failure.
 */
public final class AcmHarness {
	private static int fails;
	private static int passes;
	private static String wezPath;

	private static void check(boolean ok, String name) {
		if (ok) {
			passes++;
		} else {
			fails++;
			System.out.println("FAIL " + name);
		}
	}

	private static AcmSelf self(double x, double y, double z, double vx, double vz, long tick) {
		double sp = Math.hypot(vx, vz);
		double nx = sp > 1e-9 ? vx / sp : 0;
		double nz = sp > 1e-9 ? vz / sp : 1;
		return new AcmSelf(x, y, z, vx, 0, vz, nx, 0, nz, sp, 60.0, tick, 1L, 1);
	}

	private static AcmObservation obs(long id, double x, double y, double z, int src, long tick) {
		return new AcmObservation(id, x, y, z, 1.0, 0, 0, src == AcmObservation.VISUAL ? 1 : Double.NaN, 0, 0,
				src == AcmObservation.VISUAL ? 2.0 : 20.0, src, tick);
	}

	public static void main(String[] args) throws Exception {
		String group = args.length > 0 ? args[0] : "all";
		wezPath = args.length > 1 ? args[1] : null;
		boolean all = group.equals("all");
		if (all || group.equals("perception")) perception();
		if (all || group.equals("datalink")) datalink();
		if (all || group.equals("threat")) threat();
		if (all || group.equals("defense")) defense();
		if (all || group.equals("wez")) wez();
		if (all || group.equals("fire")) fire();
		if (all || group.equals("support")) support();
		if (all || group.equals("brain")) brain();
		if (all || group.equals("toggle")) toggle();
		System.out.println("checks passed " + passes + " failed " + fails);
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- perception
	static void perception() {
		AcmPerception p = new AcmPerception();
		check(p.contacts(0).isEmpty(), "perception empty without reports");
		check(AcmPerception.visualAllowed(1500, true), "visual inside 2000 with LOS");
		check(!AcmPerception.visualAllowed(2500, true), "no visual beyond 2000");
		check(!AcmPerception.visualAllowed(800, false), "no visual without LOS");
		p.observe(obs(7, 100, 200, 0, AcmObservation.VISUAL, 0));
		List<AcmContact> c = p.contacts(0);
		check(c.size() == 1 && c.get(0).visual && !c.get(0).radarTrack && Math.abs(c.get(0).uncertainty - 2.0) < 1e-9,
				"visual report makes a visual contact with small error");
		check(c.size() == 1 && Double.isFinite(c.get(0).nx), "visual contact carries nose");
		c = p.contacts(15);
		check(c.size() == 1 && !c.get(0).visual && Double.isNaN(c.get(0).nx), "visual flag expires after 10 ticks");
		check(c.size() == 1 && Math.abs(c.get(0).x - 115.0) < 1e-9, "contact extrapolated along last velocity");
		check(c.size() == 1 && Math.abs(c.get(0).uncertainty - (2.0 + 0.6 * 15)) < 1e-9, "uncertainty grows with age");
		check(p.contacts(150).size() == 1, "still remembered at 150 ticks");
		check(p.contacts(201).isEmpty() && p.trackCount() == 0, "dropped after timeout");
		p.observe(obs(8, 1000, 200, 0, AcmObservation.RADAR, 300));
		c = p.contacts(300);
		check(c.size() == 1 && c.get(0).radarTrack && !c.get(0).visual && Double.isNaN(c.get(0).nx),
				"radar report: radar track, no nose");
		AcmPerception q = new AcmPerception();
		q.rwr(new AcmRwr(AcmRwr.KIND_FCR, 2, 90.0, true, false, false, 0L, AcmRwr.BAND_UNKNOWN, 10), 0, 200, 0);
		check(q.contacts(10).isEmpty(), "non-localized RWR gives no contact");
		q.rwr(new AcmRwr(AcmRwr.KIND_FCR, 2, 90.0, true, false, true, 55L, AcmRwr.BAND_MID, 11), 0, 200, 0);
		c = q.contacts(11);
		check(c.size() == 1 && c.get(0).shipId == 55L && c.get(0).uncertainty >= 700 && !c.get(0).visual
				&& !c.get(0).radarTrack, "localized RWR emitter: coarse contact with large error");
		check(c.size() == 1 && Math.abs(c.get(0).z - 3500.0) < 1.0, "RWR bearing atan2(z,x) convention");
		check(q.contacts(11 + AcmTrack.DROP_TICKS + 1).isEmpty(), "RWR contact dropped when the emitter goes quiet");
	}

	static void datalink() {
		AcmDatalink.clearAll();
		AcmContact seen = new AcmContact(9, 500, 200, 0, 0, 0, 0, Double.NaN, Double.NaN, Double.NaN, 2, true, false,
				false, 100);
		AcmContact rwrOnly = new AcmContact(10, 900, 200, 0, 0, 0, 0, Double.NaN, Double.NaN, Double.NaN, 1500, false,
				false, false, 100);
		List<AcmContact> list = new ArrayList<>();
		list.add(seen);
		list.add(rwrOnly);
		AcmDatalink.publish("w", 1L, 101L, 100, list);
		List<AcmObservation> mate = AcmDatalink.collect("w", 1L, 102L, 105);
		check(mate.size() == 1 && mate.get(0).shipId == 9 && mate.get(0).source == AcmObservation.DATALINK,
				"teammate receives own-sensor contacts only");
		check(AcmDatalink.collect("w", 2L, 201L, 105).isEmpty(), "other team receives nothing");
		check(AcmDatalink.collect("w", 1L, 101L, 105).isEmpty(), "publisher does not read itself back");
		AcmPerception p = new AcmPerception();
		for (AcmObservation o : mate) p.observe(o);
		List<AcmContact> c = p.contacts(105);
		check(c.size() == 1 && c.get(0).datalink && !c.get(0).visual && !c.get(0).radarTrack, "datalink contact flags");
		check(AcmDatalink.collect("w", 1L, 102L, 100 + AcmDatalink.MAX_AGE + 1).isEmpty(), "stale datalink entry dropped");
	}

	// ---------------------------------------------------------------- threat
	static void threat() {
		check(AcmThreat.visible(true, 1000, true), "burning plume in range with LOS is visible");
		check(!AcmThreat.visible(false, 300, true), "coasting missile is not seen");
		check(!AcmThreat.visible(true, 1600, true), "plume beyond 1500 not seen");
		check(!AcmThreat.visible(true, 500, false), "no LOS, not seen");
		AcmSelf me = self(0, 200, 0, 2.4, 0, 1000);
		// Burning SARH 1200 ahead, flying at me.
		AcmThreat t = new AcmThreat();
		t.observe(new AcmMissileSighting(1, 1200, 200, 0, -5.0, 0, 0, AcmKinds.SARH, true, true, 1000), 0, 200, 0);
		AcmThreatView v = t.evaluate(me, 2.9);
		check(v.present && v.visual && v.radarGuided && Math.abs(v.range - 1200) < 1, "visible burning missile closing = threat");
		check(v.present && Double.isFinite(v.timeToGo) && v.timeToGo > 100 && v.timeToGo < 300, "time-to-go estimated (" + v.timeToGo + ")");
		check(v.present && v.bearingX > 0.99, "bearing points at the missile");
		// Coasting IR right behind: never seen.
		AcmThreat ir = new AcmThreat();
		ir.observe(new AcmMissileSighting(2, -300, 200, 0, 4.0, 0, 0, AcmKinds.IR, false, true, 1000), 0, 200, 0);
		check(!ir.evaluate(me, 2.9).present, "coasting IR sneaks in unseen");
		// Burning but crossing far away from me: not inbound.
		AcmThreat cross = new AcmThreat();
		cross.observe(new AcmMissileSighting(3, 800, 200, 800, 0, 0, -5.0, AcmKinds.SARH, true, true, 1000), 0, 200, 0);
		check(!cross.evaluate(me, 2.9).present, "missile flying elsewhere is not a threat");
		AcmThreat away = new AcmThreat();
		away.observe(new AcmMissileSighting(4, 600, 200, 0, 5.0, 0, 0, AcmKinds.SARH, true, true, 1000), 0, 200, 0);
		check(!away.evaluate(me, 2.9).present, "receding missile is not a threat");
		AcmThreat behind = new AcmThreat();
		behind.observe(new AcmMissileSighting(6, -500, 200, 0, 2.0, 0, 0, AcmKinds.SARH, true, true, 1000), 0, 200, 0);
		check(!behind.evaluate(me, 2.9).present, "missile pointed at me but falling behind is not inbound");
		// Terminal.
		AcmThreat term = new AcmThreat();
		term.observe(new AcmMissileSighting(5, 200, 200, 0, -6.0, 0, 0, AcmKinds.IR, true, true, 1000), 0, 200, 0);
		AcmThreatView tv = term.evaluate(me, 2.9);
		check(tv.present && tv.terminal && !tv.radarGuided, "close IR plume is terminal and not radar");
		// Memory: missile seen once, then out of sight for > 40 ticks: forgotten.
		AcmSelf later = self(0, 200, 0, 2.4, 0, 1000 + AcmThreat.MEMORY_TICKS + 1);
		check(!t.evaluate(later, 2.9).present, "lost-sight missile forgotten after memory window");
		// RWR missile warning: bearing only.
		AcmThreat rw = new AcmThreat();
		rw.rwr(new AcmRwr(AcmRwr.KIND_FCR, 2, Double.NaN, true, true, false, 0L, AcmRwr.BAND_UNKNOWN, 1000));
		AcmThreatView rv = rw.evaluate(me, 2.9);
		check(rv.present && Double.isNaN(rv.range) && rv.radarGuided && !rv.visual && Math.abs(rv.bearingZ - 1.0) < 1e-9,
				"RWR missile warning: bearing from sector, no range");
		// FCR lock only: spiked after 2 s, not a confirmed threat.
		AcmThreat sp = new AcmThreat();
		sp.rwr(new AcmRwr(AcmRwr.KIND_FCR, 0, 0.0, true, false, false, 0L, AcmRwr.BAND_UNKNOWN, 1000));
		check(!sp.spiked(1010), "lock not yet a spike");
		sp.rwr(new AcmRwr(AcmRwr.KIND_FCR, 0, 0.0, true, false, false, 0L, AcmRwr.BAND_UNKNOWN, 1045));
		check(sp.spiked(1045) && !sp.evaluate(self(0, 200, 0, 2.4, 0, 1045), 2.9).present, "spiked: possible SARH, no threat view");
		// Energy: an old coasting-speed estimate vs a fresh one.
		AcmMissileSpec far = AcmMissileSpec.defaults(AcmKinds.ARH_FAR);
		int young = AcmMissileModel.estimateAge(far, 3.0, true, 2.5, 200);
		int plateau = AcmMissileModel.estimateAge(far, far.maxSpeed, true, 2.5, 200);
		int coasting = AcmMissileModel.estimateAge(far, 2.0, false, 2.5, 200);
		check(young < plateau && plateau < far.burnTicks && coasting > far.burnTicks, "launch age from motor state and speed");
		double runAway = AcmMissileModel.timeToGo(AcmMissileSpec.defaults(AcmKinds.IR), 330, 2.6, 1400, 2.9, 200, 1600);
		double close = AcmMissileModel.timeToGo(AcmMissileSpec.defaults(AcmKinds.IR), 40, 5.0, 300, 0.0, 200, 100);
		check(Double.isInfinite(runAway) && Double.isFinite(close), "spent missile cannot catch a runner, fresh one can");
	}

	// ---------------------------------------------------------------- defense
	static void defense() {
		AcmSelf me = self(0, 400, 0, 2.4, 0, 0);
		AcmThreatView termRadar = new AcmThreatView(true, 1, 0, 0, 250, 40, true, true, true);
		AcmDefenseChoice c = AcmDefense.choose(me, termRadar, false, AcmKinds.SARH);
		check(c.mode == AcmDefense.BREAK && c.decoy == AcmCommand.DECOY_CHAFF, "terminal radar missile: break + chaff");
		AcmThreatView termIr = new AcmThreatView(true, 1, 0, 0, 250, 40, false, true, true);
		c = AcmDefense.choose(me, termIr, false, AcmKinds.IR);
		check(c.mode == AcmDefense.BREAK && c.decoy == AcmCommand.DECOY_FLARE, "terminal IR missile: break + flares");
		c = AcmDefense.choose(me, termIr, false, AcmKinds.NONE);
		check(c.decoy == AcmCommand.DECOY_BOTH, "terminal unknown type: both decoys");
		AcmThreatView far = new AcmThreatView(true, 1, 0, 0, 1400, Double.POSITIVE_INFINITY, true, false, true);
		c = AcmDefense.choose(me, far, true, AcmKinds.SARH);
		check(c.mode == AcmDefense.DRAG && c.dx < -0.9 && c.decoy == 0, "low-energy missile: drag cold, no decoys");
		AcmThreatView mid = new AcmThreatView(true, 1, 0, 0, 1200, 220, true, false, true);
		c = AcmDefense.choose(me, mid, false, AcmKinds.SARH);
		check(c.mode == AcmDefense.M39 && Math.abs(c.dx) < 0.2 && c.decoy == AcmCommand.DECOY_CHAFF,
				"medium radar missile: 39 + chaff");
		c = AcmDefense.choose(me, mid, false, AcmKinds.SARH, AcmGenome.defaults().with(AcmGenome.CHAFF_ON_39, 0.0));
		check(c.mode == AcmDefense.M39 && c.decoy == AcmCommand.DECOY_NONE, "39 can skip chaff");
		c = AcmDefense.choose(me, mid, false, AcmKinds.SARH, AcmGenome.defaults().with(AcmGenome.M39_USE, 0.0));
		check(c.mode == AcmDefense.BEAM && c.decoy == AcmCommand.DECOY_CHAFF && c.dy < 0.0,
				"low m39Use keeps old beam + chaff");
		c = AcmDefense.choose(me, new AcmThreatView(true, 1, 0, 0, 900, 200, false, false, true), false, AcmKinds.IR);
		check(c.mode == AcmDefense.M39 && c.decoy == 0, "medium IR: 39, flares saved for the end");
		c = AcmDefense.choose(me, new AcmThreatView(true, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
				true, false, false), false, AcmKinds.NONE);
		check(c.mode == AcmDefense.M39 && c.decoy == AcmCommand.DECOY_CHAFF, "RWR-only warning: 39 + chaff");
		AcmSelf low = new AcmSelf(0, 90, 0, 2.4, 0, 0, 1, 0, 0, 2.4, 60, 0, 1, 1);
		c = AcmDefense.choose(low, mid, false, AcmKinds.SARH);
		check(c.mode == AcmDefense.M39 && c.dy >= -0.05, "39 choose does not dive into terrain when already low");
		AcmM39 seq = new AcmM39();
		AcmDefenseChoice s0 = seq.step(me, mid, AcmCommand.DECOY_CHAFF);
		check(s0.decoy == AcmCommand.DECOY_CHAFF && s0.mode == AcmDefense.M39 && seq.phase() == AcmM39.PHASE_BEAM,
				"39 first tick dumps chaff and beams");
		AcmDefenseChoice s1 = seq.step(self(0, 400, 0, 2.4, 0, 1), mid, AcmCommand.DECOY_CHAFF);
		check(s1.decoy == 0, "39 chaff once per cycle");
		int phaseAfterBeam = -1;
		double diveDy = 0.0;
		for (int t = 2; t < 50; t++) {
			AcmDefenseChoice s = seq.step(self(0, 400, 0, 0.1, 2.4, t), mid, AcmCommand.DECOY_CHAFF);
			if (seq.phase() == AcmM39.PHASE_DIVE) {
				phaseAfterBeam = t;
				diveDy = s.dy;
				break;
			}
		}
		check(phaseAfterBeam > 0 && diveDy < 0.0, "39 beams then dives 20 m");
		int climbed = 0;
		for (int t = phaseAfterBeam + 1; t < phaseAfterBeam + 90; t++) {
			seq.step(self(0, 390, 0, 0.1, 2.4, t), mid, AcmCommand.DECOY_CHAFF);
			if (seq.phase() == AcmM39.PHASE_CLIMB) {
				climbed = t;
				break;
			}
		}
		check(climbed > 0, "39 climb follows the dive");
		beamHold();
	}

	static void beamHold() {
		AcmBeamHoldParams p = new AcmBeamHoldParams();
		AcmThreatView mid = new AcmThreatView(true, 1, 0, 0, 1200, 220, true, false, true);
		AcmThreatView rwr = new AcmThreatView(true, 1, 0, 0, Double.NaN, Double.NaN, true, false, false);
		AcmThreatView far = new AcmThreatView(true, 1, 0, 0, 2000, 400, true, false, true);
		check(AcmBeamHold.canEnter(mid, p), "range 1200 may enter beam-hold");
		check(AcmBeamHold.canEnter(rwr, p), "bearing-only RWR may enter");
		check(!AcmBeamHold.canEnter(far, p), "far visual with long TTG does not enter");
		AcmSelf notch = new AcmSelf(0, 300, 0, 0, 0, 2.5, 0, 0, 1, 2.5, 60, 0, 1, 1);
		check(Math.abs(AcmBeamHold.velThreatDeg(notch, 1, 0) - 90.0) < 1e-6, "三九 uses horizontal velocity not nose");
		AcmBeamHold hold = new AcmBeamHold();
		AcmDefenseChoice c0 = hold.step(notch, mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
		check(c0.mode == AcmDefense.M39 && c0.decoy == AcmCommand.DECOY_BOTH && hold.phase() == AcmBeamHold.PHASE_HOLD
				&& hold.holdTicks() == 1, "in-window first tick: hold + combined decoy");
		hold.markReleased(0);
		AcmDefenseChoice c1 = hold.step(self(0, 300, 0, 0, 2.5, 1), mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
		check(c1.decoy == AcmCommand.DECOY_NONE && hold.burstReleased() == 1, "decoy interval 10 ticks; hardware 8 is lower");
		int shots = 1;
		for (int t = 2; t <= 50; t++) {
			AcmDefenseChoice s = hold.step(self(0, 300, 0, 0, 2.5, t), mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
			if (s.decoy == AcmCommand.DECOY_BOTH) {
				hold.markReleased(t);
				shots++;
			}
		}
		check(shots == 4 && !hold.burstLive(), "one sequence is 4 combined dumps");
		int extra = 0;
		for (int t = 51; t < 51 + 80; t++) {
			AcmDefenseChoice s = hold.step(self(0, 300, 0, 0, 2.5, t), mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
			if (s.decoy != 0) extra++;
		}
		check(extra == 0, "next decoy round waits 80 ticks");
		AcmBeamHold retry = new AcmBeamHold();
		retry.step(notch, mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
		retry.step(self(0, 300, 0, 0, 2.5, 1), mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
		check(retry.burstReleased() == 0, "failed request is not counted as released");
		AcmSelf head = self(0, 300, 0, 2.5, 0, 0);
		AcmBeamHold turn = new AcmBeamHold();
		AcmDefenseChoice t0 = turn.step(head, mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
		check(t0.decoy == 0 && turn.phase() == AcmBeamHold.PHASE_TURN && turn.holdTicks() == 0,
				"head-on is turning; hold success is not counted outside the window");
		int first = -1;
		int locked = turn.sideSign();
		boolean flipped = false;
		for (int t = 1; t <= 45; t++) {
			AcmSelf s = self(0, 300, 0, 2.5, t < 20 ? 0.0 : -2.5, t);
			AcmDefenseChoice ch = turn.step(s, mid, AcmKinds.SARH, AcmCommand.DECOY_CHAFF, p);
			if (t < 40 && turn.sideSign() != locked) flipped = true;
			if (first < 0 && ch.decoy == AcmCommand.DECOY_BOTH) first = t;
		}
		check(!flipped, "same beam side held at least 40 ticks");
		check(first >= 40, "decoy round starts after 40 ticks still outside the window");
		AcmBeamHold dry = new AcmBeamHold();
		AcmDefenseChoice empty = dry.step(notch, mid, AcmKinds.SARH, AcmCommand.DECOY_NONE, p);
		check(empty.decoy == 0, "no decoy stock / chaff gene off: maneuver only");
		double[] velSide = AcmGeo.beamSideVel(1, 0, notch);
		check(Math.abs(velSide[0]) < 0.2 && Math.abs(Math.abs(velSide[2]) - 1.0) < 0.2, "beamSideVel follows velocity");
	}

	// ---------------------------------------------------------------- wez
	static AcmWez realWez() throws Exception {
		return AcmWez.load(new FileInputStream(wezPath));
	}

	static void wez() throws Exception {
		AcmWez w = realWez();
		check(!w.isFallback(), "shipped wez.json loads");
		int[] kinds = {AcmKinds.IR, AcmKinds.SARH, AcmKinds.ARH_MED, AcmKinds.ARH_FAR, AcmKinds.ARH_MED_2};
		boolean mono = true;
		boolean order = true;
		boolean between = true;
		for (int k : kinds) {
			check(w.has(k), "wez has " + AcmKinds.name(k));
			for (double own = 1.5; own <= 3.5; own += 0.5) {
				for (double alt = -300; alt <= 300; alt += 75) {
					for (double ts = 1.5; ts <= 3.5; ts += 0.5) {
						double prev = Double.POSITIVE_INFINITY;
						for (double asp = 0; asp <= 180; asp += 15) {
							double rmax = w.rmax(k, own, alt, asp, ts);
							double rne = w.rne(k, own, alt, asp, ts);
							if (!(rne < rmax) || rne <= 0) order = false;
							if (rmax > prev + 1e-6) mono = false;
							prev = rmax;
						}
						if (!(w.rmax(k, own, alt, 0, ts) > w.rmax(k, own, alt, 180, ts))) order = false;
					}
				}
			}
			double a = w.rmax(k, 2.5, 0, 0, 2.5);
			double b = w.rmax(k, 2.5, 0, 45, 2.5);
			double m = w.rmax(k, 2.5, 0, 22.5, 2.5);
			if (!(Math.min(a, b) - 1e-6 <= m && m <= Math.max(a, b) + 1e-6)) between = false;
			check(Math.abs(w.rmax(k, 2.5, 0, -90, 2.5) - w.rmax(k, 2.5, 0, 90, 2.5)) < 1e-6, "aspect is symmetric left/right");
		}
		check(order, "Rne < Rmax everywhere, head-on Rmax > tail-chase Rmax");
		check(mono, "Rmax shrinks monotonically from head-on to tail");
		check(between, "interpolation stays between grid values");
		check(w.rmax(AcmKinds.IR, 2.5, 0, 0, 2.5) < w.rmax(AcmKinds.ARH_FAR, 2.5, 0, 0, 2.5), "far missile outranges IR");
		check(AcmWez.load(null).isFallback(), "missing resource: fallback");
		check(AcmWez.load(new ByteArrayInputStream("{not json".getBytes(StandardCharsets.UTF_8))).isFallback(), "bad json: fallback");
		String bad = "{\"axes\":{\"ownSpeed\":[2.5],\"altDiff\":[0],\"aspect\":[0],\"tgtSpeed\":[2.5]},"
				+ "\"kinds\":{\"IR_FOX2\":{\"rmax\":[100],\"rne\":[200]}}}";
		check(AcmWez.load(new ByteArrayInputStream(bad.getBytes(StandardCharsets.UTF_8))).isFallback(), "rne > rmax rejected");
		AcmWez fb = AcmWez.fallback();
		check(fb.rne(AcmKinds.SARH, 2.5, 0, 0, 2.5) < fb.rmax(AcmKinds.SARH, 2.5, 0, 0, 2.5), "fallback table sane");
	}

	// ---------------------------------------------------------------- fire control
	static AcmLoadout load(int ir, int sarh, int far) {
		int[] c = new int[AcmKinds.COUNT];
		c[AcmKinds.IR] = ir;
		c[AcmKinds.SARH] = sarh;
		c[AcmKinds.ARH_FAR] = far;
		return new AcmLoadout(c, true);
	}

	static AcmFireInput fin(long now, double range, boolean visual, boolean lock, double aggression, AcmLoadout l) {
		return new AcmFireInput(now, 42L, range, 0.0, 2.5, 0.0, 5.0, visual, lock, 20.0, 2.5, aggression, l);
	}

	static void fire() throws Exception {
		AcmWez w = realWez();
		AcmMissileSpec[] specs = new AcmMissileSpec[AcmKinds.COUNT];
		for (int k = 0; k < AcmKinds.COUNT; k++) specs[k] = AcmMissileSpec.defaults(k);
		AcmLoadout sarh = load(0, 2, 0);
		double rmax = w.rmax(AcmKinds.SARH, 2.5, 0, 0, 2.5);
		double rne = w.rne(AcmKinds.SARH, 2.5, 0, 0, 2.5);
		AcmFireDecision d = AcmFireControl.decide(fin(1000, rmax + 50, false, true, 1.0, sarh), w, new AcmShotBook(), specs);
		check(!d.fire && d.reason.equals("beyond rmax"), "never beyond Rmax even at aggression 1");
		d = AcmFireControl.decide(fin(1000, rne - 50, false, true, 0.0, sarh), w, new AcmShotBook(), specs);
		check(d.fire && d.kind == AcmKinds.SARH, "inside Rne fires even when cautious");
		double midR = rne + 0.75 * (rmax - rne);
		check(!AcmFireControl.decide(fin(1000, midR, false, true, 0.5, sarh), w, new AcmShotBook(), specs).fire,
				"between Rne and Rmax: aggression 0.5 waits at 75% margin");
		check(AcmFireControl.decide(fin(1000, midR, false, true, 0.9, sarh), w, new AcmShotBook(), specs).fire,
				"between Rne and Rmax: aggressive pilot fires");
		check(AcmFireControl.decide(fin(1000, rne + 0.25 * (rmax - rne), false, true, 0.5, sarh), w, new AcmShotBook(), specs).fire,
				"aggression 0.5 fires in the inner half");
		d = AcmFireControl.decide(fin(1000, rne - 50, true, false, 1.0, sarh), w, new AcmShotBook(), specs);
		check(!d.fire && d.reason.equals("no radar lock"), "radar missile needs own radar lock (visual is not enough)");
		AcmFireInput poor = new AcmFireInput(1000, 42L, rne - 50, 0, 2.5, 0, 5, false, true, 200.0, 2.5, 1.0, sarh);
		check(!AcmFireControl.decide(poor, w, new AcmShotBook(), specs).fire, "poor track holds fire");
		AcmFireInput off = new AcmFireInput(1000, 42L, rne - 50, 0, 2.5, 0, 35, false, true, 20, 2.5, 1.0, sarh);
		check(!AcmFireControl.decide(off, w, new AcmShotBook(), specs).fire, "target off the rack axis holds fire");
		AcmLoadout ir = load(2, 0, 0);
		check(!AcmFireControl.decide(fin(1000, 400, false, true, 1.0, ir), w, new AcmShotBook(), specs).fire, "IR needs visual");
		d = AcmFireControl.decide(fin(1000, 400, true, false, 0.0, ir), w, new AcmShotBook(), specs);
		check(d.fire && d.kind == AcmKinds.IR, "IR in sight inside seeker range fires");
		double irLimit = specs[AcmKinds.IR].seekerRange;
		check(AcmFireControl.decide(fin(1000, irLimit, true, false, 1.0, ir), w, new AcmShotBook(), specs).fire,
				"IR at seeker limit fires");
		d = AcmFireControl.decide(fin(1000, irLimit + 1, true, false, 1.0, ir), w, new AcmShotBook(), specs);
		check(!d.fire && d.reason.equals("seeker range"), "IR beyond seeker range holds");
		AcmShotBook two = new AcmShotBook();
		two.record(new AcmShot(42L, AcmKinds.SARH, 900, 0, 200, 0, 1500, 2.5, 400));
		two.record(new AcmShot(42L, AcmKinds.SARH, 950, 0, 200, 0, 1500, 2.5, 400));
		d = AcmFireControl.decide(fin(1000, rne - 50, false, true, 1.0, sarh), w, two, specs);
		check(!d.fire && d.reason.equals("two in air"), "max two missiles in the air per target");
		AcmShotBook gap = new AcmShotBook();
		gap.record(new AcmShot(77L, AcmKinds.SARH, 990, 0, 200, 0, 1500, 2.5, 400));
		d = AcmFireControl.decide(fin(1000, rne - 50, false, true, 1.0, sarh), w, gap, specs);
		check(!d.fire && d.reason.equals("spacing"), "launch spacing >= 2 s");
		check(AcmFireControl.decide(fin(1100, rne - 50, false, true, 1.0, sarh), w, gap, specs).fire, "after spacing fires again");
		d = AcmFireControl.decide(fin(1000, 300, true, true, 1.0, AcmLoadout.EMPTY), w, new AcmShotBook(), specs);
		check(!d.fire && d.reason.equals("no aam racks"), "no racks: no missile (gun only)");
	}

	// ---------------------------------------------------------------- support
	static void support() throws Exception {
		AcmMissileSpec[] specs = new AcmMissileSpec[AcmKinds.COUNT];
		for (int k = 0; k < AcmKinds.COUNT; k++) specs[k] = AcmMissileSpec.defaults(k);
		AcmShotBook b = new AcmShotBook();
		b.record(new AcmShot(42L, AcmKinds.SARH, 0, 0, 200, 0, 2000, 2.5, 300));
		check(b.needsSupport(42L, 100, 2000, 200, 0, specs) != null, "SARH needs illumination in flight");
		check(b.needsSupport(42L, 400, 2000, 200, 0, specs) == null, "SARH support ends after impact estimate");
		check(AcmKinds.ofRack(20) == AcmKinds.SARH && AcmKinds.ofRack(83) == AcmKinds.ARH_MED
				&& AcmKinds.ofRack(87) == AcmKinds.ARH_MED_2, "medium rack identities");
		for (int kind : new int[] {AcmKinds.ARH_MED, AcmKinds.ARH_MED_2}) {
			AcmShotBook mid = new AcmShotBook();
			mid.record(new AcmShot(45L, kind, 0, 0, 200, 0, 3000, 2.5, 500));
			check((mid.needsSupport(45L, 10, 3000, 200, 0, specs) != null) == (kind == AcmKinds.ARH_MED),
					"only first medium type still needs support at 3000: " + AcmKinds.name(kind));
			check(mid.needsSupport(45L, 11, 4200, 200, 0, specs) != null
					&& mid.needsSupport(45L, 12, 2300, 200, 0, specs) == null,
					"medium support before activation only: " + AcmKinds.name(kind));
		}
		AcmShotBook c = new AcmShotBook();
		c.record(new AcmShot(43L, AcmKinds.ARH_FAR, 0, 0, 200, 0, 3000, 2.5, 500));
		check(c.needsSupport(43L, 10, 3000, 200, 0, specs) == null, "ARH launched inside pitbull range: fire and forget");
		AcmShotBook d = new AcmShotBook();
		d.record(new AcmShot(44L, AcmKinds.ARH_FAR, 0, 0, 200, 0, 7000, 2.5, 900));
		check(d.needsSupport(44L, 20, 7000, 200, 0, specs) != null, "ARH beyond pitbull: support until active");
		check(d.needsSupport(44L, 600, 7000, 200, 0, specs) == null, "ARH estimated active: free to maneuver");

		// Brain: launch then crank with the lock held.
		AcmBrain brain = new AcmBrain();
		AcmWez w = realWez();
		AcmSelf me = self(0, 300, 0, 2.5, 0, 1000);
		AcmContact tgt = new AcmContact(42L, 2000, 300, 0, -2.5, 0, 0, Double.NaN, Double.NaN, Double.NaN, 20, false,
				true, false, 1000);
		List<AcmContact> cs = new ArrayList<>();
		cs.add(tgt);
		AcmBrainInput in = new AcmBrainInput(me, cs, AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE,
				load(0, 2, 0), 42L, w, specs);
		AcmCommand cmd = brain.tick(in);
		check(cmd.fire && brain.fireKind() == AcmKinds.SARH && brain.lockWanted() == 42L, "brain fires SARH on a locked target in envelope");
		brain.onLaunched(me, AcmKinds.SARH, 42L, 2000, 2.5, specs[AcmKinds.SARH], 3000, 1500);
		AcmSelf me2 = self(0, 300, 0, 2.5, 0, 1001);
		cmd = brain.tick(new AcmBrainInput(me2, cs, AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE,
				load(0, 1, 0), 42L, w, specs));
		double ang = Math.toDegrees(Math.acos(cmd.dx / Math.hypot(cmd.dx, cmd.dz)));
		check(brain.mode() == AcmBrain.SUPPORT && brain.lockWanted() == 42L && !cmd.fire, "after launch: support with lock held");
		check(Math.abs(ang - AcmBrain.CRANK_DEG) < 3.0, "crank ~45 deg off the target line (" + ang + ")");
	}

	// ---------------------------------------------------------------- brain
	static final class CountingHook implements AcmManeuverHook {
		int calls;

		public AcmCommand maneuver(AcmSelf self, AcmContact target, List<AcmContact> contacts, AcmThreatView threat,
				AcmCommand proposed) {
			calls++;
			return new AcmCommand(0, 0, 1, 2.0, false, 0, 0, "hook");
		}
	}

	static void brain() throws Exception {
		AcmWez w = realWez();
		AcmMissileSpec[] specs = new AcmMissileSpec[AcmKinds.COUNT];
		for (int k = 0; k < AcmKinds.COUNT; k++) specs[k] = AcmMissileSpec.defaults(k);
		AcmSelf me = self(0, 300, 0, 2.5, 0, 1000);
		AcmContact tgt = new AcmContact(42L, 1500, 300, 0, -2.5, 0, 0, Double.NaN, Double.NaN, Double.NaN, 20, false,
				true, false, 1000);
		List<AcmContact> cs = new ArrayList<>();
		cs.add(tgt);
		AcmThreatView mid = new AcmThreatView(true, 1, 0, 0, 1200, 220, true, false, true);
		AcmBrain b = new AcmBrain();
		CountingHook hook = new CountingHook();
		AcmManeuvers.set(hook);
		try {
			AcmCommand cmd = b.tick(new AcmBrainInput(me, cs, mid, false, AcmKinds.SARH, false, AcmRwr.NONE,
					load(0, 2, 0), 42L, w, specs));
			check(b.mode() == AcmBrain.DEFEND && !cmd.fire, "defense has priority over firing");
			check(cmd.decoy == AcmCommand.DECOY_NONE, "head-on first tick turns to the beam; no decoy yet");
			check(hook.calls == 0, "maneuver hook not used during missile defense");
			AcmSelf notched = new AcmSelf(0, 300, 0, 0, 0, 2.5, 0, 0, 1, 2.5, 60, 1000, 1, 1);
			AcmBrain bn = new AcmBrain();
			AcmCommand ncmd = bn.tick(new AcmBrainInput(notched, cs, mid, false, AcmKinds.SARH, false, AcmRwr.NONE,
					load(0, 2, 0), 42L, w, specs));
			check(ncmd.decoy == AcmCommand.DECOY_BOTH && ncmd.mode.contains("beam"),
					"in-window inbound requests combined decoy");
			AcmBrain b2 = new AcmBrain();
			AcmContact farTgt = new AcmContact(42L, 4000, 300, 0, -2.5, 0, 0, Double.NaN, Double.NaN, Double.NaN, 20, false,
					true, false, 1000);
			List<AcmContact> fcs = new ArrayList<>();
			fcs.add(farTgt);
			cmd = b2.tick(new AcmBrainInput(me, fcs, AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE,
					load(0, 0, 0), 0L, w, specs));
			check(hook.calls == 1 && Math.abs(cmd.dz - 1.0) < 1e-6 && b2.mode() == AcmBrain.INTERCEPT,
					"maneuver hook steers intercept");
		} finally {
			AcmManeuvers.set(null);
		}
		// Decoy budget and gaps over a long terminal defense.
		AcmBrain d = new AcmBrain();
		int decoys = 0;
		AcmThreatView term = new AcmThreatView(true, 1, 0, 0, 250, 40, true, true, true);
		for (int t = 0; t < 400; t++) {
			AcmCommand c = d.tick(new AcmBrainInput(self(0, 300, 0, 2.5, 0, 2000 + t), cs, term, false, AcmKinds.SARH,
					false, AcmRwr.NONE, load(0, 2, 0), 0L, w, specs));
			if (c.decoy != 0) decoys++;
		}
		check(decoys == AcmBrain.DECOY_BUDGET, "decoys limited per threat (" + decoys + ")");
		// Threat gone: re-engage with a good track, extend without one.
		AcmBrain r = new AcmBrain();
		r.tick(new AcmBrainInput(self(0, 300, 0, 2.5, 0, 3000), cs, mid, false, AcmKinds.SARH, false, AcmRwr.NONE,
				load(0, 2, 0), 0L, w, specs));
		r.tick(new AcmBrainInput(self(0, 300, 0, 2.5, 0, 3000 + AcmBrain.DEFEND_HOLD + 1), cs, AcmThreatView.NONE,
				false, AcmKinds.NONE, false, AcmRwr.NONE, load(0, 2, 0), 0L, w, specs));
		boolean reengaged = false;
		for (String e : r.drainEvents()) if (e.startsWith("re-engage")) reengaged = true;
		check(reengaged && r.mode() != AcmBrain.EXTEND, "re-engage after defense when armed with a good track");
		AcmBrain x = new AcmBrain();
		x.tick(new AcmBrainInput(self(0, 300, 0, 2.5, 0, 3000), List.of(), mid, false, AcmKinds.SARH, false,
				AcmRwr.NONE, load(0, 2, 0), 0L, w, specs));
		x.tick(new AcmBrainInput(self(0, 300, 0, 2.5, 0, 3000 + AcmBrain.DEFEND_HOLD + 1), List.of(),
				AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE, load(0, 2, 0), 0L, w, specs));
		check(x.mode() == AcmBrain.EXTEND, "extend after defense without a target");
		// Gun-only aircraft.
		AcmBrain g = new AcmBrain();
		AcmContact close = new AcmContact(42L, 200, 300, 0, 2.0, 0, 0, 1, 0, 0, 2, true, false, false, 1000);
		List<AcmContact> gc = new ArrayList<>();
		gc.add(close);
		AcmCommand gcmd = g.tick(new AcmBrainInput(me, gc, AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE,
				new AcmLoadout(new int[AcmKinds.COUNT], true), 0L, w, specs));
		check(g.gunTarget() == 42L && !gcmd.fire, "gun-only aircraft: guns on a visual target on the nose, no missile");
		// Search with nothing perceived: no target invented.
		AcmBrain s = new AcmBrain();
		s.tick(new AcmBrainInput(me, List.of(), AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE,
				load(0, 2, 0), 0L, w, specs));
		check(s.mode() == AcmBrain.SEARCH && s.target() == 0L && s.lockWanted() == 0L, "search: no contact, no target, no lock");
		// Terrain guard.
		AcmSelf low = new AcmSelf(0, 70, 0, 2.5, 0, 0, 1, 0, 0, 2.5, 60, 0, 1, 1);
		AcmCommand dive = AcmBrain.guard(low, new AcmCommand(1, -0.5, 0, 2.5, false, 0, 0, "t"));
		check(dive.dy > 0.3, "terrain guard climbs when below the hard floor");
		AcmCommand nan = AcmBrain.guard(me, new AcmCommand(Double.NaN, 0, 0, 2.5, false, 0, 0, "t"));
		check(nan.finite(), "guard repairs non-finite commands");
	}

	// ---------------------------------------------------------------- toggle
	static void toggle() {
		net.minecraft.server.MinecraftServer server = new net.minecraft.server.MinecraftServer();
		AcmSavedData fresh = AcmSavedData.get(server);
		check(!fresh.enabled(), "ACM default off");
		net.minecraft.server.level.ServerLevel lvl = server.overworld();
		check(!AcmToggle.enabled(lvl), "toggle reads off by default");
		fresh.setEnabled(true);
		fresh.setAggression(0.8);
		check(fresh.isDirty(), "setting marks SavedData dirty");
		AcmToggle.refresh(server);
		check(AcmToggle.enabled(lvl) && Math.abs(AcmToggle.aggression() - 0.8) < 1e-9, "toggle follows the command");
		net.minecraft.nbt.CompoundTag tag = fresh.save(new net.minecraft.nbt.CompoundTag());
		AcmSavedData back = AcmSavedData.load(tag);
		check(back.enabled() && Math.abs(back.aggression() - 0.8) < 1e-9, "SavedData round trip");
		AcmSavedData empty = AcmSavedData.load(new net.minecraft.nbt.CompoundTag());
		check(!empty.enabled() && Math.abs(empty.aggression() - 0.5) < 1e-9, "empty tag loads as off / 0.5");
		check(AcmSavedData.NAME.equals("radaraddon_acm_v1"), "SavedData name radaraddon_acm_v1");
		net.minecraft.server.MinecraftServer other = new net.minecraft.server.MinecraftServer();
		check(!AcmToggle.enabled(other.overworld()), "a new server/world starts off again");
	}
}
