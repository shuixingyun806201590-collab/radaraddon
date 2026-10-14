package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Asset ids the open workshop can select. Display names stay on the assets. */
public final class DsAssetLibraryPacket {
	public final String names;

	public DsAssetLibraryPacket(String names) {
		this.names = names == null ? "" : names;
	}

	public static void encode(DsAssetLibraryPacket pkt, FriendlyByteBuf buf) {
		buf.writeUtf(pkt.names, 2048);
	}

	public static DsAssetLibraryPacket decode(FriendlyByteBuf buf) {
		return new DsAssetLibraryPacket(buf.readUtf(2048));
	}

	public static void handle(DsAssetLibraryPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run(
				"com.yourname.radaraddon.client.DsAssetClientHooks",
				"library",
				DsAssetLibraryPacket.class,
				pkt));
		ctx.get().setPacketHandled(true);
	}
}
