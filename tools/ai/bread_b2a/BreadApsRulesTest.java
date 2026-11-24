package com.yourname.radaraddon.bread.hardkill;

/** BREAD-B2A acceptance 1 (offline): calls the production BreadApsRules. APS at the origin facing +Z. */
public final class BreadApsRulesTest {
	private static int pass, fail;

	private static void ok(boolean c, String what) {
		if (c) { pass++; System.out.println("PASS " + what); } else { fail++; System.out.println("FAIL " + what); }
	}

	private static boolean veh(double px, double py, double pz, double vx, double vy, double vz) {
		return BreadApsRules.canEngage(0, 0, 0, 0, 0, 1, px, py, pz, vx, vy, vz, BreadApsKind.VEHICLE);
	}

	private static boolean por(double px, double py, double pz, double vx, double vy, double vz) {
		return BreadApsRules.canEngage(0, 0, 0, 0, 0, 0, px, py, pz, vx, vy, vz, BreadApsKind.PORTABLE);
	}

	public static void main(String[] args) {
		double[][] r = {{0.5, 0}, {0.51, 1.0}, {3.99, 1.0}, {4.0, 0.8}, {5.99, 0.8}, {6.0, 0.6}, {7.99, 0.6}, {8.0, 0.4}, {9.99, 0.4}, {10.0, 0.2}, {11.99, 0.2}, {12.0, 0.1}, {20.0, 0.1}};
		for (double[] x : r) ok(BreadApsRules.rate(x[0]) == x[1], "rate(" + x[0] + ") = " + x[1] + " (" + BreadApsRules.rate(x[0]) + ")");
		ok(veh(0, 0, 10, 0, 0, -6), "vehicle: straight ahead 10, head-on 6/t -> engage");
		ok(!veh(0, 0, -10, 0, 0, 6), "vehicle: straight behind 10, closing -> no");
		ok(por(0, 0, -10, 0, 0, 6), "portable: straight behind 10, closing -> engage");
		ok(!veh(0, 0, 21, 0, 0, -0.9), "vehicle: 21 ahead, slow so P+V still outside -> no");
		ok(!veh(8, 0, 10, 0, 0, -6), "vehicle: head-on but passing 8 wide -> no");
		ok(veh(0, 0, 24, 0, 0, -6), "vehicle: P 24 out (outside), P+V 18 (inside) -> engage");
		ok(!veh(0, 0, 10, 0, 0, -0.3), "vehicle: speed 0.3 -> no");
		ok(!veh(0, 0, 10, 0, 0, 6), "vehicle: ahead but flying away -> no");
		ok(veh(5, 0, 5, -4, 0, -4), "vehicle: 45 deg off axis, closing -> engage");
		ok(!veh(10, 0, -1, -6, 0, 0), "vehicle: from the side-rear (outside 75 deg) -> no");
		ok(!por(0, 0, 16, 0, 0, -0.9), "portable: 16 out, slow -> no");
		ok(!veh(0, 0, -6, 0, 0, 6), "vehicle: from behind, next step lands exactly on the APS -> no (container B1 find)");
		ok(!veh(0, 0, -3, 0, 0, 6), "vehicle: 3 behind, speed 6 toward O (next step lands 3 in front) -> no (review H3)");
		ok(veh(0, 0, 23, 0, 0, -6), "vehicle: 23 ahead, speed 6 toward O (steps over the edge) -> engage (review H3)");
		// B2A-2 3.2 ROTATING (base station): all round, 20 blocks
		ok(BreadApsRules.canEngage(0, 0, 0, 0, 0, 1, 0, 0, -10, 0, 0, 6, BreadApsKind.ROTATING), "rotating: straight behind 10, head-on -> engage");
		ok(!BreadApsRules.canEngage(0, 0, 0, 0, 0, 1, 0, 0, 21, 0, 0, -0.9, BreadApsKind.ROTATING), "rotating: 21 out (slow) -> no");
		// yawTo: forward +Z, right -X (south-facing block: clockwise of south is west)
		double[][] yaw = {{0, 0, 5, 0}, {-5, 0, 0, 90}, {0, 0, -5, 180}, {5, 0, 0, -90}};
		for (double[] y : yaw) {
			double got = BreadApsRules.yawTo(0, 0, 1, -1, 0, 0, y[0], y[1], y[2]);
			ok(Math.abs(BreadApsRules.wrap(got - y[3])) < 1e-9, "yawTo (" + y[0] + "," + y[2] + ") = " + y[3] + " (" + got + ")");
		}
		double c = 0; int n = 0;
		while (Math.abs(BreadApsRules.wrap(170 - c)) > 1e-9 && n < 20) { double nx = BreadApsRules.step(c, 170, 30); if (n == 0) ok(nx == 30, "step(0,170,30) goes the short way (+30)"); c = nx; n++; }
		ok(n == 6, "step(0, 170, 30) reaches 170 in 6 ticks (" + n + ")");
		ok(BreadApsRules.step(170, -170, 30) == -170, "step(170, -170, 30) arrives in one step across +-180 (" + BreadApsRules.step(170, -170, 30) + ")");
		ok(BreadApsRules.aligned(0, 15) && !BreadApsRules.aligned(0, 15.01) && BreadApsRules.aligned(175, -170), "aligned: 15 deg yes, 15.01 no, across 180 yes");
		// review (a): tracking range separate from the 20-block firing range
		ok(BreadApsRules.trackRange(6) == 64 && BreadApsRules.trackRange(2) == 36, "trackRange: speed 6 -> 64 (cap), speed 2 -> 36");
		ok(BreadApsRules.canTrack(0, 0, 0, 0, 0, -60, 0, 0, 6) && !BreadApsRules.canEngage(0, 0, 0, 0, 0, 1, 0, 0, -60, 0, 0, 6, BreadApsKind.ROTATING),
				"60 behind, speed 6 toward O: canTrack yes, canEngage no");
		ok(!BreadApsRules.canTrack(0, 0, 0, 0, 0, -30, 0, 0, -6), "flying away: canTrack no");
		System.out.println("APS_RULES done: " + pass + " pass, " + fail + " fail");
		if (fail > 0) System.exit(1);
	}
}
