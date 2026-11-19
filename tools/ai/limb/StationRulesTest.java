import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbStationSettings;
import com.yourname.radaraddon.limb.LimbTentacleWheel;

/**
 * LIMB-11 offline check (card 2026-11-19-limb11-control-station.md §4 item 1): the control helmet's link (each reason in
 * its order), the station's settings clamped, the automatic grab's targets, and the helmet keys' orders (the same rules as
 * the wheel: a key never gives an order the wheel would not offer). Run: javac -d out -sourcepath src/main/java
 * StationRulesTest.java; java -cp out StationRulesTest. Exit status 1 on any failure.
 */
public final class StationRulesTest {
	static int pass, fail;

	static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL " + what);
		}
	}

	public static void main(String[] args) {
		// the link: the first failing reason, in order
		check(LimbStationRules.status(false, true, true, true, true, 1) == LimbStationRules.NO_HELMET, "no helmet on the head");
		check(LimbStationRules.status(true, false, true, true, true, 1) == LimbStationRules.UNBOUND, "a helmet no station gave out");
		check(LimbStationRules.status(true, true, false, true, true, 1) == LimbStationRules.GONE, "its station gone");
		check(LimbStationRules.status(true, true, true, false, true, 1) == LimbStationRules.STALE, "a newer helmet given out: this one stale");
		check(LimbStationRules.status(true, true, true, true, false, 1) == LimbStationRules.OFF_SHIP, "the station not on a ship");
		check(LimbStationRules.status(true, true, true, true, true, LimbStationRules.RANGE + 0.1) == LimbStationRules.FAR, "too far from it");
		check(LimbStationRules.status(true, true, true, true, true, Double.NaN) == LimbStationRules.FAR, "an unknown distance is not near");
		check(LimbStationRules.status(true, true, true, true, true, LimbStationRules.RANGE) == LimbStationRules.OK, "all good at the range's edge: linked");
		check(LimbStationRules.status(true, true, true, false, false, 999) == LimbStationRules.STALE, "stale is told before off the ship / far");
		check(LimbStationRules.KEYS.length == LimbStationRules.FAR + 1, "every status has a lang key");
		// settings clamped
		check(LimbStationRules.clampSwing(10) == LimbStationRules.SWING_MIN && LimbStationRules.clampSwing(999) == LimbStationRules.SWING_MAX
				&& LimbStationRules.clampSwing(125) == 125, "swing clamped to its range");
		check(LimbStationRules.clampAttack(0) == LimbStationRules.ATTACK_MIN && LimbStationRules.clampAttack(500) == LimbStationRules.ATTACK_MAX, "attack clamped");
		check(LimbStationRules.clampStandby(-1) == 0 && LimbStationRules.clampStandby(LimbStationRules.STANDBY_STYLES) == 0
				&& LimbStationRules.clampStandby(LimbStationRules.STANDBY_COIL) == LimbStationRules.STANDBY_COIL, "an unknown stand-by pose: the scorpion");
		check(LimbStationRules.clampAuto(0xFF) == LimbStationRules.AUTO_ALL, "unknown automatic-grab bits dropped");
		LimbStationSettings st = new LimbStationSettings(5, 900, 7, 0xF0, 0);
		check(st.swing == LimbStationRules.SWING_MIN && st.attack == LimbStationRules.ATTACK_MAX && st.standby == 0 && st.auto == 0, "settings made through the clamps");
		check(LimbStationSettings.DEFAULT.swingK() == 1.0 && LimbStationSettings.DEFAULT.attackK() == 1.0 && LimbStationSettings.DEFAULT.auto == 0,
				"no station: strikes as before, no automatic grab");
		// the automatic grab's targets
		int mobs = LimbStationRules.AUTO_MOBS, players = LimbStationRules.AUTO_PLAYERS, all = LimbStationRules.AUTO_ALL;
		check(LimbStationRules.livingTarget(mobs, false, true, false, false, false, false, false), "mobs on: a hostile mob is taken");
		check(!LimbStationRules.livingTarget(mobs, false, false, false, false, false, false, false), "mobs on: a peaceful one is not");
		check(!LimbStationRules.livingTarget(mobs, false, true, true, false, false, false, false), "a boss never");
		check(!LimbStationRules.livingTarget(all, false, true, false, true, true, true, false), "its own crew never");
		check(!LimbStationRules.livingTarget(mobs, true, false, false, false, true, true, false), "mobs only: a player is not");
		check(LimbStationRules.livingTarget(players, true, false, false, false, true, true, false), "players on, PvP, may harm: a player is taken");
		check(!LimbStationRules.livingTarget(players, true, false, false, false, false, true, false), "PvP off: no player");
		check(!LimbStationRules.livingTarget(players, true, false, false, false, true, false, false), "a team mate (may not harm): no");
		check(!LimbStationRules.livingTarget(players, true, false, false, false, true, true, true), "creative / spectator: no");
		check(!LimbStationRules.livingTarget(0, false, true, false, false, true, true, false), "automatic grab off: nothing");
		check(LimbStationRules.craftTarget(LimbStationRules.AUTO_CRAFT, false, LimbStationRules.CRAFT_SPEED), "aircraft on: a fast ship that is no friend");
		check(!LimbStationRules.craftTarget(LimbStationRules.AUTO_CRAFT, true, 30), "an IFF friend never");
		check(!LimbStationRules.craftTarget(LimbStationRules.AUTO_CRAFT, false, LimbStationRules.CRAFT_SPEED - 0.1), "a slow ship is no aircraft");
		check(!LimbStationRules.craftTarget(mobs | players, false, 30), "aircraft off: no ship");
		// the helmet keys: the wheel's orders only
		int N = LimbTentacleWheel.HOLD_NONE, M = LimbTentacleWheel.HOLD_MOB, S = LimbTentacleWheel.HOLD_SHIP;
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_GRAB, LimbTentacleWheel.AIM_MOB, N) == LimbTentacleWheel.GRAB, "grab key on a mob: grab");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_GRAB, LimbTentacleWheel.AIM_SHIP, N) == LimbTentacleWheel.LIFT_SHIP, "grab key on a ship: lift it");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_GRAB, LimbTentacleWheel.AIM_GROUND, N) == -1, "grab key on the ground: nothing");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_STRIKE, LimbTentacleWheel.AIM_SHIP, N) == LimbTentacleWheel.STING, "strike key on a ship: sting");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_STRIKE, LimbTentacleWheel.AIM_GROUND, M) == LimbTentacleWheel.SLAM, "strike key holding a mob: slam");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_STRIKE, LimbTentacleWheel.AIM_NONE, S) == LimbTentacleWheel.SLAM, "strike key holding a ship: slam");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_STRIKE, LimbTentacleWheel.AIM_GROUND, N) == -1, "strike key, nothing held, on the ground: nothing");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_ANCHOR, LimbTentacleWheel.AIM_GROUND, N) == LimbTentacleWheel.BRACE, "anchor key on the ground: brace");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_ANCHOR, LimbTentacleWheel.AIM_CEILING, N) == LimbTentacleWheel.HANG, "anchor key on a ceiling: hang");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_PLACE, LimbTentacleWheel.AIM_NONE, M) == -1, "put-here key looking at the sky: nothing");
		check(LimbTentacleWheel.keyOrder(LimbTentacleWheel.K_RETRACT, LimbTentacleWheel.AIM_NONE, N) == LimbTentacleWheel.RETRACT, "draw-back key: always");
		int bad = 0;
		for (int k = 0; k < LimbTentacleWheel.KEY_COUNT; k++) {
			for (int aim = 0; aim <= 5; aim++) {
				for (int hold = 0; hold <= 2; hold++) {
					int o = LimbTentacleWheel.keyOrder(k, aim, hold);
					bad += o >= 0 && !LimbTentacleWheel.offered(o, aim, hold) ? 1 : 0;
				}
			}
		}
		check(bad == 0, "every key, aim and hold: never an order the wheel would not offer (" + bad + ")");
		check(LimbTentacleWheel.KEY_NAMES.length == LimbTentacleWheel.KEY_COUNT, "every key has a lang key");
		System.out.println("station rules: " + pass + "/" + (pass + fail) + " checks passed");
		System.exit(fail == 0 ? 0 : 1);
	}
}
