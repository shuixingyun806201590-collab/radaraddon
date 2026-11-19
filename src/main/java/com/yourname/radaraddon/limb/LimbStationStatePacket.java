package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * LIMB-11 (limb_drive id 4, server to a helmet wearer): what the control HUD shows - the station, the link's status
 * (LimbStationRules); linked: the legs (count, LimbDriveLogic state), the ship's speed (blocks/s) and heading (degrees,
 * Minecraft yaw), each tentacle's task (LimbTentacle TASK_*) and hold (LimbTentacleWheel HOLD_*). Top-level class.
 */
public final class LimbStationStatePacket {
	/** The most tentacles sent (the HUD lists these). */
	public static final int MAX_TENTACLES = 16;
	public final long station;
	public final byte status, legs, walk;
	public final float speed, heading;
	public final byte[] tasks, holds;

	public LimbStationStatePacket(long station, byte status, byte legs, byte walk, float speed, float heading, byte[] tasks, byte[] holds) {
		this.station = station;
		this.status = status;
		this.legs = legs;
		this.walk = walk;
		this.speed = speed;
		this.heading = heading;
		this.tasks = tasks;
		this.holds = holds;
	}

	public static void encode(LimbStationStatePacket m, FriendlyByteBuf buf) {
		buf.writeLong(m.station);
		buf.writeByte(m.status);
		buf.writeByte(m.legs);
		buf.writeByte(m.walk);
		buf.writeFloat(m.speed);
		buf.writeFloat(m.heading);
		buf.writeByte(m.tasks.length);
		for (int i = 0; i < m.tasks.length; i++) {
			buf.writeByte(m.tasks[i]);
			buf.writeByte(m.holds[i]);
		}
	}

	public static LimbStationStatePacket decode(FriendlyByteBuf buf) {
		long station = buf.readLong();
		byte status = buf.readByte(), legs = buf.readByte(), walk = buf.readByte();
		float speed = buf.readFloat(), heading = buf.readFloat();
		int n = Math.max(0, Math.min(MAX_TENTACLES, buf.readUnsignedByte()));
		byte[] tasks = new byte[n], holds = new byte[n];
		for (int i = 0; i < n; i++) {
			tasks[i] = buf.readByte();
			holds[i] = buf.readByte();
		}
		return new LimbStationStatePacket(station, status, legs, walk, speed, heading, tasks, holds);
	}

	public static void handle(LimbStationStatePacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.LimbStationClient.accept(m)));
		c.setPacketHandled(true);
	}
}
