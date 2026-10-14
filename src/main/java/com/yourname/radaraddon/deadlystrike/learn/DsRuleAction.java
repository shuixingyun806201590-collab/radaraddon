package com.yourname.radaraddon.deadlystrike.learn;

/** One tactical choice from the rule baseline. Top-level so later tick code does not load an inner class. */
public enum DsRuleAction {
	CONTINUE,
	HOLD_FIRE,
	GUN,
	BREAK_OFF,
	REFORM,
	SWITCH_TARGET
}
