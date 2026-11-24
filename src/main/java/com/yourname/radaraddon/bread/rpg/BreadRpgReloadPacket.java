package com.yourname.radaraddon.bread.rpg;

import java.util.function.Supplier;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

/** bread_mw client-to-server "R pressed with an empty RPG in the main hand". No payload; the server re-checks everything. */
public final class BreadRpgReloadPacket {
	public BreadRpgReloadPacket() {}

	public BreadRpgReloadPacket(FriendlyByteBuf buf) {}

	public static void buffer(BreadRpgReloadPacket msg, FriendlyByteBuf buf) {}

	public static void handler(BreadRpgReloadPacket msg, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> {
			ServerPlayer player = c.getSender();
			if (player != null) {
				BreadRpgReload.handle(player);
			}
		});
		c.setPacketHandled(true);
	}

	/** Called last in BreadHmgNetwork.init so the id comes after every existing bread_mw message. */
	public static void register() {
		MianbaosModernwarfareMod.addNetworkMessage(BreadRpgReloadPacket.class, BreadRpgReloadPacket::buffer, BreadRpgReloadPacket::new, BreadRpgReloadPacket::handler);
	}
}
