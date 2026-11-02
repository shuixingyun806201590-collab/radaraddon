package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.eo.OpticalChannel;
import com.yourname.radaraddon.eo.OpticalObscurants;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * GV-11 游戏侧：地面 AI 的视线挡在模组的光学烟场上（{@link OpticalObscurants}：每朵烟云实体的光学体，光电 / 导引头也用它），可见光波段
 * 透射率低于 {@link #BLOCK} 视为看不见——坦克自己的烟雾弹、玩家的烟、别的 AI 的烟一样挡；先查烟（几次球体求交）再走 {@code base} 的方块射线。
 * {@link #terrainOnly()} = {@code base}（脱离接触找地形掩蔽）。主线程。顶层类。
 */
public final class GroundOpticalSight implements GroundSight {
	/** Same threshold as the bench's GroundSmokeField.block. */
	static final double BLOCK = 0.1;
	public final GroundSight base;
	private final ServerLevel level;

	public GroundOpticalSight(ServerLevel level, GroundSight base) {
		this.level = level;
		this.base = base;
	}

	@Override
	public double ground(double x, double z) {
		return base.ground(x, z);
	}

	@Override
	public boolean rayClear(double ax, double ay, double az, double bx, double by, double bz) {
		if (screened(ax, ay, az, bx, by, bz)) return false;
		return base.rayClear(ax, ay, az, bx, by, bz);
	}

	@Override
	public boolean screened(double ax, double ay, double az, double bx, double by, double bz) {
		return OpticalObscurants.transmission(level, new Vec3(ax, ay, az), new Vec3(bx, by, bz), OpticalChannel.TV) < BLOCK;
	}

	@Override
	public GroundSight terrainOnly() {
		return base;
	}
}
