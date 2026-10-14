package com.yourname.radaraddon.deadlystrike.learn;

/** B0 capability table taken from the current call chain. */
public final class DsLearnCatalog {

	public static final DsLearnRow FIGHTER = new DsLearnRow(
			DsLearnVehicle.FIGHTER,
			"FighterAirPilot.tick",
			"AiNoseGun.fireCounted",
			"autocannon entity tick",
			true,
			"pilot aim");
	public static final DsLearnRow BOMBER = new DsLearnRow(
			DsLearnVehicle.BOMBER,
			"FighterAirPilot.tick/BomberRaidOps.steer",
			"AiTailGun.tick",
			"BomberRaidOps.wasHit",
			false,
			"raid inbound");
	public static final DsLearnRow HELICOPTER = new DsLearnRow(
			DsLearnVehicle.HELICOPTER,
			"FighterAirPilot.tick",
			"AiHeliGun/AiHeliAgm",
			"gun or AGM entity",
			false,
			"DsHeliAirframe");
	public static final DsLearnRow MISSILE_SHIP = new DsLearnRow(
			DsLearnVehicle.MISSILE_SHIP,
			"AiMissileShip.tickLevel",
			"GroundmissiletansheEntity",
			"GroundMissileexplodeProcedure.execute",
			true,
			"AiMissileTargeting.pickBvrShip");
	public static final DsLearnRow SURFACE = new DsLearnRow(
			DsLearnVehicle.SURFACE,
			"DsShipBrain.tickLevel",
			"DsFireGate.fireSlot",
			"OrdinanceLaunch or rack return",
			true,
			"DsPolicyStore.program");

	private static final DsLearnRow[] ALL = {FIGHTER, BOMBER, HELICOPTER, MISSILE_SHIP, SURFACE};

	private DsLearnCatalog() {}

	public static DsLearnRow[] all() {
		return ALL.clone();
	}

	public static DsLearnRow get(DsLearnVehicle vehicle) {
		for (DsLearnRow row : ALL) {
			if (row.vehicle == vehicle) {
				return row;
			}
		}
		return null;
	}
}
