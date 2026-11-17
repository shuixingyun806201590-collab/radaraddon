package com.yourname.radaraddon.sfx.hit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** SFX-HIT-1: a batch of sound events for one player (radaraddon:hitsfx, protocol 1; at most {@link #MAX} per packet). */
public final class HitSfxBatchPacket {
	public static final int MAX = 24;

	public final List<HitSfxEvent> events;

	public HitSfxBatchPacket(List<HitSfxEvent> events) {
		this.events = events.size() > MAX ? new ArrayList<>(events.subList(0, MAX)) : events;
	}

	public static void encode(HitSfxBatchPacket p, FriendlyByteBuf buf) {
		buf.writeVarInt(p.events.size());
		for (HitSfxEvent e : p.events) {
			buf.writeByte(e.kind.ordinal());
			buf.writeByte(e.material.ordinal());
			buf.writeByte(e.caliber.ordinal());
			buf.writeByte(e.origin);
			buf.writeByte(e.count());
			buf.writeDouble(e.x);
			buf.writeDouble(e.y);
			buf.writeDouble(e.z);
			buf.writeFloat(e.speed);
		}
	}

	public static HitSfxBatchPacket decode(FriendlyByteBuf buf) {
		int n = buf.readVarInt();
		if (n < 0 || n > MAX) throw new IllegalArgumentException("hitsfx batch size " + n);
		List<HitSfxEvent> list = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			HitSfxKind k = HitSfxKind.byId(buf.readUnsignedByte());
			HitSfxMaterial m = HitSfxMaterial.byId(buf.readUnsignedByte());
			HitSfxCaliber c = HitSfxCaliber.byId(buf.readUnsignedByte());
			int origin = buf.readUnsignedByte();
			int count = buf.readUnsignedByte();
			double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
			float speed = buf.readFloat();
			if (k != null && m != null && c != null) list.add(new HitSfxEvent(k, m, c, origin, count, x, y, z, speed));
		}
		return new HitSfxBatchPacket(list);
	}

	public static void handle(HitSfxBatchPacket p, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(
				"com.yourname.radaraddon.client.HitSfxClient", "receive", HitSfxBatchPacket.class, p));
		ctx.get().setPacketHandled(true);
	}
}
