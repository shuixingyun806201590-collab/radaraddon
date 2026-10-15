package com.yourname.radaraddon.deadlystrike;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Workbench assets. Independent of {@code RadarAddonNetwork} and the old policy channel. */
public final class DsAssetChannel {

	private static final String PROTOCOL = "7";
	public static String protocol() { return PROTOCOL; }
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "ds_assets_v2"),
			() -> PROTOCOL,
			PROTOCOL::equals,
			PROTOCOL::equals);
	private static int id;
	private static boolean ready;

	private DsAssetChannel() {
	}

	public static void register() {
		if (ready) {
			return;
		}
		ready = true;
		CHANNEL.registerMessage(id++, DsAssetCommandPacket.class,
				DsAssetCommandPacket::encode, DsAssetCommandPacket::decode, DsAssetCommandPacket::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(id++, DsAssetResultPacket.class,
				DsAssetResultPacket::encode, DsAssetResultPacket::decode, DsAssetResultPacket::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
		CHANNEL.registerMessage(id++, DsAssetTransferPacket.class,
				DsAssetTransferPacket::encode, DsAssetTransferPacket::decode, DsAssetTransferPacket::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(id++, DsAssetDownloadPacket.class,
				DsAssetDownloadPacket::encode, DsAssetDownloadPacket::decode, DsAssetDownloadPacket::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
		CHANNEL.registerMessage(id++, DsAssetLibraryPacket.class,
				DsAssetLibraryPacket::encode, DsAssetLibraryPacket::decode, DsAssetLibraryPacket::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
	}

	public static <T> void sendToClient(ServerPlayer player, T packet) {
		if (player == null || packet == null) {
			return;
		}
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
	}

	public static <T> void sendToServer(T packet) {
		if (packet == null || FMLEnvironment.dist != Dist.CLIENT) {
			return;
		}
		CHANNEL.sendToServer(packet);
	}
}
