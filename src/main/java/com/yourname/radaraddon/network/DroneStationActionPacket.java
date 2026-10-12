package com.yourname.radaraddon.network;

import com.yourname.radaraddon.wingman.DroneStationBlock;
import com.yourname.radaraddon.wingman.DroneStationBlockEntity;
import com.yourname.radaraddon.wingman.WingmanBehaviorKind;
import com.yourname.radaraddon.wingman.WingmanMode;
import com.yourname.radaraddon.wingman.WingmanOps;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import com.yourname.radaraddon.wingman.WingmanRearm;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class DroneStationActionPacket {

	public enum Action {
		CLAIM, MODE, OPEN_FCR, OPEN_EO,
		SELECT, CONFIRM_FIRE, DENY_FIRE, SALVO, TACTICAL, BEHAVIOR, LAND,
		POD_PROFILE, CRUISE_ALT, SELECT_MASK, REARM, LAUNCH
	}

	private final BlockPos pos;
	private final Action action;
	private final int modeOrd;

	public DroneStationActionPacket(BlockPos pos, Action action) {
		this(pos, action, 0);
	}

	public DroneStationActionPacket(BlockPos pos, Action action, int modeOrd) {
		this.pos = pos;
		this.action = action;
		this.modeOrd = modeOrd;
	}

	public static void encode(DroneStationActionPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeEnum(pkt.action);
		buf.writeVarInt(pkt.modeOrd);
	}

	public static DroneStationActionPacket decode(FriendlyByteBuf buf) {
		return new DroneStationActionPacket(buf.readBlockPos(), buf.readEnum(Action.class), buf.readVarInt());
	}

	public static void handle(DroneStationActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null) return;
			if (!NetworkGuards.requireNearBlock(player, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
			BlockEntity be = player.serverLevel().getBlockEntity(pkt.pos);
			if (!(be instanceof DroneStationBlockEntity station)) return;
			switch (pkt.action) {
				case CLAIM -> WingmanOps.claim(player.serverLevel(), player, pkt.pos);
				case MODE -> WingmanOps.setMode(player.serverLevel(), player, pkt.pos, WingmanMode.byOrdinal(pkt.modeOrd));
				case OPEN_FCR -> DroneStationBlock.openFcr(player, pkt.pos);
				case OPEN_EO -> WingmanOps.tryEnterEo(player.serverLevel(), player, pkt.pos);
				case SELECT -> WingmanOps.selectSlot(player.serverLevel(), player, pkt.pos, pkt.modeOrd);
				case CONFIRM_FIRE -> WingmanOps.confirmFire(player.serverLevel(), player, pkt.pos);
				case DENY_FIRE -> WingmanOps.denyFire(player.serverLevel(), player, pkt.pos);
				case SALVO -> WingmanOps.salvo(player.serverLevel(), player, pkt.pos);
				case TACTICAL -> RadarAddonNetwork.sendToClient(player, new WingmanTacticalEnterPacket(pkt.pos));
				case BEHAVIOR -> WingmanOps.setBehavior(player.serverLevel(), player, pkt.pos,
						WingmanBehaviorKind.byOrdinal(pkt.modeOrd));
				case LAND -> WingmanOps.forceLand(player.serverLevel(), player, pkt.pos);
				case POD_PROFILE -> WingmanOps.setPodProfile(player.serverLevel(), player, pkt.pos,
						WingmanPodProfile.byOrdinal(pkt.modeOrd));
				case CRUISE_ALT -> WingmanOps.nudgeCruiseAlt(player.serverLevel(), player, pkt.pos, pkt.modeOrd);
				case SELECT_MASK -> WingmanOps.selectMask(player.serverLevel(), player, pkt.pos, pkt.modeOrd);
				case REARM -> WingmanRearm.run(player.serverLevel(), player, pkt.pos);
				case LAUNCH -> WingmanOps.launchFromStation(player.serverLevel(), player, pkt.pos);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
