package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * EM-1 弹射器独立通道 {@code radaraddon:catapult}。
 * 协议 1：{@link CatapultActionPacket}（C2S，控制台界面 / 机载雷达 HUD 的弹射器操作）。改包字段 / 编号 / 语义要升协议。
 * 协议 2（AG-1）：HUD 动作新增 {@code HUD_HOOK = 4}（放下 / 收起本机尾钩）；包结构不变。
 * 协议 3：新增 1 = TaxiInputPacket，座椅滑行按键（C2S）。
 */
public final class CatapultNetwork {
	private static final String PROTOCOL = "3";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "catapult"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private CatapultNetwork() {}

	public static String protocol() { return PROTOCOL; }

	public static void register() {
		if (ready) return;
		ready = true;
		CHANNEL.registerMessage(0, CatapultActionPacket.class, CatapultActionPacket::encode, CatapultActionPacket::decode,
				CatapultActionPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
		CHANNEL.registerMessage(1, TaxiInputPacket.class, TaxiInputPacket::encode, TaxiInputPacket::decode,
				TaxiInputPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
	}

	public static void sendToServer(CatapultActionPacket pkt) {
		CHANNEL.sendToServer(pkt);
	}
}
