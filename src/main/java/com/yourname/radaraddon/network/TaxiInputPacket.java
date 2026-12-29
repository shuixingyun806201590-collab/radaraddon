package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vehicle.wheel.TaxiInputState;
import com.yourname.radaraddon.vehicle.wheel.TaxiSeat;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** 仅四个按键位。船号、座位、承重和地速均由服务端确定。 */
public record TaxiInputPacket(int flags) {
	public static void encode(TaxiInputPacket packet, FriendlyByteBuf buf) {
		buf.writeByte(packet.flags);
	}

	public static TaxiInputPacket decode(FriendlyByteBuf buf) {
		return new TaxiInputPacket(buf.readUnsignedByte());
	}

	public static void handle(TaxiInputPacket packet, Supplier<NetworkEvent.Context> context) {
		var ctx = context.get();
		if ((packet.flags & ~TaxiInputState.MASK) == 0) ctx.enqueueWork(() -> {
			var player = ctx.getSender();
			if (!TaxiSeat.allowed(player)) return;
			var ind = VsPhysics.wheelControllerIfPresent(VsPhysics.seatedShip(player));
			if (ind != null) ind.hudTaxi(player, packet.flags, player.level().getGameTime());
		});
		ctx.setPacketHandled(true);
	}
}
