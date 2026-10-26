package com.yourname.radaraddon.munitions.big_cannon;

/**
 * 巨炮终端 trace 开关：JVM 参数 {@code -Dradaraddon.navalWarheadTrace=true} 时每发打一行提交记录。
 * 坑体积（破坏格数）由破坏任务结束时的 {@code TaggedBlastTrace} 行给出，常开。
 */
public final class NavalWarheadTraceLog {

	private static final boolean ENABLED = Boolean.getBoolean("radaraddon.navalWarheadTrace");

	private NavalWarheadTraceLog() {}

	public static boolean enabled() {
		return ENABLED;
	}
}
