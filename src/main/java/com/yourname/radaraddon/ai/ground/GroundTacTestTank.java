package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;

/** GV-11 测试坦克（{@link GroundTacTest}）一辆的状态：造车单、船号、队伍（0 = 只打玩家；1 红 / 2 蓝 互打）、出生点、战术单位。顶层数据类。 */
public final class GroundTacTestTank {
	public GroundTankBuild build;
	public long shipId;
	public int team;
	/** GV-15: an IFV (heavy RCWS, {@code ifv} blueprint) instead of a T-72. */
	public boolean ifv;
	/** GV-10: the wheeled 6x6 IFV ({@code ifv_wheeled} blueprint, CT-1 medium tires) driven as a car. */
	public boolean wheeled;
	public double homeX, homeZ;
	public long requestedAt, doneAt = -1;
	public GroundTacUnit unit;
	public int slot = -1;
	public int missing;
	public double x, y, z;
	public String why = "造车中";
	/** GV-12: its ship id went to a newer hull (TAOV pool reuse): removed at the start of the next tick. */
	public boolean dead;
	/** Last mode logged. */
	public com.yourname.radaraddon.ai.ground.tac.GroundMode lastMode;
	/** Shots counted at the last check, and since when the current target has been held without one (-1 = not quiet). */
	public int lastShots;
	/** GV-14: when each candidate (player / enemy tank) was first reported to this tank (test intel: "enemy over there", once). */
	public final java.util.HashMap<Long, Long> reported = new java.util.HashMap<>();
	public long quietSince = -1;
	/** GV-16: where the tank stood when the quiet period began (the log line says how far it moved since). */
	public double quietX, quietZ;
	/** GV-16: since when / where the nav pilot has been following a route without the hull getting anywhere (−1 = moving or not routed). */
	public long stillSince = -1;
	/** GV-16: the nav failure last logged ("" = none now). */
	public String lastNavFail = "";
	/** GV-16: the "slow" window — since when / where, the summed asked speed (m/s) and its ticks. */
	public long slowSince = -1;
	public double slowX, slowZ, slowAsk;
	public int slowTicks;
	public double stillX, stillZ;
}
