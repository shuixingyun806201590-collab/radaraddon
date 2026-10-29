package com.yourname.radaraddon.ai.ship;

/** What the ship AI is doing this tick (SH-1, ShipPlanner); the label is what /radar_ai ship and the log show. Top-level enum. */
public enum ShipMode {
	PATROL("巡航"),
	CLOSE("逼近"),
	BROADSIDE("侧舷对敌"),
	OPEN("拉开距离"),
	RETREAT("撤退"),
	FORM("编队跟随"),
	/** SH-3 orders of a player-placed core: sailing to the set point, holding position. */
	GOTO("前往坐标"),
	HOLD("停泊");

	public final String label;

	ShipMode(String label) {
		this.label = label;
	}
}
