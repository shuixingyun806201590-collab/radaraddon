package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * RS-1 旋翼独立通道 {@code radaraddon:rotor}（主通道已满 256 包，新功能走独立通道）。
 * 协议 1：0 = {@link RotorSpinSyncPacket}（S2C，旋翼转速比，按旋翼世界坐标发给附近玩家）。改包字段 / 编号 / 语义要升协议。
 */
public final class RotorNetwork {
	private static final String PROTOCOL = "1";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "rotor"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private RotorNetwork() {}

	public static String protocol() { return PROTOCOL; }

	public static void register() {
		if (ready) return;
		ready = true;
		CHANNEL.registerMessage(0, RotorSpinSyncPacket.class, RotorSpinSyncPacket::encode, RotorSpinSyncPacket::decode,
				RotorSpinSyncPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	public static void sendTo(ServerPlayer player, RotorSpinSyncPacket pkt) {
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), pkt);
	}
}
