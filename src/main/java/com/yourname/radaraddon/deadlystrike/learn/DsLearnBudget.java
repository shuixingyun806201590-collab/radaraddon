package com.yourname.radaraddon.deadlystrike.learn;

/** Initial budgets. The 2ms figure is a target, not a measured server guarantee. */
public final class DsLearnBudget {

	public static final int MAX_VEHICLES = 64;
	public static final int MAX_TRACKS = 8;
	public static final int MAX_EPISODE_ROWS = 32;
    public static final int MAX_EPISODE_SHOTS = 128;
    public static final int MAX_RETAINED_EPISODES = 128;
    public static final int MAX_SHOTS_PER_RECEIPT = 8;
    public static final int MAX_STEP_TICKS = 200;
	public static final int MAIN_THREAD_P95_US = 2000;

	private DsLearnBudget() {}

	public static int admit(int asked, int cap) {
		if (asked < 0 || cap < 0) {
			return 0;
		}
		return Math.min(asked, cap);
	}
}
