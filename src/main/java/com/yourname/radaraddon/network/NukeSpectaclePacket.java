package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 远距弹药演出：绕开原版粒子 512 格上限。
 * kind：0 核弹，1 大型炸弹/巡航/垂发，2 JDAM/AGM/鱼雷，3 空空/火箭/小炸弹。
 */
public class NukeSpectaclePacket {
	public final double x;
	public final double y;
	public final double z;
	/** 0=核弹 1=大型 2=中型 3=小型 */
	public final byte kind;
	/** False when a weapon supplies its own explosion sound. Visuals remain unchanged. */
	public final boolean playAudio;

	public NukeSpectaclePacket(double x, double y, double z, byte kind) {
		this(x, y, z, kind, true);
	}

	public NukeSpectaclePacket(double x, double y, double z, byte kind, boolean playAudio) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.kind = kind;
		this.playAudio = playAudio;
	}

	public static void encode(NukeSpectaclePacket msg, FriendlyByteBuf buf) {
		buf.writeDouble(msg.x);
		buf.writeDouble(msg.y);
		buf.writeDouble(msg.z);
		buf.writeByte(msg.kind);
		buf.writeBoolean(msg.playAudio);
	}

	public static NukeSpectaclePacket decode(FriendlyByteBuf buf) {
		return new NukeSpectaclePacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readByte(), buf.readBoolean());
	}

	public static void handle(NukeSpectaclePacket msg, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("nukeSpectacle", NukeSpectaclePacket.class, msg));
		ctx.get().setPacketHandled(true);
	}
}
