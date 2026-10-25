package com.yourname.radaraddon.ai.tac;

/**
 * What the attack-helicopter AI is doing this tick (HeliPlanner, HA-1). TRANSIT / HOVER / RUN / BREAK / POPUP / MASK are also the attack
 * phase it keeps between ticks (HeliMemory.phase; PATROL there = no attack going). The label is what /radar_ai heli and the viewer show.
 */
public enum HeliMode {
	PATROL("巡逻"),
	TRANSIT("接敌"),
	HOVER("悬停压制"),
	RUN("俯冲通场"),
	BREAK("侧转脱离"),
	POPUP("跃升发射"),
	MASK("下降侧滑"),
	AIR("对空"),
	SEPARATE("避撞"),
	EVADE("规避导弹"),
	FLOOR("拉起");

	public final String label;

	HeliMode(String label) {
		this.label = label;
	}
}
