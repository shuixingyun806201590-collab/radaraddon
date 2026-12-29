package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.console.ConsoleSeatEntity;
import com.yourname.radaraddon.crew.CrewSeatAssign;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelGunner;
import java.lang.ref.WeakReference;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** 两端相同的座椅白名单。站在甲板上、手持雷达或坐在转台结构上都不能取得滑行控制。 */
public final class TaxiSeat {
	// 每船仅保留本次按键的操作者。附件卸载或暂停更新时不强引用玩家与世界。
	private final WeakReference<Player> driver;
	private final int seatId;

	public TaxiSeat(Player player) {
		driver = new WeakReference<>(player);
		seatId = player.getVehicle().getId();
	}

	public boolean owns(Player player) {
		return driver.get() == player;
	}

	public boolean occupied() {
		Player player = driver.get();
		return allowed(player) && player.getVehicle().getId() == seatId;
	}

	public static boolean allowed(Player player) {
		if (player == null || player.isRemoved() || !player.isAlive() || player.isSpectator() || !player.isPassenger()) return false;
		Entity seat = player.getVehicle();
		if (seat == null || !seat.isAlive() || OrdinanceTelGunner.seated(player)) return false;
		if (seat instanceof CrewSeatEntity crew) {
			var cell = crew.seatCell();
			return cell != null && player.level().hasChunkAt(cell) && crew.seatRole() == CrewSeatAssign.ROLE_DRIVER;
		}
		return standardSeat(seat.getClass());
	}

	// 车组席位另查驾驶角色，结构座、炮座与其他坐骑一律不在此列。
	static boolean standardSeat(Class<?> type) {
		return SeatEntity.class.isAssignableFrom(type) || Seat2Entity.class.isAssignableFrom(type)
				|| ConsoleSeatEntity.class.isAssignableFrom(type);
	}
}
