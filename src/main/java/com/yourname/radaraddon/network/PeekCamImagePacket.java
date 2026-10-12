package com.yourname.radaraddon.network;

import com.yourname.radaraddon.peek.PeekCamOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：第三人称 JPEG。顶层类。 */
public final class PeekCamImagePacket {

	public static final int MAX_BYTES = 96 * 1024;

	public final int token;
	public final byte[] jpeg;

	public PeekCamImagePacket(int token, byte[] jpeg) {
		this.token = token;
		this.jpeg = jpeg == null ? new byte[0] : jpeg;
	}

	public static void encode(PeekCamImagePacket pkt, FriendlyByteBuf buf) {
		buf.writeVarInt(pkt.token);
		byte[] jpeg = pkt.jpeg == null ? new byte[0] : pkt.jpeg;
		int n = Math.min(jpeg.length, MAX_BYTES);
		buf.writeVarInt(n);
		if (n > 0) buf.writeBytes(jpeg, 0, n);
	}

	public static PeekCamImagePacket decode(FriendlyByteBuf buf) {
		int token = buf.readVarInt();
		int n = buf.readVarInt();
		if (n < 0 || n > MAX_BYTES) n = 0;
		byte[] jpeg = new byte[n];
		if (n > 0) buf.readBytes(jpeg);
		return new PeekCamImagePacket(token, jpeg);
	}

	public static void handle(PeekCamImagePacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) PeekCamOps.accept(sender, pkt.token, pkt.jpeg);
		});
		ctx.get().setPacketHandled(true);
	}
}
