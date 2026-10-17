package com.yourname.radaraddon.deadlystrike;

/**
 * 武器大类：导弹 / 机炮 / 炸弹。小类 0–11。
 */
public final class DsWepClass {

	public static final int MISSILE = 0;
	public static final int GUN = 1;
	public static final int BOMB = 2;

	private static final int[] MISSILES = {4, 5, 8, 10, 3, 2};
	private static final int[] GUNS = {0, 1, 6};
	private static final int[] BOMBS = {7, 9, 11};

	private DsWepClass() {
	}

	public static int ofKind(int wepKind) {
		int k = DsTuneSheet.clampWeapon(wepKind);
		if (k == 7 || k == 11) {
			return BOMB;
		}
		if (k == 0 || k == 1 || k == 6) {
			return GUN;
		}
		return MISSILE;
	}

	public static int clamp(int cls) {
		if (cls < 0 || cls > 2) {
			return MISSILE;
		}
		return cls;
	}

	public static int[] kindsOf(int cls) {
		if (cls == BOMB) {
			return BOMBS;
		}
		if (cls == GUN) {
			return GUNS;
		}
		return MISSILES;
	}

	public static int cycle(int cls, int current) {
		int[] ks = kindsOf(cls);
		int now = DsTuneSheet.clampWeapon(current);
		for (int i = 0; i < ks.length; i++) {
			if (ks[i] == now) {
				return ks[(i + 1) % ks.length];
			}
		}
		return ks[0];
	}

	public static int first(int cls) {
		return kindsOf(cls)[0];
	}

	public static String label(int cls) {
		if (cls == GUN) {
			return "机炮";
		}
		if (cls == BOMB) {
			return "炸弹";
		}
		return "导弹";
	}
}
