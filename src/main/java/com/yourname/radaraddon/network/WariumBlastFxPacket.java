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
	/** Gates only audio; shock ring, debris, damage and knockback are unaffected. */
	public final boolean playAudio;

	public WariumBlastFxPacket(double x, double y, double z, float power) {
		this(x, y, z, power, true);
	}

	public WariumBlastFxPacket(double x, double y, double z, float power, boolean playAudio) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.power = power;
		this.playAudio = playAudio;
	}

	public static void encode(WariumBlastFxPacket msg, FriendlyByteBuf buf) {
		buf.writeDouble(msg.x);
		buf.writeDouble(msg.y);
		buf.writeDouble(msg.z);
		buf.writeFloat(msg.power);
		buf.writeBoolean(msg.playAudio);
	}

	public static WariumBlastFxPacket decode(FriendlyByteBuf buf) {
		return new WariumBlastFxPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readBoolean());
	}

	public static void handle(WariumBlastFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("wariumBlastFx", WariumBlastFxPacket.class, msg));
		ctx.get().setPacketHandled(true);
	}
}
