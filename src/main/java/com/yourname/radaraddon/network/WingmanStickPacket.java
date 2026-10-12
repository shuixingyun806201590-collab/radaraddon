package com.yourname.radaraddon.network;

import com.yourname.radaraddon.wingman.DroneStationBlockEntity;
import com.yourname.radaraddon.wingman.WingmanOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：站台遥控杆。W/A/S/D/Q/E 各 1 bit，只动当前 selected 活机。 */
public class WingmanStickPacket {
	public static final int BIT_W = 1;
	public static final int BIT_A = 2;
	public static final int BIT_S = 4;
	public static final int BIT_D = 8;
	public static final int BIT_Q = 16;
	public static final int BIT_E = 32;

	public final BlockPos station;
	public final byte bits;

	public WingmanStickPacket(BlockPos station, byte bits) {
		this.station = station;
		this.bits = bits;
	}

	public static void encode(WingmanStickPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.station);
		buf.writeByte(pkt.bits);
	}

	public static WingmanStickPacket decode(FriendlyByteBuf buf) {
		return new WingmanStickPacket(buf.readBlockPos(), buf.readByte());
	}

	public static void handle(WingmanStickPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null) return;
			if (!NetworkGuards.requireNearBlock(player, pkt.station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
			BlockEntity be = player.serverLevel().getBlockEntity(pkt.station);
			if (!(be instanceof DroneStationBlockEntity)) return;
			WingmanOps.steer(player.serverLevel(), player, pkt.station, pkt.bits);
		});
		ctx.get().setPacketHandled(true);
	}
}
