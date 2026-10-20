package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsAssetLimits;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** One piece of a library file sent to the client that asked for it. */
public final class DsAssetDownloadPacket {
	public final String name;
	public final int index;
	public final int count;
	public final byte[] payload;
	public final String requestId, hash;
	public final int total;

	public DsAssetDownloadPacket(String requestId, String name, int total, String hash, int index, int count, byte[] payload) {
		this.requestId = requestId; this.total = total; this.hash = hash;
		this.name = name == null ? "" : name;
		this.index = index;
		this.count = count;
		this.payload = payload == null ? new byte[0] : payload;
	}

	public static void encode(DsAssetDownloadPacket pkt, FriendlyByteBuf buf) {
		buf.writeUtf(pkt.requestId, 64); buf.writeVarInt(pkt.total); buf.writeUtf(pkt.hash, 64);
		buf.writeUtf(pkt.name, 64);
		buf.writeVarInt(pkt.index);
		buf.writeVarInt(pkt.count);
		buf.writeByteArray(pkt.payload);
	}

	public static DsAssetDownloadPacket decode(FriendlyByteBuf buf) {
		String request = buf.readUtf(64); int total = buf.readVarInt(); String hash = buf.readUtf(64);
		return new DsAssetDownloadPacket(request, buf.readUtf(64), total, hash, buf.readVarInt(), buf.readVarInt(), buf.readByteArray(DsAssetLimits.MAX_CHUNK));
	}

	public static void handle(DsAssetDownloadPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run(
				"com.yourname.radaraddon.client.DsAssetInbox",
				"accept",
				DsAssetDownloadPacket.class,
				pkt));
		ctx.get().setPacketHandled(true);
	}
}
