package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.testflight.craft.RotorLaw;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/**
 * AI 直升机旋翼：没有 Create 轴也转桨、给油门，客户端才能播动画和循环音。
 * 顶层类。
 */
public final class AiHeliRotor {

	private AiHeliRotor() {
	}

	/** Old rotor maximum over the current one: AI throttle stays at the same newtons it gave before the 11-05 thrust raise. */
	static final float LEGACY_SCALE = (float) (1.25 / HeliRotorBlockEntity.THRUST_VS_JET);

	public static int keep(ServerLevel sl, Object ship, long myId) {
		if (sl == null || ship == null || myId == 0L) {
			return 0;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return 0;
		}
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) {
			return 0;
		}
		ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
		if (yardLevel == null) {
			yardLevel = sl;
		}
		int[] n = {0};
		ExistingBlockEntities.forEachBox(yardLevel,
				(int) Math.floor(yard.minX), (int) Math.floor(yard.minY), (int) Math.floor(yard.minZ),
				(int) Math.ceil(yard.maxX), (int) Math.ceil(yard.maxY), (int) Math.ceil(yard.maxZ),
				be -> {
					if (!(be instanceof HeliRotorBlockEntity rotor)) {
						return;
					}
					rotor.setWingmanSpin(1.0f);
					// Keep the dedicated AI controller's absolute idle force unchanged.
					double scale = rotor.kind().isTail() ? LEGACY_SCALE : LEGACY_SCALE / RotorLaw.MAIN_LIFT_SCALE;
					if (rotor.getThrottle() < 0.25 * scale) {
						rotor.setTargetThrottlePct((int) Math.round(60 * scale));
					}
					n[0]++;
				});
		return n[0];
	}
}
