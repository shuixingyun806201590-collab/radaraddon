package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 手办网格自己的通道。不进 {@code RadarAddonNetwork}，主协议不 bump、不抢 8 位判别号。
 */
public final class DsFigurineChannel {

	private static final String PROTOCOL = "5";
	public static String protocol() { return PROTOCOL; }
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "ds_figurine"),
			() -> PROTOCOL,
			PROTOCOL::equals,
			PROTOCOL::equals);
	private static int id = 0;
	private static boolean ready;

	private DsFigurineChannel() {
	}

	public static void register() {
		if (ready) {
			return;
		}
		ready = true;
		CHANNEL.registerMessage(id++, DsFigurineBakePacket.class,
				DsFigurineBakePacket::encode, DsFigurineBakePacket::decode, DsFigurineBakePacket::handle);
		CHANNEL.registerMessage(id++, DsFigurineZoomPacket.class,
				DsFigurineZoomPacket::encode, DsFigurineZoomPacket::decode, DsFigurineZoomPacket::handle);
		CHANNEL.registerMessage(id++, DsFigurineYawPacket.class,
				DsFigurineYawPacket::encode, DsFigurineYawPacket::decode, DsFigurineYawPacket::handle);
	}

	public static <T> void sendToClient(ServerPlayer player, T packet) {
		if (player == null || packet == null) {
			return;
		}
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
	}

	public static <T> void sendTracking(ServerLevel level, BlockPos pos, T packet) {
		if (level == null || pos == null || packet == null) {
			return;
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null) {
			return;
		}
		CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), packet);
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
