package com.yourname.radaraddon.ai.acm;

/**
 * Missile kind codes used inside the ACM brain (int constants, never an enum switch on the tick path).
 * Mirrors guidance.aam.AamKind for the air-to-air kinds the AI can carry on racks.
 */
public final class AcmKinds {
	public static final int NONE = 0;
	/** AamKind.IR_FOX2 (racks 13, 16). */
	public static final int IR = 1;
	/** AamKind.SARH_FOX1 (rack 20 medium; bread medium entity is tagged SARH). */
	public static final int SARH = 2;
	/** AamKind.ARH_FOX3_MED (same kinematics as SARH, own pitbull). */
	public static final int ARH_MED = 3;
	/** AamKind.ARH_FOX3_FAR (racks 14, 17). */
	public static final int ARH_FAR = 4;
	public static final int COUNT = 5;

	private static final String[] NAMES = {"NONE", "IR_FOX2", "SARH_FOX1", "ARH_FOX3_MED", "ARH_FOX3_FAR"};

	private AcmKinds() {
	}

	public static String name(int kind) {
		return kind >= 0 && kind < NAMES.length ? NAMES[kind] : "NONE";
	}

	public static int parse(String name) {
		if (name == null) return NONE;
		for (int i = 0; i < NAMES.length; i++) {
			if (NAMES[i].equals(name)) return i;
		}
		return NONE;
	}

	public static boolean radar(int kind) {
		return kind == SARH || kind == ARH_MED || kind == ARH_FAR;
	}

	public static boolean ir(int kind) {
		return kind == IR;
	}

	/** Rack kind (DsWeaponSlot.rackKind) to missile kind; NONE for non air-to-air racks. */
	public static int ofRack(int rackKind) {
		rackKind = com.yourname.radaraddon.fleet.FleetRackKinds.base(rackKind);
		if (rackKind == 13 || rackKind == 16) return IR;
		if (rackKind == 14 || rackKind == 17) return ARH_FAR;
		if (rackKind == 20) return SARH;
		return NONE;
	}

	/** WEZ table key: ARH_MED shares the SARH airframe/motor. */
	public static int wezKey(int kind) {
		return kind == ARH_MED ? SARH : kind;
	}
}
