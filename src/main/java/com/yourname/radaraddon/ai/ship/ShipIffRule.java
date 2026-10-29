package com.yourname.radaraddon.ai.ship;

/**
 * Friend or foe for a player-placed ship AI core (SH-3; user 10-29: the core belongs to who placed it, friend by the hull's IFF code /
 * team / owner, attack the campaign's units, hostile TAOV AI and hulls the IFF names hostile, players with no IFF code only when the
 * owner switches that on). Pure, in this order, first match wins:
 * <ol>
 * <li>itself, the owner, a sister core of the same owner, an exempt person: FRIEND;</li>
 * <li>both IFF codes set and equal: FRIEND; a TAOV ally / hired AI: FRIEND;</li>
 * <li>it fired on this hull (ShipAttackLog): HOSTILE (self-defence, whatever its code);</li>
 * <li>a live campaign unit, a TAOV AI that is no ally: HOSTILE;</li>
 * <li>both codes set and different: HOSTILE;</li>
 * <li>no code on one side (an unknown player hull or person): HOSTILE only with the engage-unset switch, else NEUTRAL.</li>
 * </ol>
 * Top-level class.
 */
public final class ShipIffRule {
	private ShipIffRule() {
	}

	public static ShipIffVerdict judge(ShipIffFacts f) {
		if (f.self || f.owner || f.sisterCore || f.exempt) return ShipIffVerdict.FRIEND;
		boolean bothSet = f.ownCode != 0 && f.otherCode != 0;
		if (bothSet && f.ownCode == f.otherCode) return ShipIffVerdict.FRIEND;
		if (f.taovAi && f.taovAlly) return ShipIffVerdict.FRIEND;
		if (f.attacker) return ShipIffVerdict.HOSTILE;
		if (f.campaignUnit) return ShipIffVerdict.HOSTILE;
		if (f.taovAi) return ShipIffVerdict.HOSTILE;
		if (bothSet) return ShipIffVerdict.HOSTILE;
		return f.engageUnset ? ShipIffVerdict.HOSTILE : ShipIffVerdict.NEUTRAL;
	}

	/** Whether the rules of engagement let the hull fire on a HOSTILE now. */
	public static boolean mayFire(ShipRoe roe, boolean attacked) {
		if (roe == ShipRoe.HOLD_FIRE) return false;
		return roe == ShipRoe.FREE || attacked;
	}
}
