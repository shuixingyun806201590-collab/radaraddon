package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 面板把难度、武备开关和程序图写回指挥台。
 */
public final class DsPolicySavePacket {

	public final BlockPos pos;
	public final boolean customProgram;
	public final DsEngagePolicy policy;
	public final DsGraphProgram program;

	public DsPolicySavePacket(BlockPos pos, boolean customProgram, DsEngagePolicy policy, DsGraphProgram program) {
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.customProgram = customProgram;
		this.policy = policy == null ? DsEngagePolicy.fromDifficulty(2) : policy;
		this.program = program == null ? DsGraphProgram.starter() : program;
	}

	public static void encode(DsPolicySavePacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeBoolean(pkt.customProgram);
		DsPolicySyncPacket.writePolicy(buf, pkt.policy);
		pkt.program.write(buf);
	}

	public static DsPolicySavePacket decode(FriendlyByteBuf buf) {
		return new DsPolicySavePacket(
				buf.readBlockPos(),
				buf.readBoolean(),
				DsPolicySyncPacket.readPolicy(buf),
				DsGraphProgram.read(buf));
	}

	public static void handle(DsPolicySavePacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) {
				DsConsoleOps.apply(sender, pkt);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
