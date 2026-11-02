package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;

/** GV-11 测试坦克（{@link GroundTacTest}）一辆的状态：造车单、船号、队伍（0 = 只打玩家；1 红 / 2 蓝 互打）、出生点、战术单位。顶层数据类。 */
public final class GroundTacTestTank {
	public GroundTankBuild build;
	public long shipId;
	public int team;
	public double homeX, homeZ;
	public long requestedAt, doneAt = -1;
	public GroundTacUnit unit;
	public int slot = -1;
	public int missing;
	public double x, y, z;
	public String why = "造车中";
}
