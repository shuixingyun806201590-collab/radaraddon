package com.yourname.radaraddon.ai.tac;

/** What the tactical fighter AI is doing this tick (TacPlanner). The label is what /radar_ai tac and the viewer show. */
public enum TacMode {
	PATROL("巡逻"),
	INTERCEPT("拦截"),
	CRANK("偏置"),
	MERGE("接敌"),
	LEAD("提前追"),
	LAG("滞后追"),
	YOYO("高摇"),
	GUNS("机炮"),
	EXTEND("拉开"),
	SEPARATE("避撞"),
	DEFEND_MISSILE("规避导弹"),
	DEFEND_GUNS("急转摆脱"),
	FLOOR("拉起");

	public final String label;

	TacMode(String label) {
		this.label = label;
	}
}
