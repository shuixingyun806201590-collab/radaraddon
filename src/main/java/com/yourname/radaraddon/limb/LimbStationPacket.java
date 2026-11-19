package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * LIMB-11 (limb_drive id 3, client to server): an order at a limb control station's screen - {@link #ISSUE}: give me a
 * control helmet; {@link #SWING} / {@link #ATTACK} (percent), {@link #STANDBY} (pose), {@link #AUTO} (target bits): a
 * setting, clamped by the server (LimbStationRules). The server checks the player is at the station. Top-level class.
 */
public final class LimbStationPacket {
	public static final int ISSUE = 1, SWING = 2, ATTACK = 3, STANDBY = 4, AUTO = 5;
	final int op, value;
	final BlockPos pos;

	public LimbStationPacket(int op, BlockPos pos, int value) {
		this.op = op;
		this.pos = pos;
		this.value = value;
	}

	public static void encode(LimbStationPacket m, FriendlyByteBuf buf) {
		buf.writeVarInt(m.op);
		buf.writeBlockPos(m.pos);
		buf.writeVarInt(m.value);
	}

	public static LimbStationPacket decode(FriendlyByteBuf buf) {
		return new LimbStationPacket(buf.readVarInt(), buf.readBlockPos(), buf.readVarInt());
	}

	public static void handle(LimbStationPacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> {
			if (c.getSender() != null) {
				LimbStation.order(c.getSender(), m.op, m.pos, m.value);
			}
		});
		c.setPacketHandled(true);
	}
}
