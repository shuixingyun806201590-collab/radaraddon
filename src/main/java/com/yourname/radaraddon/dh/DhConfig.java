package com.yourname.radaraddon.dh;

import net.minecraftforge.common.ForgeConfigSpec;

/** PL-024 A: how this mod looks after Distant Horizons on a dedicated server (config/radaraddon-dh.toml). Does nothing where DH is not installed. */
public final class DhConfig {
	public static final String FILE = "radaraddon-dh.toml";
	public static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue MANAGE, PREGEN;
	private static final ForgeConfigSpec.IntValue PLAYER_KB, GLOBAL_KB, REQUESTS, DISTANCE, BUSY_MS, EASY_MS, IDLE_MS, RADIUS, DISK_MB;
	private static final ForgeConfigSpec.BooleanValue POI;
	private static final ForgeConfigSpec.IntValue POI_RADIUS, POI_CONCURRENCY, POI_MSPT;

	static {
		ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
		b.push("distantHorizons");
		MANAGE = b.comment("On a dedicated server with Distant Horizons installed: this mod sets DH's limits below when the server starts and turns DH's work down while the server's ticks are slow. DH's own config file is not written to. Off: DH is left entirely alone.").define("manage", true);
		PLAYER_KB = b.comment("Far terrain sent to one player, KB/s at the most (DH's own default is 500).").defineInRange("playerBandwidthKb", 200, 16, 100000);
		GLOBAL_KB = b.comment("Far terrain sent to all players together, KB/s at the most (DH's own default is no limit).").defineInRange("globalBandwidthKb", 1500, 64, 1000000);
		REQUESTS = b.comment("Far terrain a player may ask the server to generate, requests a second at the most (DH's own default is 20).").defineInRange("generationRequestsPerSecond", 20, 1, 1000);
		DISTANCE = b.comment("How far from a player far terrain is generated on request, in chunks (DH's own default is 4096).").defineInRange("generationDistanceChunks", 512, 32, 4096);
		BUSY_MS = b.comment("A server tick averaging more than this many milliseconds: DH's threads and requests are halved, and halved again if it stays so.").defineInRange("busyTickMs", 42, 10, 200);
		EASY_MS = b.comment("Averaging less than this for a while: they are given back, a step at a time.").defineInRange("easyTickMs", 30, 5, 200);
		PREGEN = b.comment("With nobody online and the server idle, DH is told to make its far terrain about the world's spawn, ring by ring, so that it is there before anybody flies over it. Stopped as soon as somebody joins or the ticks slow down, and taken up again later.").define("pregenerateWhenIdle", true);
		IDLE_MS = b.comment("Idle means: nobody online, and a tick averaging less than this many milliseconds.").defineInRange("idleTickMs", 25, 5, 200);
		RADIUS = b.comment("How far from the spawn that goes, in chunks (256 chunks are about 4 km).").defineInRange("pregenRadiusChunks", 256, 16, 4096);
		DISK_MB = b.comment("It stops for good once DH's database for the overworld is larger than this many megabytes.").defineInRange("pregenDiskLimitMb", 4096, 64, 1000000);
		b.pop();
		b.push("warzonePreparation");
		POI = b.comment("Prepare already-sited campaign cities and static node buildings for native DH viewers. Requires a matching real DH server level. FULL leases do not enable entity/block ticking; weapons and AI keep their existing activation rules.").define("enabled", true);
		POI_RADIUS = b.comment("Maximum accepted native viewer radius, in blocks. A whole building footprint must fit. DH's own render/network radius still determines what the viewer can see.").defineInRange("maxRadiusBlocks", 8192, 512, 16384);
		POI_CONCURRENCY = b.comment("Maximum physically outstanding vanilla FULL chunk requests across all native POI worlds. At most one new request is issued per server tick.").defineInRange("generationConcurrency", 2, 1, 4);
		POI_MSPT = b.comment("Pause new preparation and building work above this average server tick time. Existing leases, cancellation and timeouts still get serviced.").defineInRange("maxTickMs", 35, 5, 100);
		b.pop();
		SPEC = b.build();
	}

	private DhConfig() {
	}

	private static boolean on(ForgeConfigSpec.BooleanValue v, boolean or) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return or;
		}
	}

	private static int of(ForgeConfigSpec.IntValue v, int or) {
		try {
			return v.get();
		} catch (IllegalStateException e) {
			return or;
		}
	}

	public static boolean manage() {
		return on(MANAGE, true);
	}

	public static boolean pregen() {
		return on(PREGEN, true);
	}

	public static int playerKb() {
		return of(PLAYER_KB, 200);
	}

	public static int globalKb() {
		return of(GLOBAL_KB, 1500);
	}

	public static int requests() {
		return of(REQUESTS, 20);
	}

	public static int distance() {
		return of(DISTANCE, 512);
	}

	public static int busyMs() {
		return of(BUSY_MS, 42);
	}

	public static int easyMs() {
		return of(EASY_MS, 30);
	}

	public static int idleMs() {
		return of(IDLE_MS, 25);
	}

	public static int radius() {
		return of(RADIUS, 256);
	}

	public static int diskMb() {
		return of(DISK_MB, 4096);
	}

	public static boolean poi() { return on(POI, true); }
	public static int poiRadius() { return of(POI_RADIUS, 8192); }
	public static int poiConcurrency() { return of(POI_CONCURRENCY, 2); }
	public static int poiMaxMspt() { return of(POI_MSPT, 35); }
}
