package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.acm.maneuver.AcmEnergy;
import com.yourname.radaraddon.ai.acm.maneuver.AcmManeuverBrain;
import com.yourname.radaraddon.ai.acm.maneuver.AcmPersona;
import com.yourname.radaraddon.ai.acm.maneuver.AcmPilotMemory;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * PL-008 integration checks over the REAL ai/acm + ai/acm/maneuver classes (compiled by
 * tools/ai/test_acm_integration.py with the A1/A2 Minecraft stubs). Groups: units, install, omega, radar, tier,
 * persona, all. Exit 1 on any failure.
 */
public final class AcmIntegrationHarness {
	static int failures;
	static int passes;
	static AcmWez wez = AcmWez.fallback();

	static void check(boolean ok, String label, String detail) {
		System.out.println((ok ? "ok   " : "FAIL ") + label + " :: " + detail);
		if (ok) passes++;
		else failures++;
	}

	public static void main(String[] args) throws Exception {
		String group = args.length > 0 ? args[0] : "all";
		if (args.length > 1) {
			try (InputStream in = new FileInputStream(args[1])) {
				AcmWez w = AcmWez.load(in);
				if (w != null && !w.isFallback()) wez = w;
			}
		}
		boolean all = group.equals("all");
		if (all || group.equals("units")) units();
		if (all || group.equals("install")) install();
		if (all || group.equals("omega")) omega();
		if (all || group.equals("radar")) radar();
		if (all || group.equals("tier")) tier();
		if (all || group.equals("persona")) persona();
		System.out.println("checks passed " + passes + " failed " + failures);
		if (failures > 0) System.exit(1);
		System.out.println("PASS all");
	}

	static AcmMissileSpec[] specs() {
		AcmMissileSpec[] s = new AcmMissileSpec[AcmKinds.COUNT];
		for (int k = 1; k < AcmKinds.COUNT; k++) s[k] = AcmMissileSpec.defaults(k);
		return s;
	}

	static AcmSelf self(long id, long t, double z, double speedBpt) {
		return new AcmSelf(0, 300, z, 0, 0, speedBpt, 0, 0, 1, speedBpt, 0.0, t, id, 1);
	}

