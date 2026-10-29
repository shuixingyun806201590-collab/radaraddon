package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * TR-3 履带独立通道 {@code radaraddon:track}（主通道已满 256 包，新功能走独立通道）。
 * 协议 1：0 = 履带悬挂界面包（C2S）；1 = 液气悬挂按键包（C2S）。
 * 协议 2（TR-4）：加 2 = {@link TrackRepairPacket}（C2S，扳手按住修履带，方块坐标）。
 * 协议 3（TR-5 断带链条）：包不变；双端语义变了——{@code ThrownTrackEntity} 生成数据改成逐块（重型、块数、每块板心偏移 xyz + 走向 + 俯仰
 * 5 个 float）；履带排尾格同步新 NBT 键 {@code TrackUnwindState / TrackBreakAt / TrackLaid}，与整份断带状态 {@code TrackUnwindData}
 * （{@code TrackUnwind.save} 格式，存盘同一份；客户端没有本地那份 / 对不上时按它重建，之后按同一个 TrackUnwind 跟本地位姿接着铺画面；
 * 旧客户端不读它照旧从断口铺，旧服务端不发它新客户端照旧从断口铺——这一项双向兼容，不单独升协议）。
 * 协议 4（TR-6 E 用户要求去界面 / 按键）：删掉 0（悬挂界面）/ 1（液气按键）两个包，编号空出不复用；只剩 2 = {@link TrackRepairPacket}。
 * 液气改由顶面红石驱动、行程比例点方块调（服务端，不走包）；排里各格同步新 NBT 键 {@code TrackHydroGain}。
 * 改包字段 / 编号 / 语义要升协议。
 */
public final class TrackNetwork {
	private static final String PROTOCOL = "4";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "track"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private TrackNetwork() {}

	public static String protocol() { return PROTOCOL; }

	public static void register() {
		if (ready) return;
		ready = true;
		CHANNEL.registerMessage(2, TrackRepairPacket.class, TrackRepairPacket::encode, TrackRepairPacket::decode,
				TrackRepairPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
	}

	public static void sendToServer(Object pkt) {
		CHANNEL.sendToServer(pkt);
	}
}
