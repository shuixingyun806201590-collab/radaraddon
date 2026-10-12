package com.yourname.radaraddon.network;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.aam.RackTune;
import com.yourname.radaraddon.item.AamRackItem;
import com.yourname.radaraddon.item.BombRackItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RackTuneSavePacket {

	public final boolean block;
	public final InteractionHand hand;
	public final BlockPos pos;
	public final int igniteTicks;
	public final int fuseTicks;
	public final float pitchDeg;
	public final int scatterAgl;
	public final int uncageTicks;
	public final float finalFovDeg;
	public final String call;

	public RackTuneSavePacket(InteractionHand hand, int igniteTicks, int fuseTicks, float pitchDeg, int scatterAgl,
	                          int uncageTicks, float finalFovDeg, String call) {
		this.block = false;
		this.hand = hand;
		this.pos = BlockPos.ZERO;
		this.igniteTicks = igniteTicks;
		this.fuseTicks = fuseTicks;
		this.pitchDeg = pitchDeg;
		this.scatterAgl = scatterAgl;
		this.uncageTicks = uncageTicks;
		this.finalFovDeg = finalFovDeg;
		this.call = call == null ? "" : call;
	}

	public RackTuneSavePacket(BlockPos pos, int igniteTicks, int fuseTicks, float pitchDeg, int scatterAgl,
	                          int uncageTicks, float finalFovDeg, String call) {
		this.block = true;
		this.hand = InteractionHand.MAIN_HAND;
		this.pos = pos;
		this.igniteTicks = igniteTicks;
		this.fuseTicks = fuseTicks;
		this.pitchDeg = pitchDeg;
		this.scatterAgl = scatterAgl;
		this.uncageTicks = uncageTicks;
		this.finalFovDeg = finalFovDeg;
		this.call = call == null ? "" : call;
	}

	public static void encode(RackTuneSavePacket pkt, FriendlyByteBuf buf) {
		buf.writeBoolean(pkt.block);
		if (pkt.block) buf.writeBlockPos(pkt.pos);
		else buf.writeEnum(pkt.hand);
		buf.writeVarInt(pkt.igniteTicks);
		buf.writeVarInt(pkt.fuseTicks);
		buf.writeFloat(pkt.pitchDeg);
		buf.writeVarInt(pkt.scatterAgl);
		buf.writeVarInt(pkt.uncageTicks);
		buf.writeFloat(pkt.finalFovDeg);
		buf.writeUtf(pkt.call == null ? "" : pkt.call, AamRackSettings.CALL_MAX);
	}

	public static RackTuneSavePacket decode(FriendlyByteBuf buf) {
		boolean block = buf.readBoolean();
		if (block) {
			return new RackTuneSavePacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(),
					buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readUtf(AamRackSettings.CALL_MAX));
		}
		return new RackTuneSavePacket(buf.readEnum(InteractionHand.class), buf.readVarInt(), buf.readVarInt(),
				buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(),
				buf.readUtf(AamRackSettings.CALL_MAX));
	}

	public static void handle(RackTuneSavePacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sp = ctx.get().getSender();
			if (sp == null) return;
			AamRackSettings.Data data = new AamRackSettings.Data(pkt.igniteTicks, pkt.pitchDeg, pkt.fuseTicks,
					pkt.scatterAgl, pkt.uncageTicks, pkt.finalFovDeg);
			if (pkt.block) {
				if (!NetworkGuards.requireNearBlock(sp, pkt.pos, 16.0)) return;
				RackTune.write(sp.level(), pkt.pos, data);
				AamRackSettings.writeCall(sp.level(), pkt.pos, pkt.call);
				return;
			}
			ItemStack stack = sp.getItemInHand(pkt.hand);
			if (stack.getItem() instanceof AamRackItem || stack.getItem() instanceof BombRackItem) {
				AamRackSettings.write(stack, data);
				AamRackSettings.writeCall(stack, pkt.call);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
