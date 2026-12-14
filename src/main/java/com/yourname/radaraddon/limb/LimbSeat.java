package com.yourname.radaraddon.limb;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.yourname.radaraddon.crew.CrewDrive;
import com.yourname.radaraddon.crew.CrewSeatAssign;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Resolve controls from the actual mount, never a client-supplied position. */
public final class LimbSeat {
	private LimbSeat() {}

	@Nullable
	public static BlockPos cell(@Nullable Player p) {
		if (p == null || !p.isAlive() || p.isSpectator()) return null;
		if (p.getVehicle() instanceof SeatEntity seat) return seat.blockPosition();
		if (p.getVehicle() instanceof CrewSeatEntity seat && (seat.seatRole() == CrewSeatAssign.ROLE_DRIVER || seat.seatRole() == CrewSeatAssign.ROLE_COMMANDER))
			return seat.seatCell();
		return null;
	}

	@Nullable
	static BlockPos authorized(ServerPlayer p) {
		BlockPos at = cell(p);
		if (at == null || !(p.getVehicle() instanceof CrewSeatEntity)) return at;
		Object ship = VsPhysics.shipAt(p.serverLevel(), at);
		if (ship == null || CrewDrive.backend().aiCore(p.serverLevel(), ship)) return null;
		return at;
	}
}
