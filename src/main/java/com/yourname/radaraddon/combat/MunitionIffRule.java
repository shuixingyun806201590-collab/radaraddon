package com.yourname.radaraddon.combat;

/**
 * IFF-1 (user 11-04: a teammate's weapons were intercepted by an IFF-bound friendly anti-missile system): friend-or-foe of one
 * incoming munition for every defender, on a hull or on the ground. Pure, first match wins:
 * <ol>
 * <li>launched by the defender's own hull (launch / host / from hull == own hull): OWN;</li>
 * <li>the defender has an IFF code and the launch stamp, a launcher hull's live code, the owner player's vehicle code, or (no launcher
 * hull at all) the ground IFF area of the launch point / on-foot player equals it: FRIEND (a code of 0 never matches, so two unset sides are not friends);</li>
 * <li>a launcher hull or the owner player is a TAOV team-mate / ally of the defender hull: FRIEND;</li>
 * <li>else HOSTILE / unknown (still engaged).</li>
 * </ol>
 * Before IFF-1 every IFF test sat inside {@code if (ownShipId != 0L)}: a ground ECS / APS / CIWS judged no IFF at all.
 * Top-level class.
 */
public final class MunitionIffRule {
	private MunitionIffRule() {
	}

	/** The defender's effective code: the hull's registry code, else the station's own block code, else the area code. */
	public static int ownCode(long ownShipId, int shipCode, int stationCode, int areaCode) {
		if (ownShipId != 0L && shipCode != 0) return shipCode;
		if (stationCode != 0) return stationCode;
		return areaCode;
	}

	/**
	 * The launcher code stamped at launch (other mods' rounds; this mod's rounds keep the launch-hull stamp of
	 * BreadMissileVsSafety): the launch hull, else the host hull, else the hull the round spawned on. First non-zero.
	 */
	public static int launchCode(int launchShipCode, int hostCode, int fromCode) {
		if (launchShipCode != 0) return launchShipCode;
		if (hostCode != 0) return hostCode;
		return fromCode;
	}

	public static boolean own(MunitionIffFacts f) {
		long own = f.ownShipId;
		return own != 0L && (f.launchShip == own || f.hostShip == own || f.fromShip == own);
	}

	/** Zero is unassigned on both sides, never an implied alliance. */
	public static boolean sameCode(int defender, int contact) {
		return defender > 0 && defender == contact;
	}

	public static boolean codeMatch(MunitionIffFacts f) {
		int c = f.ownCode;
		if (c == 0) return false;
		return f.stampCode == c || f.launchCode == c || f.hostCode == c || f.fromCode == c || f.playerShipCode == c
				|| f.areaCode == c;
	}

	/** Own or friendly launch: not a threat to warn about or intercept. */
	public static boolean friendly(MunitionIffFacts f) {
		if (own(f)) return true;
		if (codeMatch(f)) return true;
		return f.ownShipId != 0L && (f.launcherAlly || f.playerAlly);
	}
}