	// ---------------- 1. units: maneuver command survives AcmBrain + the FighterAirPilot actuator ----------------
	static void units() {
		check(AcmUnits.toPerSecond(2.5) == 50.0 && AcmUnits.toPerTick(50.0) == 2.5
				&& AcmUnits.toTaovSpeed(2.9) == AcmUnits.toPerSecond(2.9), "AcmUnits round trip (blocks/tick <-> blocks/s)", "");
		AcmManeuvers.set(null);
		AcmManeuverBrain mb = AcmManeuverBrain.install();
		AcmRecordingHook rec = new AcmRecordingHook(mb);
		AcmManeuvers.set(rec);
		AcmBrain brain = new AcmBrain();
		long id = 501L;
		int viaHook = 0;
		int matched = 0;
		int taovOk = 0;
		double minOut = 1e9;
		double maxOut = -1e9;
		String detail = "";
		for (long t = 0; t < 120; t++) {
			AcmSelf s = self(id, t, 0.0, 2.5);
			List<AcmContact> cs = new ArrayList<>();
			cs.add(new AcmContact(9L, 120, 310, 900, 0, 0, -2.4, 0, 0, -1, 4.0, true, true, false, t));
			AcmBrainInput in = new AcmBrainInput(s, cs, AcmThreatView.NONE, false, AcmKinds.NONE, false, AcmRwr.NONE,
					AcmLoadout.EMPTY, 0L, wez, specs());
			rec.last = null;
			AcmCommand out = brain.tick(in);
			if (rec.last == null) continue;
			viaHook++;
			AcmPilotMemory m = mb.memory(id);
			double energyBps = m.state.speed;
			boolean inRange = rec.last.speed > 0.5 && rec.last.speed < AcmBrain.SPEED_MAX;
			if (inRange && Math.abs(out.speed - rec.last.speed) < 1e-12 && Math.abs(energyBps / 20.0 - out.speed) < 1e-9) {
				matched++;
			}
			double taov = AcmUnits.toTaovSpeed(out.speed);
			if (Math.abs(taov - Math.min(energyBps, AcmBrain.SPEED_MAX * 20.0)) < 1e-9) taovOk++;
			minOut = Math.min(minOut, out.speed);
			maxOut = Math.max(maxOut, out.speed);
			detail = "hook " + rec.last.speed + " brain " + out.speed + " energy " + energyBps + "b/s taov " + taov;
		}
		check(viaHook > 100, "hook consulted in WVR engage", viaHook + "/120");
		check(matched >= viaHook - 2 && matched > 90, "maneuver speed survives AcmBrain unchanged (blocks/tick = energy/20)",
				matched + "/" + viaHook + " " + detail);
		check(taovOk == viaHook, "FighterAirPilot actuator gives TAOV the energy speed in blocks/s", taovOk + "/" + viaHook);
		check(minOut > 0.79 && maxOut <= AcmBrain.SPEED_MAX + 1e-12, "command magnitude is blocks/tick (0.8..2.9), not blocks/s",
				minOut + ".." + maxOut);

		// account(): ticks without the hook (defense) still step the energy account, once per tick.
		AcmManeuverBrain mb2 = new AcmManeuverBrain();
		AcmSelf s0 = self(77L, 1000, 0.0, 2.5);
		AcmCommand def = new AcmCommand(1, 0, 0, 2.9, false, 0L, AcmCommand.DECOY_CHAFF, "defend-notch");
		AcmCommand a1 = mb2.account(s0, def);
		AcmCommand a2 = mb2.account(s0, a1);
		double e = mb2.memory(77L).state.speed;
		check(a1 != def && Math.abs(a1.speed - e / 20.0) < 1e-12 && a2 == a1 && a1.decoy == def.decoy
				&& "defend-notch".equals(a1.mode), "account(): energy speed in blocks/tick, idempotent within a tick", a1.speed + " / " + e);
		double before = mb2.memory(77L).state.speed;
		for (long t = 1001; t < 1060; t++) {
			AcmSelf st = new AcmSelf(0, 300, 0, 0, 0, before / 20.0, 0, 0, 1, before / 20.0, 0, t, 77L, 1);
			double ang = Math.toRadians((t % 2 == 0) ? 90 : -90);
			mb2.account(st, new AcmCommand(Math.sin(ang), 0, Math.cos(ang), 2.9, false, 0L, 0, "defend-break"));
		}
		check(mb2.memory(77L).state.speed < before - 3.0, "hard defensive turns bleed energy (binding outside the hook)",
				before + " -> " + mb2.memory(77L).state.speed);
		AcmManeuvers.set(null);
	}

	// ---------------- 2. install idempotent ----------------
	static void install() {
		AcmManeuvers.set(null);
		AcmManeuverBrain a = AcmManeuverBrain.install();
		AcmManeuverBrain b = AcmManeuverBrain.install();
		check(a == b && AcmManeuvers.get() == a && AcmManeuverBrain.installed() == a, "install() idempotent", "");
		a.setDifficultyTier(AcmPersona.ACE);
		AcmPersona p = a.persona(3L);
		AcmManeuverBrain c = AcmManeuverBrain.install();
		check(c == a && c.persona(3L) == p, "re-install keeps personas / memory", "");
		AcmManeuvers.set(null);
	}

