package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * TR-3 履带独立通道 {@code radaraddon:track}（主通道已满 256 包，新功能走独立通道）。
 * 协议 1：0 = {@link TrackConfigPacket}（C2S，履带悬挂界面：通道响应 / 端轮 / 外形 / 侧裙 / 升高归零）；
 * 1 = {@link TrackHydroPacket}（C2S，液气悬挂按键掩码 + 复位）。
 * 协议 2（TR-4）：加 2 = {@link TrackRepairPacket}（C2S，扳手按住修履带，方块坐标）。改包字段 / 编号 / 语义要升协议。
 */
public final class TrackNetwork {
	private static final String PROTOCOL = "2";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "track"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private TrackNetwork() {}

	public static String protocol() { return PROTOCOL; }

	public static void register() {
		if (ready) return;
		ready = true;
		CHANNEL.registerMessage(0, TrackConfigPacket.class, TrackConfigPacket::encode, TrackConfigPacket::decode,
				TrackConfigPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(1, TrackHydroPacket.class, TrackHydroPacket::encode, TrackHydroPacket::decode,
				TrackHydroPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(2, TrackRepairPacket.class, TrackRepairPacket::encode, TrackRepairPacket::decode,
				TrackRepairPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
	}

	public static void sendToServer(Object pkt) {
		CHANNEL.sendToServer(pkt);
	}
}
