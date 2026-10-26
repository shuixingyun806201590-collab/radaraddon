package com.yourname.radaraddon.vehicle.wheel;

/**
 * 支柱加长的液压伸缩（纯 Java，顶层类）：服务端、客户端动画与离线仿真共用同一规则。
 * <ul>
 *   <li>放下锁定（gear = 1）且要放下时才伸到玩家设的格数；停在地上按 {@link WheelTuning#STRUT_EXT_SPEED} 慢慢顶起/放低。</li>
 *   <li>要收起时先按 {@link WheelTuning#STRUT_STOW_SPEED} 缩回 0（空中无载），缩完才允许开门折叠（{@link #holdDown}）——
 *       收起后整套只占本格 + 相邻一格，与加长多少无关。</li>
 * </ul>
 * {@code art/landing_gear/geometry.py} 的 {@code ext_step} 与演示页同式。
 */
public final class StrutExtender {
	private double now;

	public StrutExtender() {}

	public double now() { return now; }

	public void set(double v) {
		now = Double.isFinite(v) ? WheelTuning.clamp(v, 0.0, WheelTuning.STRUT_EXT_MAX) : 0.0;
	}

	/** @param target 玩家设的加长（m）；@param gear 当前放下程度。@return 本步是否在动 */
	public boolean step(double dt, double target, boolean wantDown, double gear) {
		double goal = wantDown && gear >= 1.0 ? WheelTuning.clamp(target, 0.0, WheelTuning.STRUT_EXT_MAX) : 0.0;
		if (now == goal) return false;
		double d = (wantDown ? WheelTuning.STRUT_EXT_SPEED : WheelTuning.STRUT_STOW_SPEED) * dt;
		now = goal > now ? Math.min(goal, now + d) : Math.max(goal, now - d);
		return true;
	}

	/** 交给收放时序的"放下"指令：加长段没缩完之前不许折叠。 */
	public boolean holdDown(boolean wantDown) {
		return wantDown || now > 0.0;
	}
}
