package com.yourname.radaraddon.network;

import com.yourname.radaraddon.wingman.DroneStationBlockEntity;
import com.yourname.radaraddon.wingman.WingmanOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：战术俯视点地 / 点舰。 */
public class WingmanTacticalClickPacket {
	public final BlockPos station;
	public final double x;
	public final double y;
	public final double z;
	public final boolean strike;

	public WingmanTacticalClickPacket(BlockPos station, double x, double y, double z, boolean strike) {
		this.station = station;
		this.x = x;
		this.y = y;
		this.z = z;
		this.strike = strike;
	}

	public static void encode(WingmanTacticalClickPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.station);
		buf.writeDouble(pkt.x);
		buf.writeDouble(pkt.y);
		buf.writeDouble(pkt.z);
		buf.writeBoolean(pkt.strike);
	}

	public static WingmanTacticalClickPacket decode(FriendlyByteBuf buf) {
		return new WingmanTacticalClickPacket(buf.readBlockPos(), buf.readDouble(), buf.readDouble(),
				buf.readDouble(), buf.readBoolean());
	}

	public static void handle(WingmanTacticalClickPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null) return;
			if (!NetworkGuards.requireNearBlock(player, pkt.station, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
			BlockEntity be = player.serverLevel().getBlockEntity(pkt.station);
			if (!(be instanceof DroneStationBlockEntity)) return;
			WingmanOps.tacticalClick(player.serverLevel(), player, pkt.station,
					new Vec3(pkt.x, pkt.y, pkt.z), pkt.strike);
		});
		ctx.get().setPacketHandled(true);
	}
}
