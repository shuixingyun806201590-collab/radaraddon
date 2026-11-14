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
 * 协议 5（WP-1 P3 每船批量视觉同步）：加 3 = {@link WheelVisualsPacket}（S2C，同一 tick 同一区块内所有车轮 / 履带 / 起落架格的高频视觉状态一个包，
 * {@code PacketDistributor.TRACKING_CHUNK}；原来每格 {@code sendData} 的整份 NBT）。事件类同步（右键设定、受损、断带……）与首包 / 区块重载仍是整份 NBT。
 * 协议 6（WD-1 车轮损伤）：包不变；2 = {@link TrackRepairPacket} 语义扩到车轮 / 汽车轮胎 / 起落架机轮（服务端接受 {@code WheelBlockEntityBase}）；
 * 非履带车轮同步新 NBT 键 {@code WheelTireHp / WheelHubHp / WheelGone / WheelRepairDone / WheelRepairNeed}（履带格包内容不变）。
 * 协议 7（GT-1 R1 巨型履带损伤）：包不变；2 = {@link TrackRepairPacket} 语义扩到巨型履带部件格（服务端按对着的格找这条的主动轮主块，整条一起修）。
 * 改包字段 / 编号 / 语义要升协议。
 */
public final class TrackNetwork {
	private static final String PROTOCOL = "7";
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
		CHANNEL.registerMessage(3, WheelVisualsPacket.class, WheelVisualsPacket::encode, WheelVisualsPacket::decode,
				WheelVisualsPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	public static void sendToServer(Object pkt) {
		CHANNEL.sendToServer(pkt);
	}
}
