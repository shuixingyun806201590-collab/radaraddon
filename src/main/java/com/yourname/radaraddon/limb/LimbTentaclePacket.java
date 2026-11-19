package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * LIMB-10 (limb_drive protocol 3, id 2, client to server): the driver's order from the tentacle wheel - the order
 * (LimbTentacleWheel), what the client saw under the crosshair (aim kind, the hit point in the world, the block hit and
 * its face - Direction#get3DDataValue, -1 none - the living thing hit or -1). The server checks all of it again (LimbTentacleOps#receive). Top-level class.
 */
public final class LimbTentaclePacket {
	public final int order, aim, entity, face;
	public final double x, y, z;
	public final long block;

	public LimbTentaclePacket(int order, int aim, double x, double y, double z, long block, int face, int entity) {
		this.order = order;
		this.aim = aim;
		this.x = x;
		this.y = y;
		this.z = z;
		this.block = block;
		this.face = face;
		this.entity = entity;
	}

	public static void encode(LimbTentaclePacket m, FriendlyByteBuf buf) {
		buf.writeByte(m.order);
		buf.writeByte(m.aim);
		buf.writeDouble(m.x);
		buf.writeDouble(m.y);
		buf.writeDouble(m.z);
		buf.writeLong(m.block);
		buf.writeByte(m.face);
		buf.writeVarInt(m.entity + 1);
	}

	public static LimbTentaclePacket decode(FriendlyByteBuf buf) {
		return new LimbTentaclePacket(buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong(),
				buf.readByte(), buf.readVarInt() - 1);
	}

	public static void handle(LimbTentaclePacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> LimbTentacleOps.receive(c.getSender(), m));
		c.setPacketHandled(true);
	}
}
