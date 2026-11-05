package com.yourname.radaraddon.ai.ground.tac;

/** GV-4 L6: what the AI tank is doing (GroundPlanner); the label is what the debug command and the replay show. Top-level enum, never switched on. */
public enum GroundMode {
	IDLE("待机"),
	PATROL("巡逻"),
	MARCH("行军"),
	FOLLOW("编队跟随"),
	CLOSE("接敌"),
	ENGAGE("交战"),
	SCOOT("换位"),
	FLANK("包抄"),
	HOLD("原地死战"),
	SEARCH("搜索"),
	/** GV-11: track broken, the crew fixes it (smoke first when the threat sees the hull); the turret keeps fighting. */
	REPAIR("抢修履带"),
	/** GV-11: badly hurt under fire: smoke toward the threat, withdraw to terrain cover, then re-engage. */
	BREAK("脱离接触");

	public final String label;

	GroundMode(String label) {
		this.label = label;
	}
}
