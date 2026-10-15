package com.yourname.radaraddon.deadlystrike;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 指挥台自己的通道。不进 {@code RadarAddonNetwork}，主协议不 bump、不抢 id。
 */
public final class DsPolicyChannel {

	private static final String PROTOCOL = "11";
	public static String protocol() { return PROTOCOL; }
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "ds_policy"),
			() -> PROTOCOL,
			PROTOCOL::equals,
			PROTOCOL::equals);
	private static int id = 0;
	private static boolean ready;

	private DsPolicyChannel() {
	}

	public static void register() {
		if (ready) {
			return;
		}
		ready = true;
		CHANNEL.registerMessage(id++, DsPolicySyncPacket.class,
				DsPolicySyncPacket::encode, DsPolicySyncPacket::decode, DsPolicySyncPacket::handle);
		CHANNEL.registerMessage(id++, DsPolicySavePacket.class,
				DsPolicySavePacket::encode, DsPolicySavePacket::decode, DsPolicySavePacket::handle);
		CHANNEL.registerMessage(id++, DsLibraryListPacket.class,
				DsLibraryListPacket::encode, DsLibraryListPacket::decode, DsLibraryListPacket::handle);
		CHANNEL.registerMessage(id++, DsLibraryActionPacket.class,
				DsLibraryActionPacket::encode, DsLibraryActionPacket::decode, DsLibraryActionPacket::handle);
	}

	public static <T> void sendToClient(ServerPlayer player, T packet) {
		if (player == null || packet == null) {
			return;
		}
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
	}

	public static <T> void sendToServer(T packet) {
		if (packet == null) {
			return;
		}
		if (FMLEnvironment.dist == Dist.CLIENT) {
			CHANNEL.sendToServer(packet);
		}
	}
}
