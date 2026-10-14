package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsAssetTransfer;

/** Server-side transfer sessions. Cleared when the server stops. */
public final class DsAssetTransfers {
	private static final DsAssetTransfer LIVE = new DsAssetTransfer();

	private DsAssetTransfers() {
	}

	public static DsAssetTransfer live() {
		return LIVE;
	}

	public static void clear() {
		LIVE.clear();
	}
}
