package com.yourname.radaraddon.deadlystrike.v2;

/** Shared budgets for packages and transfers. Tests use these fields, not a copied number. */
public final class DsAssetLimits {
	public static final int MAX_CHUNK = 16 * 1024;
	public static final int MAX_CHUNKS = 512;
	public static final int MAX_BYTES = 8 * 1024 * 1024;
	public static final int MAX_SESSIONS = 4;
	public static final int MAX_ZIP_ENTRIES = 8;
	public static final int MAX_NAME = 64;

	private DsAssetLimits() {
	}
}