	// ---------------- 3. omega mapping ----------------
	static void omega() {
		check(AcmTurnLimit.yawOmega(5.0) == 1.0 && AcmTurnLimit.yawOmega(0.2) == 0.1,
				"yaw omega = max(0.1, yaw/5) (DsTaovTuneApply)", "" + AcmTurnLimit.yawOmega(5.0));
		check(AcmTurnLimit.pitchOmegaOfKnob(0.0) == 0.05 && AcmTurnLimit.pitchOmegaOfKnob(6.0) == 1.2
				&& AcmTurnLimit.pitchOmegaOfKnob(0.3) == 0.1, "pitch omega knob mapping (DsTaovTuneApply)", "");
		AcmEnergy en = AcmEnergy.fighter().withMaxTurn(6.5);
		double corner = en.maxTurnRateDeg(en.vCorner);
		check(Math.abs(corner - 6.5) < 1e-9 && Math.abs(AcmTurnLimit.yawOmega(corner) - 6.5 / 5.0) < 1e-9,
				"energy aligned to CFG_YAW_RATE: corner speed writes the airframe's normal omega", "" + corner);
		double slow = en.maxTurnRateDeg(24.0);
		double fast = en.maxTurnRateDeg(60.0);
		double rs = AcmTurnLimit.ratio(slow, en.rMax);
		check(AcmTurnLimit.yawOmega(slow) < AcmTurnLimit.yawOmega(corner) && AcmTurnLimit.yawOmega(fast) < AcmTurnLimit.yawOmega(corner)
				&& rs > 0 && rs < 1, "off-corner speeds lower the written omega", slow + " / " + fast);
		check(Math.abs(AcmTurnLimit.limitedPitchOmega(1.2, 0.5) - 0.6) < 1e-12 && AcmTurnLimit.limitedPitchOmega(1.2, 0.0) == 0.05
				&& AcmTurnLimit.limitedPitchOmega(1.2, 2.0) == 1.2, "pitch omega scaled by the energy ratio, floored", "");
		check(AcmTurnLimit.basePitchOmega(Double.NaN, 0.8, 5.0) == 0.8 && AcmTurnLimit.basePitchOmega(4.0, 0.8, 5.0) == 0.8
				&& AcmTurnLimit.basePitchOmega(Double.NaN, Double.NaN, 5.0) == 1.0,
				"base pitch omega: knob, else captured TAOV value, else yaw mapping", "");
		check(AcmTurnLimit.airframeYawDeg(Double.NaN) == 5.0 && AcmTurnLimit.airframeYawDeg(7.0) == 7.0,
				"airframe yaw default 5 deg/tick (FighterAirPilot knob default)", "");
		AcmManeuverBrain mb = new AcmManeuverBrain();
		mb.setMaxTurn(41L, 4.0);
		check(Math.abs(mb.memory(41L).energy.rMax - 4.0) < 1e-12, "setMaxTurn before first tick applies to the new memory", "");
		mb.setMaxTurn(41L, 7.0);
		check(Math.abs(mb.memory(41L).energy.rMax - 7.0) < 1e-12, "setMaxTurn re-aligns an existing memory", "");
	}

	// ---------------- 6. virtual radar model ----------------
	static void radar() {
		double ref = AcmRadarModel.detectRange(14, 4, 12, Double.NaN, false);
		double small = AcmRadarModel.detectRange(10, 3, 9, Double.NaN, false);
		double big = AcmRadarModel.detectRange(40, 10, 40, Double.NaN, false);
		double tiny = AcmRadarModel.detectRange(3, 1, 3, Double.NaN, false);
		check(Math.abs(ref - 3000.0) < 1e-6, "reference fighter detected at 3000", "" + ref);
		check(small >= 2500.0 && small <= 3500.0, "small fighter in 2500..3500", "" + small);
		check(big == AcmRadarModel.MAX_RANGE, "large hull capped at MAX_RANGE", "" + big);
		check(tiny >= AcmRadarModel.MIN_RANGE && tiny < small, "tiny hull detected later", "" + tiny);
		check(AcmRadarModel.detectRange(14, 4, 12, 1800.0, false) == 1800.0
				&& AcmRadarModel.detectRange(14, 4, 12, 9000.0, false) == AcmRadarModel.MAX_RANGE,
				"echo ring wins when present, still capped", "");
		check(AcmRadarModel.detectRange(14, 4, 12, Double.NaN, true) <= AcmRadarModel.JAM_BURN_RANGE
				&& AcmRadarModel.detectRange(14, 4, 12, 2000.0, true) <= AcmRadarModel.JAM_BURN_RANGE, "jammed: burn-through only", "");
		check(ref > BvrNoRing.RANGE * 5, "BVR possible without an echo ring (old limit 400)", "");
		double c59 = Math.cos(Math.toRadians(59)), s59 = Math.sin(Math.toRadians(59));
		double c61 = Math.cos(Math.toRadians(61)), s61 = Math.sin(Math.toRadians(61));
		check(AcmRadarModel.inGimbal(s59 * 1000, 0, c59 * 1000, 0, 0, 1) && !AcmRadarModel.inGimbal(s61 * 1000, 0, c61 * 1000, 0, 0, 1),
				"gimbal +-60 deg", "");
		check(AcmRadarModel.detectRange(0, 0, 0, Double.NaN, false) == AcmRadarModel.MIN_RANGE
				&& AcmRadarModel.detectRange(Double.NaN, 4, 12, Double.NaN, false) >= AcmRadarModel.MIN_RANGE, "degenerate hulls safe", "");
	}

