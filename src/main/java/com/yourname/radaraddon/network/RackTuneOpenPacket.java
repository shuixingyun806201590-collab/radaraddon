package com.yourname.radaraddon.network;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.aam.RackTune;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/** C2S 打开已放置挂架的冷发射 GUI；S2C 回当前设置。 */
public class RackTuneOpenPacket {

	public final BlockPos pos;

	public RackTuneOpenPacket(BlockPos pos) {
		this.pos = pos;
	}

	public static void encode(RackTuneOpenPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
	}

	public static RackTuneOpenPacket decode(FriendlyByteBuf buf) {
		return new RackTuneOpenPacket(buf.readBlockPos());
	}

	public static void handle(RackTuneOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sp = ctx.get().getSender();
			if (sp == null || pkt.pos == null) return;
			if (!NetworkGuards.requireNearBlock(sp, pkt.pos, 16.0)) return;
			var state = sp.level().getBlockState(pkt.pos);
			if (!RackTune.canTuneEmptyHand(state) && !RackTune.isBombBlock(state)) return;
			boolean rocket = RackTune.isPodRocketBlock(state);
			AamRackSettings.Data d = rocket
					? RackTune.readRocket(sp.level(), pkt.pos)
					: RackTune.read(sp.level(), pkt.pos);
			boolean bomb = RackTune.isBombBlock(state);
			boolean mine = RackTune.isMineBlock(state);
			RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> sp),
					new RackTuneSyncPacket(pkt.pos, bomb, mine, d.igniteTicks(), d.fuseTicks(), d.pitchDeg(),
							d.scatterAgl(), d.uncageTicks(), d.finalFovDeg(),
							com.yourname.radaraddon.aam.AamRackSettings.readCall(sp.level(), pkt.pos)));
		});
		ctx.get().setPacketHandled(true);
	}
}
