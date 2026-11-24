package com.yourname.radaraddon.bread.rpg;

/** BREAD-B2A acceptance 3 (offline): calls the production BreadRpgBackblast.damageAt. */
public final class BreadRpgBackblastTest {
	private static int pass, fail;

	private static void eq(String name, double want, double got) {
		if (Math.abs(want - got) < 1e-4) { pass++; System.out.println("PASS " + name + " = " + got); }
		else { fail++; System.out.println("FAIL " + name + ": want " + want + " got " + got); }
	}

	/** Shooter eye at the origin looking +X; the point is r blocks away at angle deg off the back axis (in the XZ plane). */
	private static float at(double r, double degOffBack) {
		double a = Math.toRadians(degOffBack);
		return BreadRpgBackblast.damageAt(0, 1.6, 0, 1, 0, 0, -r * Math.cos(a), 1.6, r * Math.sin(a));
	}

	public static void main(String[] args) {
		eq("behind 1", 8, at(1, 0));
		eq("behind 6", 2, at(6, 0));
		eq("behind 7", 0, at(7, 0));
		eq("side-back 45deg 3", 0, at(3, 45));
		eq("front 3", 0, BreadRpgBackblast.damageAt(0, 1.6, 0, 1, 0, 0, 3, 1.6, 0));
		eq("front 0 (at eye)", 0, BreadRpgBackblast.damageAt(0, 1.6, 0, 1, 0, 0, 0, 1.6, 0));
		// shape checks beyond the card's five
		eq("behind 2", 8, at(2, 0));
		eq("behind 4 (linear)", 5, at(4, 0));
		eq("inside cone 25deg 3", 8 - 1.5, at(3, 25));
		eq("zero look vector", 0, BreadRpgBackblast.damageAt(0, 0, 0, 0, 0, 0, -1, 0, 0));
		System.out.println("RPG_BACKBLAST done: " + pass + " pass, " + fail + " fail");
		if (fail > 0) System.exit(1);
	}
}
