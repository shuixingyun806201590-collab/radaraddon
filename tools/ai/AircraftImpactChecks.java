package com.yourname.radaraddon.vehicle.wheel;

import static com.yourname.radaraddon.vehicle.wheel.AircraftImpact.*;

public final class AircraftImpactChecks {
	private static final ImpactLimits LIMITS = ImpactLimits.DEFAULT;
	private static final WheelVec ZERO = WheelVec.ZERO, UP = WheelVec.UP;
	private static int passed;

	private static void check(boolean ok, String label) {
		if (!ok) throw new AssertionError(label);
		passed++;
	}

	private final AircraftImpactEvaluator evaluator = new AircraftImpactEvaluator();
	private WheelVec prev, velocity, normal = UP, ground = ZERO;
	private boolean pilot = true, gear = true, down = true;
	private double mass = 5000, pitch, roll, agl = 8;

	private AircraftImpactChecks(double total, double sink) {
		prev = velocity = new WheelVec(Math.sqrt(total * total - sink * sink), -sink, 0);
	}

	private AircraftImpact tick(boolean touch) {
		AircraftImpact result = evaluator.step(LIMITS, prev, velocity, normal, ground, pitch, roll,
				touch && down, touch && !down, down, pilot, gear, touch ? 0 : agl, mass, 0.05);
		prev = velocity;
		return result;
	}

	private AircraftImpactChecks air(int ticks) {
		for (int i = 0; i < ticks; i++) if (tick(false) != NONE) throw new AssertionError("airborne");
		return this;
	}

	private AircraftImpactChecks ready() {
		return air(AircraftImpactEvaluator.WARMUP + 15);
	}

	private static void classification() {
		check(new AircraftImpactChecks(45, 3).ready().tick(true) == NORMAL_LANDING, "45 m/s horizontal approach");
		check(new AircraftImpactChecks(40, 6).ready().tick(true) == NORMAL_LANDING, "6 inclusive");
		check(new AircraftImpactChecks(25, 8.5).ready().tick(true) == HARD_LANDING_DAMAGE, "burst tyre");
		check(new AircraftImpactChecks(12, 12).ready().tick(true) == HARD_LANDING_DAMAGE, "12 inclusive");
		check(new AircraftImpactChecks(16, 16).ready().tick(true) == CRASH, "stable descent");
		var t = new AircraftImpactChecks(35, 4).ready();
		t.down = false;
		check(t.tick(true) == BELLY_SLIDE && !t.evaluator.severeSlide(), "belly slide");
		t = new AircraftImpactChecks(35, 10.1).ready();
		t.down = false;
		check(t.tick(true) == CRASH, "gear up crash threshold");
		t = new AircraftImpactChecks(25, 3).ready();
		t.roll = -75;
		check(t.tick(true) == CRASH, "inverted");
		t = new AircraftImpactChecks(25, 3).ready();
		t.pitch = 46;
		check(t.tick(true) == CRASH, "steep pitch");
		t = new AircraftImpactChecks(25, 4.1).ready();
		t.roll = -26;
		check(t.tick(true) == HARD_LANDING_DAMAGE, "bank damage");
		t = new AircraftImpactChecks(15, 2).ready();
		t.roll = 75;
		check(t.tick(true) != CRASH, "upset speed strict");
		t = new AircraftImpactChecks(15.001, 2).ready();
		t.roll = 75;
		check(t.tick(true) == CRASH, "above upset speed");
		t = new AircraftImpactChecks(25, 4).ready();
		t.roll = 26;
		check(t.tick(true) == NONE, "bank threshold strict");
		t = new AircraftImpactChecks(35, 2).ready();
		t.normal = new WheelVec(-1, 0, 0);
		check(t.tick(true) == CRASH, "cliff normal");
		t = new AircraftImpactChecks(35, 3).ready();
		t.ground = new WheelVec(34, 0, 0);
		t.roll = 75;
		check(t.tick(true) != CRASH, "moving deck");
		t = new AircraftImpactChecks(16, 16).ready();
		t.velocity = ZERO;
		check(t.tick(true) == CRASH, "pre-impact velocity survives rebound");
	}

	private static void guards() {
		var t = new AircraftImpactChecks(16, 16);
		check(t.air(59).tick(true) == NONE, "spawn immunity");
		check(t.air(19).tick(true) == NONE, "80th tick immune");
		check(t.air(5).tick(true) == NONE, "bounce");
		check(t.air(14).tick(true) == NONE, "14 ticks too short");
		t.agl = 3;
		check(t.air(80).tick(true) == NONE, "apron oscillation");
		t.agl = 3.01;
		t.air(1);
		t.agl = 1;
		check(t.air(14).tick(true) == CRASH, "height once sufficient");
		check(t.evaluator.immunity() == 20, "cooldown");
		check(t.air(19).tick(true) == NONE, "no second event");
		check(t.tick(true) == NONE, "persistent contact");
		t = new AircraftImpactChecks(16, 16).ready();
		t.pilot = false;
		check(t.tick(true) == NONE, "unmanned tow");
		t.pilot = true;
		check(t.air(1).tick(true) == NONE, "boarding cannot inherit airtime");
		t.gear = false;
		check(t.air(30).tick(true) == NONE, "tyres or tracks");
		t.gear = true;
		t.mass = LIMITS.maxMass() + 1;
		check(t.air(30).tick(true) == NONE, "oversized ship");
		t.mass = Double.NaN;
		check(t.air(30).tick(true) == NONE, "missing mass");
		t = new AircraftImpactChecks(3, 3).ready();
		t.velocity = new WheelVec(0, -100, 0);
		check(t.tick(true) == NORMAL_LANDING && t.evaluator.sink() == 3, "real contact uses the approach before a spike");
		t = new AircraftImpactChecks(3, 3).ready();
		t.velocity = new WheelVec(0, -100, 0);
		check(t.tick(false) == NONE && !t.evaluator.armed() && t.evaluator.immunity() == 50, "unexplained airborne impulse");
		t.velocity = new WheelVec(0, -16, 0);
		check(t.air(50).tick(true) == NONE, "spike recovery protected");
		check(t.air(15).tick(true) == CRASH, "rearm after spike");
		t = new AircraftImpactChecks(3, 3).ready();
		t.velocity = new WheelVec(0, -20, 0);
		t.air(2);
		check(t.tick(true) == NORMAL_LANDING && t.evaluator.sink() == 3, "subthreshold outliers filtered");
		t = new AircraftImpactChecks(16, 16).ready();
		t.normal = ZERO;
		check(t.tick(true) == NONE, "invalid normal fails closed");
		t = new AircraftImpactChecks(16, 16).ready();
		t.evaluator.reset();
		check(t.air(60).tick(true) == NONE, "reload");
		t = new AircraftImpactChecks(16, 16).ready();
		t.velocity = new WheelVec(30, -16, 0);
		check(t.tick(false) == NONE && t.evaluator.immunity() == 50, "lateral jump");
	}

