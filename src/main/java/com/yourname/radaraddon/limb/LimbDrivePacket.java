package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * LIMB-5: a seated driver's keys (C2S, LimbDriveNetwork id 0): the key bits (LimbDriveLogic W / S / A / D / JUMP /
 * SPRINT) and a sequence number going up. Sent when they change and every 8 ticks while any is held (LimbDriveClient).
 * The server takes them only from a player on a Create seat on a walker's ship (LimbDrive#receive). Top-level class.
 */
public final class LimbDrivePacket {
	public final int keys, seq;

	public LimbDrivePacket(int keys, int seq) {
		this.keys = keys & (LimbDriveLogic.ALL | 64 | 128);
		this.seq = seq;
	}

	public static void encode(LimbDrivePacket m, FriendlyByteBuf buf) {
		buf.writeByte(m.keys);
		buf.writeVarInt(m.seq);
	}

	public static LimbDrivePacket decode(FriendlyByteBuf buf) {
		return new LimbDrivePacket(buf.readUnsignedByte(), buf.readVarInt());
	}

	public static void handle(LimbDrivePacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> LimbDrive.receive(c.getSender(), m.keys, m.seq));
		c.setPacketHandled(true);
	}
}
