package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C: Warium-style conventional blast FX (shock ring + fire/smoke + rumble). */
public class WariumBlastFxPacket {
	public final double x;
	public final double y;
	public final double z;
	public final float power;

	public WariumBlastFxPacket(double x, double y, double z, float power) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.power = power;
	}

	public static void encode(WariumBlastFxPacket msg, FriendlyByteBuf buf) {
		buf.writeDouble(msg.x);
		buf.writeDouble(msg.y);
		buf.writeDouble(msg.z);
		buf.writeFloat(msg.power);
	}

	public static WariumBlastFxPacket decode(FriendlyByteBuf buf) {
		return new WariumBlastFxPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat());
	}

	public static void handle(WariumBlastFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("wariumBlastFx", WariumBlastFxPacket.class, msg));
		ctx.get().setPacketHandled(true);
	}
}
