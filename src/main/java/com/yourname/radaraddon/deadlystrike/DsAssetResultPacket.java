package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Server result for a workbench command. */
public final class DsAssetResultPacket {

	public final long shipId;
	public final String code;
	public final String note;
	public final String requestId;

	public DsAssetResultPacket(long shipId, String code, String note, String requestId) {
		this.shipId = shipId;
		this.code = code == null ? "" : code;
		this.note = note == null ? "" : note;
		this.requestId = requestId == null ? "" : requestId;
	}

	public static void encode(DsAssetResultPacket pkt, FriendlyByteBuf buf) {
		buf.writeLong(pkt.shipId);
		buf.writeUtf(pkt.code, 16);
		buf.writeUtf(pkt.note, 80);
		buf.writeUtf(pkt.requestId, 64);
	}

	public static DsAssetResultPacket decode(FriendlyByteBuf buf) {
		return new DsAssetResultPacket(buf.readLong(), buf.readUtf(16), buf.readUtf(80), buf.readUtf(64));
	}

	public static void handle(DsAssetResultPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run(
				"com.yourname.radaraddon.client.DsAssetClientHooks",
				"accept",
				DsAssetResultPacket.class,
				pkt));
		ctx.get().setPacketHandled(true);
	}
}
