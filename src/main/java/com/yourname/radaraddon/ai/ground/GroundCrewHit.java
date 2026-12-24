package com.yourname.radaraddon.ai.ground;

/** GV-11：一条船最近一次挨打（{@link GroundCrewHits} 记录）：游戏刻、来袭方向参考点（攻击船 / 玩家的世界坐标；{@code known=false} 时不知道从哪来）。顶层数据类。 */
public final class GroundCrewHit {
	public long tick = Long.MIN_VALUE;
	public double fromX, fromZ;
	public boolean known;
    public static final int FOCUS_TICKS = 30 * 20;
    private long vehicleTick = Long.MIN_VALUE, vehicle;

    public void hitBy(long attacker, long now) {
        if (attacker <= 0 || now < vehicleTick) return;
        vehicleTick = now;
        vehicle = attacker;
    }

    public long attacker(long now) {
        return vehicle > 0 && now >= vehicleTick && now - vehicleTick < FOCUS_TICKS ? vehicle : 0;
    }

    public int remaining(long now) {
        return attacker(now) == 0 ? 0 : (int) (FOCUS_TICKS - (now - vehicleTick));
    }
}
