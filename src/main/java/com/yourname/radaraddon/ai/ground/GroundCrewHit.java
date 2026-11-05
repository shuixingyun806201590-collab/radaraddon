package com.yourname.radaraddon.ai.ground;

/** GV-11：一条船最近一次挨打（{@link GroundCrewHits} 记录）：游戏刻、来袭方向参考点（攻击船 / 玩家的世界坐标；{@code known=false} 时不知道从哪来）。顶层数据类。 */
public final class GroundCrewHit {
	public long tick = Long.MIN_VALUE;
	public double fromX, fromZ;
	public boolean known;
}
