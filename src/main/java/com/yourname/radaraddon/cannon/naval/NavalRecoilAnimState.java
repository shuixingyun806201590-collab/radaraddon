package com.yourname.radaraddon.cannon.naval;

import net.minecraft.world.entity.Entity;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端：哪门炮（炮座 contraption 实体 id）在哪个游戏 tick 开的火。只由 {@code NavalGunFxClient} 写、
 * CBC 炮实体渲染 mixin 经 {@link NavalCbcBridge#barrelRecoil} 读；服务端永远为空。顶层类，无客户端类型引用。
 */
public final class NavalRecoilAnimState {

	private static final Map<Integer, Long> FIRED = new ConcurrentHashMap<>();

	private NavalRecoilAnimState() {}

	public static void fired(int entityId, long gameTime) {
		if (entityId <= 0) {
			return;
		}
		FIRED.put(entityId, gameTime);
		if (FIRED.size() > 256) {
			Iterator<Map.Entry<Integer, Long>> it = FIRED.entrySet().iterator();
			while (it.hasNext()) {
				if (gameTime - it.next().getValue() > NavalRecoilAnim.TOTAL_TICKS + 20) {
					it.remove();
				}
			}
		}
	}

	public static double offset(Entity entity, float partialTicks) {
		if (entity == null || FIRED.isEmpty()) {
			return 0.0;
		}
		Long start = FIRED.get(entity.getId());
		if (start == null) {
			return 0.0;
		}
		double t = entity.level().getGameTime() - start + partialTicks;
		if (t >= NavalRecoilAnim.TOTAL_TICKS || t < -2.0) {
			FIRED.remove(entity.getId());
			return 0.0;
		}
		return NavalRecoilAnim.barrelOffset(t);
	}

	public static void clear() {
		FIRED.clear();
	}
}
