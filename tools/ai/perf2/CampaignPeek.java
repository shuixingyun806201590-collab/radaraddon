package com.yourname.radaraddon.campaign;

/** Test-only window on the package-private PERF2 classes (copied next to them by test_perf2_terrain_spawn.py, never shipped). */
public final class CampaignPeek {
	private CampaignPeek() {
	}

	public static final class Memo {
		final CampaignHeightMemo m;
		public Memo(int limit) { m = new CampaignHeightMemo(limit); }
		public int get(long key) { return m.get(key); }
		public void put(long key, int v) { m.put(key, v); }
		public long hits() { return m.hits; }
		public long misses() { return m.misses; }
		public long turnovers() { return m.turnovers; }
		public int size() { return m.size(); }
		public static int absent() { return CampaignHeightMemo.ABSENT; }
	}

	public static final class Pace {
		final CampaignSpawnPace p = new CampaignSpawnPace();
		public int admit(long clock, String bp, boolean ship, boolean mate, boolean fresh) { return p.admit(clock, bp, ship, mate, fresh); }
		public int spawned(long clock, String bp, long ns) { return p.spawned(clock, bp, ns); }
		public long coolUntil() { return p.coolUntil(); }
		public static int ok() { return CampaignSpawnPace.OK; }
		public static int cooldown() { return CampaignSpawnPace.COOLDOWN; }
		public static long heavyNs() { return CampaignSpawnPace.HEAVY_NS; }
		public static long tickSpawnNs() { return CampaignSpawnPace.TICK_SPAWN_NS; }
		public static int starve() { return CampaignSpawnPace.STARVE_TICKS; }
	}
}
