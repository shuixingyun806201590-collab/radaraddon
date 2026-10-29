package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vehicle.wheel.TrackHydroControl;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * TR-3 液气悬挂按键（C2S，{@link TrackNetwork} 编号 1）：按住的通道键掩码（通道 c 升 = 位 2c、降 = 位 2c+1）+ 本次按了复位。
 * 服务端记到玩家所在那辆车（{@link TrackHydroControl#shipOf}）；客户端按住时每 2 tick 发一次，松开发一次 0。
 */
public final class TrackHydroPacket {
	public final int mask;
	public final boolean reset;

	public TrackHydroPacket(int mask, boolean reset) {
		this.mask = mask & 0xff;
		this.reset = reset;
	}

	public static void encode(TrackHydroPacket p, FriendlyByteBuf buf) {
		buf.writeByte(p.mask);
		buf.writeBoolean(p.reset);
	}

	public static TrackHydroPacket decode(FriendlyByteBuf buf) {
		return new TrackHydroPacket(buf.readUnsignedByte(), buf.readBoolean());
	}

	public static void handle(TrackHydroPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null) return;
			long ship = TrackHydroControl.shipOf(sender);
			if (ship > 0) TrackHydroControl.post(ship, pkt.mask, pkt.reset, sender.serverLevel().getGameTime());
		});
		ctx.get().setPacketHandled(true);
	}
}
