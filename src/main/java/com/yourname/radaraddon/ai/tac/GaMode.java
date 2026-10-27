package com.yourname.radaraddon.ai.tac;

/**
 * What the ground-attack AI is doing this tick (GaPlanner, GA-1). APPROACH / DIVE / EGRESS / ORBIT are also the attack phase it keeps
 * between ticks (GaMemory.phase; PATROL there = no pass going). The label is what /radar_ai strike and the viewer show.
 */
public enum GaMode {
	PATROL("巡逻"),
	APPROACH("进场"),
	DIVE("俯冲攻击"),
	EGRESS("飞越脱离"),
	ORBIT("盘旋找角度"),
	SEPARATE("避撞"),
	DEFEND_MISSILE("规避导弹"),
	FLOOR("拉起"),
	/** JDAM loadout (GA-5): the toss pull-up, and the U-turn away after the release. */
	LOFT("抛投拉起"),
	UTURN("U 形转弯"),
	/** Nuke loadout (GA-7): the over-the-shoulder loop over the target, the bomb let go past the vertical. */
	TOSS("过肩抛投"),
	/** Formation (GF-1, GaFlight): a wingman holding its slot on the lead (or flying back to it). */
	FORM("编队跟随");

	public final String label;

	GaMode(String label) {
		this.label = label;
	}
}