	// ---------------- 7. tier command / SavedData round trip ----------------
	static void tier() {
		check(AcmTier.MIXED == AcmPersona.MIXED && AcmTier.ROOKIE == AcmPersona.ROOKIE && AcmTier.VETERAN == AcmPersona.VETERAN
				&& AcmTier.ACE == AcmPersona.ACE, "AcmTier constants == AcmPersona constants", "");
		String[] names = {"rookie", "veteran", "ace", "mixed"};
		boolean rt = true;
		for (String n : names) rt &= AcmTier.name(AcmTier.parse(n)).equals(n);
		check(rt && AcmTier.parse("ACE") == AcmTier.ACE && AcmTier.parse("x") == Integer.MIN_VALUE, "tier names round trip", "");
		AcmSavedData d = new AcmSavedData();
		check(d.tier() == AcmTier.MIXED, "default tier mixed", "");
		d.setTier(AcmTier.ACE);
		CompoundTag tag = d.save(new CompoundTag());
		AcmSavedData back = AcmSavedData.load(tag);
		check(d.isDirty() && back.tier() == AcmTier.ACE && back.enabled() == d.enabled(), "tier persisted in radaraddon_acm_v1", "");
		CompoundTag old = new CompoundTag();
		old.putBoolean(AcmSavedData.TAG_ENABLED, true);
		AcmSavedData legacy = AcmSavedData.load(old);
		check(legacy.enabled() && legacy.tier() == AcmTier.MIXED, "old save without Tier loads as mixed", "");
		d.setTier(99);
		check(d.tier() == AcmTier.MIXED, "bad tier clamps to mixed", "");
		MinecraftServer server = new MinecraftServer();
		AcmSavedData.get(server).setTier(AcmTier.ROOKIE);
		AcmToggle.refresh(server);
		check(AcmToggle.tier() == AcmTier.ROOKIE, "AcmToggle caches the tier", "");
	}

