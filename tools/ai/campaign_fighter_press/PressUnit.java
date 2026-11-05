package com.yourname.radaraddon.ai;

/** AGGR-1: table checks on the production CampaignFighterPress. Prints OK / FAIL lines. */
public final class PressUnit {
	static int fails;

	static void check(String name, boolean ok) {
		if (!ok) fails++;
		System.out.println((ok ? "OK " : "FAIL ") + name);
	}

	public static void main(String[] a) {
		// who flies it
		check("eligible: campaign FIGHTER noxes-FOX3 on the BVR graph", CampaignFighterPress.eligible(true, true, true, false, "default:noxes-FOX3", true));
		check("eligible: campaign FIGHTER noxes-FOX2", CampaignFighterPress.eligible(true, true, true, false, "default:noxes-FOX2", true));
		check("eligible: the unit's default blueprint default:noxes", CampaignFighterPress.eligible(true, true, true, false, "default:noxes", true));
		check("not eligible: switch off", !CampaignFighterPress.eligible(false, true, true, false, "default:noxes-FOX3", true));
		check("not eligible: not a campaign unit (DS / /cai / ACM hulls)", !CampaignFighterPress.eligible(true, false, true, false, "default:noxes-FOX3", true));
		check("not eligible: the ace", !CampaignFighterPress.eligible(true, true, true, true, "default:noxes-FOX3", true));
		check("not eligible: a bomber / heli unit", !CampaignFighterPress.eligible(true, true, false, false, "default:noxes-FOX3", true));
		check("not eligible: not on the BVR graph", !CampaignFighterPress.eligible(true, true, true, false, "default:noxes-FOX3", false));
		check("not eligible: ground-attack noxes-bomb / noxes-jdam", !CampaignFighterPress.eligible(true, true, true, false, "default:noxes-bomb", true)
				&& !CampaignFighterPress.eligible(true, true, true, false, "noxes-jdam", true));
		check("not eligible: other airframes", !CampaignFighterPress.eligible(true, true, true, false, "default:jh17", true)
				&& !CampaignFighterPress.eligible(true, true, true, false, null, true));

		// weapons: no range band, safety minimum, reach, nose, one at a time
		int F = CampaignFighterPress.ACT_FACE, G = CampaignFighterPress.ACT_GUN;
		CampaignFighterPress p = new CampaignFighterPress();
		p.target(1);
		check("below the 85 m safety minimum: no missile", p.weapon(0, G, 60, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE);
		check("84 m: no missile, 85 m: fires", p.weapon(0, G, 84.9, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE
				&& p.weapon(0, G, 85, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_IR);
		check("100 m with IR: IR", p.weapon(0, G, 100, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_IR);
		check("100 m radar only: radar (the old path never fired it under 800)", p.weapon(0, G, 100, 1, Double.NaN, 0, 4, false) == CampaignFighterPress.WPN_RADAR);
		check("500 m radar only: radar", p.weapon(0, F, 500, 1, Double.NaN, 0, 4, false) == CampaignFighterPress.WPN_RADAR);
		check("1500 m IR only: beyond the IR seeker, none", p.weapon(0, F, 1500, 1, Double.NaN, 4, 0, false) == CampaignFighterPress.WPN_NONE);
		check("1500 m both: radar", p.weapon(0, F, 1500, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_RADAR);
		check("2300 m: beyond radar missile reach", p.weapon(0, F, 2300, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE);
		check("radar picture reach 1200 caps a 1500 m shot", p.weapon(0, F, 1500, 1, 1200, 0, 4, false) == CampaignFighterPress.WPN_NONE
				&& p.weapon(0, F, 1100, 1, 1200, 0, 4, false) == CampaignFighterPress.WPN_RADAR);
		check("nose off (0.9): none", p.weapon(0, F, 600, 0.9, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE);
		check("own round still in its first seconds: none", p.weapon(0, F, 600, 1, Double.NaN, 2, 4, true) == CampaignFighterPress.WPN_NONE);
		check("no missiles: none", p.weapon(0, F, 600, 1, Double.NaN, 0, 0, false) == CampaignFighterPress.WPN_NONE);
		check("evading / breaking: none", p.weapon(0, CampaignFighterPress.ACT_EVADE, 600, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE
				&& p.weapon(0, CampaignFighterPress.ACT_BREAK, 600, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE);
		p.fired(1000, 2000);
		int hold = CampaignFighterPress.holdTicks(2000);
		check("after a 2000 m shot the next waits its flight (" + hold + " ticks)", hold == 200
				&& p.weapon(1000 + hold - 1, F, 1500, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_NONE
				&& p.weapon(1000 + hold, F, 1500, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_RADAR);
		check("after a 300 m shot the next waits only SHOT_GAP", CampaignFighterPress.holdTicks(300) == CampaignFighterPress.SHOT_GAP);
		p.target(2);
		check("a new target: no hold left over", p.weapon(1001, F, 1500, 1, Double.NaN, 2, 4, false) == CampaignFighterPress.WPN_RADAR);

		// motion
		CampaignFighterPress m = new CampaignFighterPress();
		m.target(1);
		check("no missile, 900 m: close in", m.step(0, 900, false, 0, 0, 0, 900, Double.NaN, Double.NaN, 0) == F);
		check("no missile, 1900 m: close in (no standoff)", m.step(1, 1900, false, 0, 0, 0, 1900, Double.NaN, Double.NaN, 0) == F);
		check("200 m: guns", m.step(2, 200, false, 0, 0, 0, 200, Double.NaN, Double.NaN, 0) == G);
		check("20 m: collision break only", m.step(3, 20, false, 0, 0, 0, 20, Double.NaN, Double.NaN, 0) == CampaignFighterPress.ACT_BREAK);
		// missile from straight ahead (north = +z): beam is +-90
		int act = m.step(10, 1000, true, 0, 0, 0, 1000, 0, 800, 10);
		check("inbound: three-nine beam", act == CampaignFighterPress.ACT_EVADE && Math.abs(Math.abs(m.evadeYaw()) - 90.0) < 1e-6);
		check("beam side is the one nearer the current heading", m.evadeYaw() > 0);
		// open cap: range grows 5 a tick while still inbound
		long t = 11;
		double r = 1000;
		int ticks = 0;
		while (m.step(t, r, true, 0, 0, 0, r, 0, 800, 90) == CampaignFighterPress.ACT_EVADE && ticks < 400) { t++; r += 5; ticks++; }
		check("evade ends once it opened 300 on the target (" + ticks + " ticks, opened " + m.lastOpen() + ")", m.lastOpen() >= 300 && m.lastOpen() <= 305 && ticks < 70);
		check("after the evade: back to closing in", m.step(t, r, true, 0, 0, 0, r, 0, 800, 90) == F && m.evades() == 1);
		// cooldown: still inbound, no new evade for EVADE_COOLDOWN
		boolean early = false;
		long end = t;
		for (; t < end + CampaignFighterPress.EVADE_COOLDOWN - 1; t++) if (m.step(t, 1000, true, 0, 0, 0, 1000, 0, 800, 0) == CampaignFighterPress.ACT_EVADE) early = true;
		check("no second evade inside the cooldown", !early);
		// max duration: range steady, inbound steady
		t += 5;
		int dur = 0;
		while (m.step(t, 1000, true, 0, 0, 0, 1000, 0, 800, 0) == CampaignFighterPress.ACT_EVADE && dur < 400) { t++; dur++; }
		check("evade time cap " + CampaignFighterPress.EVADE_MAX_TICKS + " (" + dur + ")", dur == CampaignFighterPress.EVADE_MAX_TICKS);
		// warning clears: ends after EVADE_MIN_TICKS
		t += CampaignFighterPress.EVADE_COOLDOWN + 1;
		int c = 0;
		boolean in = true;
		while (m.step(t, 1000, in, 0, 0, 0, 1000, 0, 800, 0) == CampaignFighterPress.ACT_EVADE && c < 400) { t++; c++; if (c > 5) in = false; }
		check("warning gone: evade ends after the minimum (" + c + ")", c == CampaignFighterPress.EVADE_MIN_TICKS);
		check("three evades used", m.evades() == 3);
		t += CampaignFighterPress.EVADE_COOLDOWN + 1;
		boolean more = false;
		for (int i = 0; i < 400; i++) if (m.step(t + i, 1000, true, 0, 0, 0, 1000, 0, 800, 0) == CampaignFighterPress.ACT_EVADE) more = true;
		check("evade cap: no fourth evade, keeps pressing", !more);
		m.target(9);
		check("a new target gets its evades back", m.step(t + 500, 1000, true, 0, 0, 0, 1000, 0, 800, 0) == CampaignFighterPress.ACT_EVADE);
		System.out.println("UNIT_FAILS " + fails);
	}
}
