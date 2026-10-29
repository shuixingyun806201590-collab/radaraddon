package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * TR-3 液气悬挂按键（服务端）：玩家按住的通道键按船记一份（{@code TrackHydroPacket}），每格履带每 tick 来读
 * （{@link TrackBlockEntity}：按本格对各通道的响应升 / 降）。几 tick 没再收到就当松开（掉线 / 切窗口不会一直升）。顶层类。
 * <p>
 * 掩码：通道 c（0..3）的"升"键 = 位 2c，"降"键 = 位 2c+1。复位按一下记一个时间戳，各格看到更新的时间戳就把升高目标归零。
 */
public final class TrackHydroControl {
	public static final int CHANNELS = 4;
	/** 收不到按键包多少 tick 后算松开（客户端按住时每 2 tick 发一次）。 */
	private static final long HOLD_TICKS = 6;
	/** 玩家离船外框多远内算"在这辆车上"（站在车顶 / 履带旁）。 */
	private static final double NEAR = 1.5;
	/** {船 id → {掩码, 收到时 gameTime, 复位 gameTime}}。 */
	private static final Map<Long, long[]> HOLD = new ConcurrentHashMap<>();

	private TrackHydroControl() {}

	public static void post(long shipId, int mask, boolean reset, long gameTime) {
		if (shipId <= 0) return;
		long[] h = HOLD.computeIfAbsent(shipId, k -> new long[]{0, Long.MIN_VALUE, Long.MIN_VALUE});
		h[0] = mask & 0xff;
		h[1] = gameTime;
		if (reset) h[2] = gameTime;
	}

	/** 这艘船现在按着的掩码（过期 = 0）。 */
	public static int mask(long shipId, long gameTime) {
		long[] h = HOLD.get(shipId);
		return h == null || gameTime - h[1] > HOLD_TICKS || gameTime < h[1] ? 0 : (int) h[0];
	}

	/** 这艘船最近一次按复位的 gameTime（没按过 = Long.MIN_VALUE）。 */
	public static long resetStamp(long shipId) {
		long[] h = HOLD.get(shipId);
		return h == null ? Long.MIN_VALUE : h[2];
	}

	/** 通道 c 的方向：升 +1 / 降 −1 / 都没按或都按 0。 */
	public static int direction(int mask, int channel) {
		boolean up = (mask >> (2 * channel) & 1) != 0, down = (mask >> (2 * channel + 1) & 1) != 0;
		return up == down ? 0 : up ? 1 : -1;
	}

	/**
	 * 玩家在操控哪辆车：坐在船上的座椅（乘坐实体在船坞里）→ 那艘船；否则站在 / 挨着哪艘船的世界外框（外扩 1.5 格）里，
	 * 取最小的一艘（大船甲板上停着小车时选小车）。没有 → 0。
	 */
	public static long shipOf(@Nullable ServerPlayer player) {
		if (player == null) return 0;
		Entity v = player.getVehicle();
		if (v != null) {
			long id = VsPhysics.shipId(VsPhysics.shipAt(player.level(), v.blockPosition()));
			if (id > 0) return id;
		}
		long best = 0;
		double bestVol = Double.POSITIVE_INFINITY;
		for (Object ship : VsPhysics.allShips(player.level())) {
			AABB b = VsPhysics.worldBounds(ship);
			if (b == null || !b.inflate(NEAR).contains(player.position())) continue;
			double vol = b.getXsize() * b.getYsize() * b.getZsize();
			if (vol < bestVol) {
				bestVol = vol;
				best = VsPhysics.shipId(ship);
			}
		}
		return best;
	}
}