	private static void highSpeed() {
		for (int speed : new int[]{40,55,70,80}) {
			check(ImpactLimits.sweepLength(speed) >= speed * .05, "full tick sweep");
			for (boolean deployed : new boolean[]{true,false}) {
				var t = new AircraftImpactChecks(speed,0);
				t.agl = 40;
				t.down = deployed;
				t.ready();
				t.normal = new WheelVec(-1,0,0);
				t.velocity = new WheelVec(-6,0,0);
				check(LIMITS.incoming(t.prev,t.velocity) == t.prev, "sweep uses incoming velocity after bounce");
				check(t.tick(true) == CRASH && t.evaluator.sink() == speed, "wall at altitude");
				t = new AircraftImpactChecks(speed,speed).ready();
				t.down = deployed;
				t.velocity = new WheelVec(0,5,0);
				check(t.tick(true) == CRASH && t.evaluator.sink() == speed, "dive with rebound");
				t = new AircraftImpactChecks(speed,0).ready();
				t.normal = new WheelVec(-1,0,0);
				t.ground = new WheelVec(-speed,0,0);
				t.velocity = ZERO;
				check(t.tick(true) == CRASH && t.evaluator.sink() == speed*2, "head-on closing speed");
				t = new AircraftImpactChecks(speed,0).ready();
				t.normal = new WheelVec(-1,0,0);
				t.ground = new WheelVec(speed-2,0,0);
				check(t.tick(true) == NORMAL_LANDING && t.evaluator.sink() == 2, "co-moving contact");
			}
		}
	}

	private static void movingDeck() {
		for (double vertical : new double[]{-3, 0, 3}) {
			for (double sink : new double[]{3, 6, 8.5, 11, 12, 16}) {
				long now = 10_000_000;
				var velocity = new WheelVec(0, vertical - sink, -45);
				var plane = new WheelBodyState(new WheelVec(0, 1.3, 0), ZERO, WheelFrame.IDENTITY, velocity, ZERO, 5000);
				var deck = new WheelBodyState(ZERO, ZERO, WheelFrame.IDENTITY, new WheelVec(0, vertical, -10), ZERO, 80000);
				var ground = new WheelGround(0, 0, 0, -1, -1, new double[10], now);
				var gear = new WheelSpec[3];
				for (int i = 0; i < gear.length; i++) {
					WheelVec anchor = i == 0 ? new WheelVec(0, 0, -5) : new WheelVec(i == 1 ? 2 : -2, 0, 1);
					gear[i] = new WheelSpec(i, anchor, new WheelVec(0, 0, -1), i == 0 ? WheelKind.NOSE_GEAR : WheelKind.MAIN_GEAR,
							ground, WheelCommand.FREE, now, 1);
				}
				var decks = new WheelBodyState[]{deck, deck, deck};
				var solver = new WheelVehicleSolver();
				var result = solver.step(plane, gear, decks, 0.01, now);
				var frame = new LandingFrame(plane, gear, result, solver.lastContacts(), decks, now);
				int index = frame.loadedGear();
				if (index < 0 || !frame.deployed()) throw new AssertionError("missing gear load");
				var t = new AircraftImpactChecks(45, 0);
				t.prev = t.velocity = velocity;
				t.normal = frame.contacts()[index].normal();
				t.ground = frame.surfaceVelocity(index);
				AircraftImpact expected = sink <= 6 ? NORMAL_LANDING : sink <= 12 ? HARD_LANDING_DAMAGE : CRASH;
				check(t.ready().tick(true) == expected && Math.abs(t.evaluator.sink() - sink) < 1e-8,
						"solver contact, deck vertical speed " + vertical + ", relative sink " + sink);
			}
		}
	}

	public static void main(String[] args) {
		classification();
		guards();
		highSpeed();
		movingDeck();
		check(LandingFrame.damage(0, 200, 12, LIMITS) == WheelDamage.OK, "unloaded wheel");
		check(LandingFrame.damage(50, 200, 12, LIMITS) == WheelDamage.OK, "grazing");
		check(LandingFrame.damage(200, 200, 8.5, LIMITS) == WheelDamage.FLAT, "loaded tyre");
		check(LandingFrame.damage(100, 200, 11.5, LIMITS) == WheelDamage.FLAT, "secondary wheel");
		check(LandingFrame.damage(200, 200, 11.5, LIMITS) == WheelDamage.GONE, "peak load");
		System.out.println("Aircraft impact checks passed: " + passed);
	}
}
