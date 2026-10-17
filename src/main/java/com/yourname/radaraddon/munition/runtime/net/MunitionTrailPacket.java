package com.yourname.radaraddon.munition.runtime.net;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Detached exhaust samples for missiles outside the client's loaded chunks. */
public record MunitionTrailPacket(ResourceLocation dimension, long tick, List<MunitionTrailHint> hints) {
	public static final int MAX = 64;

	public MunitionTrailPacket {
		hints = List.copyOf(hints);
		if (hints.size() > MAX) {
			throw new IllegalArgumentException("munition trail exceeds bound");
		}
	}

	public static void encode(MunitionTrailPacket p, FriendlyByteBuf b) {
		b.writeResourceLocation(p.dimension);
		b.writeLong(p.tick);
		b.writeVarInt(p.hints.size());
		for (MunitionTrailHint h : p.hints) {
			b.writeUUID(h.id());
			b.writeDouble(h.x());
			b.writeDouble(h.y());
			b.writeDouble(h.z());
			b.writeBoolean(h.powered());
		}
	}

	public static MunitionTrailPacket decode(FriendlyByteBuf b) {
		ResourceLocation dimension = b.readResourceLocation();
		long tick = b.readLong();
		int n = b.readVarInt();
		if (n < 0 || n > MAX) {
			throw new DecoderException("invalid munition trail count");
		}
		List<MunitionTrailHint> hints = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			MunitionTrailHint h = new MunitionTrailHint(b.readUUID(), b.readDouble(), b.readDouble(),
					b.readDouble(), b.readBoolean());
			if (!h.valid()) {
				throw new DecoderException("invalid munition trail hint");
			}
			hints.add(h);
		}
		return new MunitionTrailPacket(dimension, tick, hints);
	}

	public static void handle(MunitionTrailPacket p, Supplier<NetworkEvent.Context> context) {
		NetworkEvent.Context ctx = context.get();
		ctx.enqueueWork(() -> MunitionClientBridge.acceptTrail(p));
		ctx.setPacketHandled(true);
	}
}
