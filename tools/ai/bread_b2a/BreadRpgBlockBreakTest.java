package com.yourname.radaraddon.bread.rpg;

import java.util.Arrays;
import java.util.List;

/** BREAD-B2A 3.2a offline: production BreadRpgBlockBreak.pick (4 cells, budget 24, cost max(resistance,1)). */
public final class BreadRpgBlockBreakTest {
	private static int pass, fail;
	private static final double IRON = 6.0, OBSIDIAN = 1200.0, PLANKS = 3.0, ERA = 6.0;

	private static void eq(String what, int want, List<Integer> got) {
		if (got.size() == want) { pass++; System.out.println("PASS " + what + " -> " + got.size() + " " + got); }
		else { fail++; System.out.println("FAIL " + what + ": want " + want + " got " + got); }
	}

	private static List<Integer> row(BreadRpgCell k, double r, int n, boolean heat) {
		BreadRpgCell[] kinds = new BreadRpgCell[n];
		double[] res = new double[n];
		Arrays.fill(kinds, k);
		Arrays.fill(res, r);
		return BreadRpgBlockBreak.pick(kinds, res, heat);
	}

	public static void main(String[] args) {
		eq("HEAT four iron in a row", 4, row(BreadRpgCell.SOLID, IRON, 4, true));
		eq("HEAT five iron in a row", 4, row(BreadRpgCell.SOLID, IRON, 5, true));
		eq("HEAT obsidian", 0, row(BreadRpgCell.SOLID, OBSIDIAN, 5, true));
		eq("HEAT eight planks", 4, row(BreadRpgCell.SOLID, PLANKS, 8, true));
		eq("HEAT ERA hit, iron behind", 1, BreadRpgBlockBreak.pick(new BreadRpgCell[] {BreadRpgCell.ERA, BreadRpgCell.SOLID, BreadRpgCell.SOLID},
				new double[] {ERA, IRON, IRON}, true));
		eq("HEAT slat cage hit, iron behind", 1, BreadRpgBlockBreak.pick(new BreadRpgCell[] {BreadRpgCell.CAGE, BreadRpgCell.SOLID},
				new double[] {3, IRON}, true));
		eq("HEAT air gap then iron x2", 2, BreadRpgBlockBreak.pick(new BreadRpgCell[] {BreadRpgCell.SOLID, BreadRpgCell.AIR, BreadRpgCell.SOLID},
				new double[] {IRON, 0, IRON}, true));
		eq("HEAT stops at an unbreakable cell", 1, BreadRpgBlockBreak.pick(new BreadRpgCell[] {BreadRpgCell.SOLID, BreadRpgCell.BLOCKED, BreadRpgCell.SOLID},
				new double[] {IRON, 0, IRON}, true));
		eq("HE iron face (hit + 3)", 4, row(BreadRpgCell.SOLID, IRON, 4, false));
		eq("HE obsidian", 0, row(BreadRpgCell.SOLID, OBSIDIAN, 4, false));
		eq("HE skips a blocked neighbour", 3, BreadRpgBlockBreak.pick(new BreadRpgCell[] {BreadRpgCell.SOLID, BreadRpgCell.BLOCKED, BreadRpgCell.SOLID, BreadRpgCell.SOLID},
				new double[] {IRON, 0, IRON, IRON}, false));
		eq("budget: two cells of 12 resistance", 2, row(BreadRpgCell.SOLID, 12, 5, true));
		System.out.println("RPG_BLOCKBREAK done: " + pass + " pass, " + fail + " fail");
		if (fail > 0) System.exit(1);
	}
}
