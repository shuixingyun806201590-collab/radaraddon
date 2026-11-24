package com.yourname.radaraddon.bread.hardkill;

/** B2A-2 3.3 offline: production BreadApsPower. */
public final class BreadApsPowerTest {
	private static int pass, fail;

	private static void ok(boolean c, String what) {
		if (c) { pass++; System.out.println("PASS " + what); } else { fail++; System.out.println("FAIL " + what); }
	}

	public static void main(String[] args) {
		ok(!BreadApsPower.canStart(2399), "2399 cannot switch on");
		ok(BreadApsPower.canStart(2400), "2400 can switch on");
		int stored = 10_000, charges = 0;
		for (long t = 0; t < 20; t++) if (BreadApsPower.standbyTick(t, 7)) { stored = BreadApsPower.afterStandby(stored); charges++; }
		ok(charges == 1 && stored == 9_600, "standby over 20 ticks: one charge of 400 (" + charges + ", " + stored + ")");
		ok(BreadApsPower.afterStandby(300) == -1, "300 left at a standby point -> switch off");
		ok(!BreadApsPower.canFire(1999), "1999 cannot fire");
		ok(BreadApsPower.canFire(2000) && 2000 - BreadApsPower.SHOT_COST == 0, "2000 fires and leaves 0");
		int[] none = BreadApsPower.plan(5_000, new int[0], BreadApsPower.DRAW_MAX, BreadApsPower.DRAW_BATTERIES);
		ok(none.length == 0, "3.3a no batteries -> takes 0");
		int[] two = BreadApsPower.plan(5_000, new int[] {3_000, 3_000}, Integer.MAX_VALUE, BreadApsPower.DRAW_BATTERIES);
		ok(two[0] == 3_000 && two[1] == 2_000, "3.3a two batteries of 3000, short 5000 (no per-draw cap) -> 3000 + 2000 = 5000, not more");
		int[] capped = BreadApsPower.plan(5_000, new int[] {3_000, 3_000}, BreadApsPower.DRAW_MAX, BreadApsPower.DRAW_BATTERIES);
		ok(capped[0] + capped[1] == 4_000 && capped[0] == 3_000, "3.3a same with the 4000-per-draw cap -> 4000 (3000 + 1000)");
		int[] nine = BreadApsPower.plan(9_000, new int[] {1, 1, 1, 1, 1, 1, 1, 1, 1}, Integer.MAX_VALUE, BreadApsPower.DRAW_BATTERIES);
		ok(java.util.Arrays.stream(nine).sum() == 8 && nine[8] == 0, "3.3a at most 8 batteries per draw");
		System.out.println("APS_POWER done: " + pass + " pass, " + fail + " fail");
		if (fail > 0) System.exit(1);
	}
}