	// ---------------- 8. persona -> maneuver + fire-control aggression ----------------
	static void persona() {
		check(AcmFireControl.personaAggression(0.5, 0.5) == 0.5, "neutral pilot keeps the server aggression", "");
		double prev = -1;
		boolean mono = true;
		for (double p = 0.0; p <= 1.0001; p += 0.05) {
			double a = AcmFireControl.personaAggression(0.5, p);
			if (a < prev - 1e-12) mono = false;
			prev = a;
		}
		check(mono && AcmFireControl.personaAggression(1.0, 1.0) <= AcmFireControl.AGGRESSION_MAX
				&& AcmFireControl.personaAggression(0.0, 0.0) >= AcmFireControl.AGGRESSION_MIN,
				"persona aggression monotonic and bounded", "");
		int kind = AcmKinds.NONE;
		double rmax = 0, rne = 0;
		for (int k = 1; k < AcmKinds.COUNT; k++) {
			if (!AcmKinds.radar(k) || !wez.has(k)) continue;
			double x = wez.rmax(k, 2.5, 0, 0, 2.5);
			double n = Math.min(x, wez.rne(k, 2.5, 0, 0, 2.5));
			if (x - n > 100.0 && n > AcmFireControl.RADAR_MIN) {
				kind = k;
				rmax = x;
				rne = n;
				break;
			}
		}
		check(kind != AcmKinds.NONE, "a radar AAM with an Rne..Rmax gap exists", rne + ".." + rmax);
		if (kind == AcmKinds.NONE) return;
		double range = rne + 0.6 * (rmax - rne);
		int[] counts = new int[AcmKinds.COUNT];
		counts[kind] = 2;
		AcmLoadout load = new AcmLoadout(counts, false);
		double bold = AcmFireControl.personaAggression(0.5, 0.95);
		double shy = AcmFireControl.personaAggression(0.5, 0.10);
		AcmFireDecision fb = AcmFireControl.decide(new AcmFireInput(100, 9L, range, 0, 2.5, 0, 0, true, true, 10, 2.5, bold, load),
				wez, new AcmShotBook(), specs());
		AcmFireDecision fs = AcmFireControl.decide(new AcmFireInput(100, 9L, range, 0, 2.5, 0, 0, true, true, 10, 2.5, shy, load),
				wez, new AcmShotBook(), specs());
		AcmFireDecision in = AcmFireControl.decide(new AcmFireInput(100, 9L, rne * 0.9, 0, 2.5, 0, 0, true, true, 10, 2.5, shy, load),
				wez, new AcmShotBook(), specs());
		check(fb.fire && !fs.fire && in.fire, "bold persona shoots in Rne..Rmax, cautious waits, both shoot inside Rne",
				"bold " + bold + " " + fb.reason + " / shy " + shy + " " + fs.reason);
		AcmManeuverBrain mb = new AcmManeuverBrain();
		mb.setDifficultyTier(AcmPersona.ACE);
		AcmPersona ace = mb.persona(1234L);
		mb.setDifficultyTier(AcmPersona.ROOKIE);
		AcmPersona rookie = mb.persona(1234L);
		check(ace.tier == AcmPersona.ACE && rookie.tier == AcmPersona.ROOKIE && ace.reactionTicks < rookie.reactionTicks
				&& ace.aimErrorDeg < rookie.aimErrorDeg && ace.toMap().equals(AcmPersona.generate(1234L, AcmPersona.ACE).toMap()),
				"persona = f(ship id, tier); tier change regenerates (reaction / aim)", ace.reactionTicks + " vs " + rookie.reactionTicks);
		double sumAggr = 0;
		int n = 0;
		mb.setDifficultyTier(AcmPersona.MIXED);
		for (long id = 1; id <= 200; id++) {
			sumAggr += AcmFireControl.personaAggression(0.5, mb.persona(id).aggression);
			n++;
		}
		double mean = sumAggr / n;
		check(mean > 0.4 && mean < 0.6, "mixed tier: fire aggression spread around the server value", "" + mean);
	}
}

/** Records the maneuver brain's own output so the units test can compare it with what AcmBrain returns. */
final class AcmRecordingHook implements AcmManeuverHook {
	final AcmManeuverBrain inner;
	AcmCommand last;

	AcmRecordingHook(AcmManeuverBrain inner) {
		this.inner = inner;
	}

	@Override
	public AcmCommand maneuver(AcmSelf self, AcmContact target, List<AcmContact> contacts, AcmThreatView threat,
			AcmCommand proposed) {
		last = inner.maneuver(self, target, contacts, threat, proposed);
		return last;
	}
}

/** BvrRadarGate.NO_RING_RANGE (copied: the gate itself is Minecraft-facing; the test script checks the value). */
final class BvrNoRing {
	static final double RANGE = 400.0;
}
