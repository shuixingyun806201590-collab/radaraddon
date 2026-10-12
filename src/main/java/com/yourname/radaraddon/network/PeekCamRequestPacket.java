package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：让目标客户端切第三人称背后截一帧。顶层类。 */
public final class PeekCamRequestPacket {

	public final int token;

	public PeekCamRequestPacket(int token) {
		this.token = token;
	}

	public static void encode(PeekCamRequestPacket pkt, FriendlyByteBuf buf) {
		buf.writeVarInt(pkt.token);
	}

	public static PeekCamRequestPacket decode(FriendlyByteBuf buf) {
		return new PeekCamRequestPacket(buf.readVarInt());
	}

	public static void handle(PeekCamRequestPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("peekCam", PeekCamRequestPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
