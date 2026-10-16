package com.yourname.radaraddon.ai;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * {@link AiRadarEvade} 每艘 AI 船的内存状态。顶层类；只在内存，不存档（丢了靠首见复开兜底）。
 */
public final class AiRadarEvadeState {
	public AiRadarEvadePhase phase = AiRadarEvadePhase.OPEN;
	/** SILENT 到期拍（绝对 game time）。 */
	public long until;
	/** 进入 REOPEN_PENDING 的拍。 */
	public long pendingSince;
	/** 已躲次数（每次 OPEN→SILENT 记一次）。 */
	public int evades;
	/** 进入 SILENT 时开着或在预热中、被本类关掉的雷达位置（船坞坐标）。复开只开这些。 */
	public final List<BlockPos> silenced = new ArrayList<>();
	/** 最近一次让本船静默/延长的弹。 */
	public UUID armUuid;
	/** 首见复开（含丢失位置后的补扫）还没做完。 */
	public boolean sweepPending = true;
	/** 补扫最晚做到哪一拍（冷却中的雷达等它冷却完）。 */
	public long sweepUntil = Long.MIN_VALUE;
	/** 下次补扫不早于这一拍。 */
	public long nextSweep = Long.MIN_VALUE;
	/** 首见/补扫累计打开的雷达数（测试与排错用）。 */
	public int sweepOpened;
	public long lastLogTick = Long.MIN_VALUE;
	/** 最近一条事件（不受日志限频影响，测试与排错用）。 */
	public String lastNote = "";
	public int notes;
}
