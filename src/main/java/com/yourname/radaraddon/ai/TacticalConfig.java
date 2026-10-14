package com.yourname.radaraddon.ai;

/** 战术阈值。正确性与调参都改这里。 */
public final class TacticalConfig {
	public static final int HOLD_TICKS = 100;
	public static final double DISENGAGE_ENTER_DAMAGE = 0.55;
	public static final double DISENGAGE_EXIT_DAMAGE = 0.35;
	public static final int DISENGAGE_ENTER_AMMO = 0;
	public static final int DISENGAGE_EXIT_AMMO = 1;
	public static final double ENTER_RECENT = 0.12;
	public static final double EXIT_RECENT = 0.04;
	public static final double REGROUP_ENTER_DAMAGE = 0.25;
	public static final double REGROUP_EXIT_DAMAGE = 0.10;
	public static final long BUDGET_NANOS = 500_000L;
	public static final int SLOW_EVERY = 4;
	public static final long RESERVE_TICKS = 200L;
	public static final int SMALL_CAP = 2;
	public static final int LARGE_CAP = 4;
	public static final double LARGE_SPAN = 48.0;
	public static final double CONTACT_RANGE = 8000.0;

	private TacticalConfig() {
	}
}
