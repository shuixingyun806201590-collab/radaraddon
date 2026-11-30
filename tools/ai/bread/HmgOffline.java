package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.client.bread.BreadHmgAnim;

/** Offline checks for the heavy machine gun. {@code java HmgOffline} or {@code --mutate N}. */
public final class HmgOffline {
	private static int fails;

	public static void main(String[] args) {
		int mutate = args.length == 2 && "--mutate".equals(args[0]) ? Integer.parseInt(args[1]) : 0;
		check(mutate);
		if (fails != 0) {
			System.err.println("FAIL " + fails);
			System.exit(1);
		}
		System.out.println("ok");
	}

	private static void check(int mutate) {
		double[] c = BreadHmgRules.clampAim(60, 40);
		eq(c[0], 60); eq(c[1], 40);
		c = BreadHmgRules.clampAim(-60, -15);
		eq(c[0], -60); eq(c[1], -15);
		c = BreadHmgRules.clampAim(90, 80);
		eq(c[0], mutate == 1 ? 90 : 60);
		eq(c[1], 40);
		c = BreadHmgRules.clampAim(190, 0);
		eq(c[0], mutate == 2 ? 190 : -60);
		float[] facings = {180, 0, 90, -90};
		double[][] angles = {{0, 0}, {30, 20}, {-40, -10}, {10, 35}};
		for (float f : facings) {
			for (double[] a : angles) {
				double[] d = BreadHmgRules.dir(f, a[0], a[1]);
				if (mutate == 3) d[0] = -d[0];
				double[] back = BreadHmgRules.relAim(d[0], d[1], d[2], f);
				double[] clamped = BreadHmgRules.clampAim(back[0], back[1]);
				near(clamped[0], a[0]);
				near(clamped[1], a[1]);
			}
		}
		// BREAD-HMG-2: the muzzle is the drawn barrel end, and the drawn barrel axis runs along the shot for every facing / aim / model
		double[] m = BreadHmgRules.muzzleBuilt(0, 180, 0, 0);
		near(m[0], 0); near(m[1], 8.5 / 16.0); near(m[2], -1.55);
		for (int kind = 0; kind < BreadHmgRules.MODELS.length; kind++) for (float f : facings) for (double[] a : angles) {
			double ay = mutate == 9 ? -a[0] : a[0];
			double[] barrel = BreadHmgRules.BARREL[kind];
			double[] tip = BreadHmgRules.gunPoint(kind, f, ay, a[1], barrel[0], barrel[1], barrel[2]);
			double[] back = BreadHmgRules.gunPoint(kind, f, ay, a[1], barrel[0], barrel[1], barrel[2]+1);
			double[] d = BreadHmgRules.dir(f, a[0], a[1]);
			double ax = tip[0] - back[0], ayy = tip[1] - back[1], az = tip[2] - back[2], len = Math.sqrt(ax * ax + ayy * ayy + az * az);
			near(ax / len, d[0]); near(ayy / len, d[1]); near(az / len, d[2]);
			double[] mz = BreadHmgRules.muzzleBuilt(kind, f, ay, a[1]);
			near(mz[0] - tip[0], d[0] * BreadHmgRules.MUZZLE_AHEAD); near(mz[2] - tip[2], d[2] * BreadHmgRules.MUZZLE_AHEAD);
		}
		// One fresh box loads exactly 150 rounds; a nonempty belt cannot eat another box.
		eq(BreadHmgRules.BELT,150);
		eq(BreadHmgRules.reloadTake(0, 1, 0), mutate == 4 ? 1 : 150);
		eq(BreadHmgRules.reloadTake(0, 0, 1), 150);
		eq(BreadHmgRules.reloadTake(40, 1, 1), 0);
		eq(BreadHmgRules.reloadTake(100, 10, 10), 0);
		eq(BreadHmgRules.reloadTake(0, 0, 0), 0);
		boolean fire = BreadHmgRules.mayFire(true, true, 5, false, true);
		if (mutate == 5) fire = BreadHmgRules.mayFire(true, false, 5, false, true);
		expect(fire);
		expect(!BreadHmgRules.mayFire(true, false, 5, false, true) || mutate == 5);
		boolean reloadingShot = BreadHmgRules.mayFire(false, true, 5, true, true);
		expect(mutate == 6 ? reloadingShot : !reloadingShot);
		expect(!BreadHmgRules.mayFire(true, false, 0, false, false));
		expect(BreadHmgRules.mayFire(true, false, 150, false, false));
		expect(!BreadHmgRules.mayFire(true, false, 150, true, false));
		for(int kind=3;kind<BreadHmgRules.MODELS.length;kind++) {
			eq(BreadHmgRules.kind(BreadHmgRules.MODELS[kind]),kind);
			expect(BreadHmgRules.isStandId(BreadHmgRules.MODELS[kind]));
			for(float f:facings)for(double[] a:angles) {
				double[] p=BreadHmgRules.PIVOT[kind];
				double[] fixed=BreadHmgRules.gunPoint(kind,f,0,0,p[0],p[1],p[2]);
				double[] moved=BreadHmgRules.gunPoint(kind,f,a[0],a[1],p[0],p[1],p[2]);
				for(int i=0;i<3;i++)near(fixed[i],moved[i]);
			}
			if(kind%2==0) {
				eq(BreadHmgRules.seatHeight(kind)-BreadHmgRules.seatHeight(kind-1),.75);
				for(int i=0;i<3;i++)eq(BreadHmgRules.BARREL[kind][i]-BreadHmgRules.BARREL[kind-1][i],i==1?.75:0);
			}
		}
		expect(!BreadHmgRules.mayFire(false, true, 5, false, false));
		eqD(BreadHmgAnim.recoil(0), 1.5);
		eqD(BreadHmgAnim.recoil(3), mutate == 7 ? 1.5 : 0);
		eqD(BreadHmgAnim.recoil(100), 0);
		eqD(BreadHmgAnim.recoil(-1), 0);
		double prev = 1.5;
		for (int i = 0; i <= 3; i++) {
			double r = BreadHmgAnim.recoil(i);
			expect(r <= prev + 1e-9);
			prev = r;
		}
		eqD(BreadHmgAnim.reloadDip(0, 60), 0);
		eqD(BreadHmgAnim.reloadDip(60, 60), mutate == 8 ? 20 : 0);
		eqD(BreadHmgAnim.reloadDip(30, 60), 20);
		eqD(BreadHmgAnim.reloadDip(-1, 60), 0);
		for (int i = 0; i <= 60; i++) expect(BreadHmgAnim.reloadDip(i, 60) <= 20.0001);
	}

	private static void eq(double a, double b) { if (Math.abs(a - b) > 1e-9) fails++; }
	private static void eqD(double a, double b) { eq(a, b); }
	private static void near(double a, double b) { if (Math.abs(a - b) > 1e-6) fails++; }
	private static void expect(boolean v) { if (!v) fails++; }
}
