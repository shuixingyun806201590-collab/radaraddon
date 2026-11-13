package com.yourname.radaraddon.vehicle.wheel;

import javax.annotation.Nullable;

/** GT-1 识别结果（顶层类）：{@link #layout} 为 null 时 {@link #reason} 说明为什么不成形（{@link GiantScan} 的 OK / NO_IDLER / ……）。 */
public final class GiantScanResult {
	@Nullable
	public final GiantLayout layout;
	public final int reason;

	GiantScanResult(@Nullable GiantLayout layout, int reason) {
		this.layout = layout;
		this.reason = reason;
	}
}
