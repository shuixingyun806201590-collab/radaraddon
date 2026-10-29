package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * GV-4 游戏侧视线（PL-007 不变量 3：只读已加载区块，不发票）：{@link #ground} = MOTION_BLOCKING 高度图顶（墙 / 树在内，经 {@code getChunkNow}，
 * 未加载 NaN）；{@link #rayClear} = 沿线每 4 格的区块都已加载（否则当挡住，不让 VS 的 clip 去加载区块）再做 COLLIDER / 无流体 clip。
 * 一世界一份；{@link #of} 对 FakeLevel 返回 null。主线程。顶层类。
 */
public final class GroundTacSight implements GroundSight {
	static final double PATH_STEP = 4.0;
	private final ServerLevel level;
	/** Report: rays this world ran. */
	public long rays;

	private GroundTacSight(ServerLevel level) {
		this.level = level;
	}

	public static GroundTacSight of(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		return new GroundTacSight(level);
	}

	@Override
	public double ground(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		LevelChunk c = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
		if (c == null) return Double.NaN;
		int top = c.getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15);
		return top < level.getMinBuildHeight() ? Double.NaN : top + 1.0;
	}

	@Override
	public boolean rayClear(double ax, double ay, double az, double bx, double by, double bz) {
		double dx = bx - ax, dz = bz - az, len = Math.sqrt(dx * dx + dz * dz);
		int steps = Math.max(1, (int) Math.ceil(len / PATH_STEP));
		long last = Long.MIN_VALUE;
		for (int i = 0; i <= steps; i++) {
			double f = (double) i / steps;
			int cx = (int) Math.floor(ax + dx * f) >> 4, cz = (int) Math.floor(az + dz * f) >> 4;
			long key = ((long) cx << 32) ^ (cz & 0xffffffffL);
			if (key == last) continue;
			last = key;
			if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
		}
		rays++;
		return level.clip(new ClipContext(new Vec3(ax, ay, az), new Vec3(bx, by, bz), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null))
				.getType() == HitResult.Type.MISS;
	}
}
