package com.yourname.radaraddon.deadlystrike;

/**
 * 默认程序：有建议目标就交战。
 */
public final class DsEngageNearestProgram implements DsProgram {

	public static final DsEngageNearestProgram INSTANCE = new DsEngageNearestProgram();

	private DsEngageNearestProgram() {
	}

	@Override
	public DsIntent tick(DsWorldView view) {
		if (view == null || view.suggestedTarget == 0L) {
			return DsIntent.hold();
		}
		return DsIntent.engage(view.suggestedTarget);
	}
}
