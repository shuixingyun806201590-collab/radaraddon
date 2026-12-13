package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.vehicle.wheel.GiantArmor;
import com.yourname.radaraddon.vehicle.wheel.GiantParts;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackDamageFx;
import com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/**
 * TR-4 修履带（C2S，{@link TrackNetwork} 编号 2）：玩家拿扳手对着履带格按住右键时每 4 tick 发一次（方块坐标；船上是船坞坐标）。
 * 服务端判人在车外、手里是扳手、够得着，再交给 {@link TrackBlockEntity#repairTick} 累计；有提示就发到动作栏。
 * WD-1（协议 6）：车轮 / 汽车轮胎 / 起落架机轮格同一个包（对着驱动单元 / 支柱那一格），交给 {@link WheelBlockEntityBase#repairTick}。
 * GT-1 R1（协议 7）：巨型履带任一部件格同一个包（包不变），交给这条的主动轮主块（{@link #giant}）。
 */
public final class TrackRepairPacket {
	public final BlockPos pos;

	public TrackRepairPacket(BlockPos pos) {
		this.pos = pos.immutable();
	}

	public static void encode(TrackRepairPacket p, FriendlyByteBuf buf) {
		buf.writeBlockPos(p.pos);
	}

	public static TrackRepairPacket decode(FriendlyByteBuf buf) {
		return new TrackRepairPacket(buf.readBlockPos());
	}

	public static void handle(TrackRepairPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer p = ctx.get().getSender();
			if (p == null || !p.isAlive() || p.isSpectator()) return;
			if (!p.level().isLoaded(pkt.pos)) return;
			if(p.level().getBlockEntity(pkt.pos) instanceof com.yourname.radaraddon.radionet.TacticalRadioBlockEntity radio
                    && p.level().getBlockState(pkt.pos).getBlock() instanceof com.yourname.radaraddon.block.TacticalRadioBlock){
                radio.buildCamp(p);
                return;
            }
            if (GiantArmor.isGiant(p.level().getBlockState(pkt.pos))) {
				giant(p, pkt.pos);
				return;
			}
			if (!(p.level().getBlockEntity(pkt.pos) instanceof WheelBlockEntityBase t)) return;
			if (p.isPassenger()) {
				p.displayClientMessage(Component.translatable(t.kind().isTrack() ? "radaraddon.track.repair.seated" : "radaraddon.wheel.repair.seated"), true);
				return;
			}
			if (!SensorDisplayWrench.held(p)) return;
			Vec3 at = TrackDamageFx.world(p.level(), pkt.pos, Vec3.atCenterOf(pkt.pos));
			if (at.distanceTo(p.getEyePosition()) > TrackBlockEntity.REPAIR_REACH + 0.5) return;
			String msg = t.repairTick(p);
			if (msg != null) p.displayClientMessage(Component.translatable(msg), true);
		});
		ctx.get().setPacketHandled(true);
	}

	/** GT-1 R1（协议 7）：对着巨型履带任一部件格 → 交给这条的主动轮主块（整条一起修，{@link GiantSprocketBlockEntity#repairTick}）；够不够得着按对着的那格。 */
	private static void giant(ServerPlayer p, BlockPos pos) {
		GiantSprocketBlockEntity sp = GiantParts.master(p.level(), pos);
		if (sp == null) return;
		if (p.isPassenger()) {
			p.displayClientMessage(Component.translatable("radaraddon.track.repair.seated"), true);
			return;
		}
		if (!SensorDisplayWrench.held(p)) return;
		Vec3 at = TrackDamageFx.world(p.level(), pos, Vec3.atCenterOf(pos));
		if (at.distanceTo(p.getEyePosition()) > TrackBlockEntity.REPAIR_REACH + 0.5) return;
		String msg = sp.repairTick(p);
		if (msg != null) p.displayClientMessage(Component.translatable(msg), true);
	}
}
