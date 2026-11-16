package com.yourname.radaraddon.airc.game;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * AIRC-3, channel radaraddon:airc, message 0 (server to client): the water in one ship's pools and the flow through its
 * openings. The pools are named by their numbers in the cut of the hull, which both sides make from the same blocks; the
 * signature says which cut the numbers belong to, and a client whose own cut differs waits until it has the same.
 */
public final class AircWaterPacket {
	static final int MAX_ENTRIES = 4096;
	public final long shipId;
	public final int signature;
	public final int[] pool;
	public final float[] water;
	public final int[] portal;
	public final float[] flow;
	/** Per flowing opening: bit 0 gas bubbles from a to b, bit 1 from b to a. */
	public final byte[] gas;

	public AircWaterPacket(long shipId, int signature, int[] pool, float[] water, int[] portal, float[] flow, byte[] gas) {
		this.shipId = shipId;
		this.signature = signature;
		this.pool = pool;
		this.water = water;
		this.portal = portal;
		this.flow = flow;
		this.gas = gas;
	}

	public static void encode(AircWaterPacket p, FriendlyByteBuf buf) {
		buf.writeLong(p.shipId);
		buf.writeInt(p.signature);
		buf.writeVarInt(p.pool.length);
		for (int i = 0; i < p.pool.length; i++) {
			buf.writeVarInt(p.pool[i]);
			buf.writeFloat(p.water[i]);
		}
		buf.writeVarInt(p.portal.length);
		for (int i = 0; i < p.portal.length; i++) {
			buf.writeVarInt(p.portal[i]);
			buf.writeFloat(p.flow[i]);
			buf.writeByte(p.gas[i]);
		}
	}

	public static AircWaterPacket decode(FriendlyByteBuf buf) {
		long ship = buf.readLong();
		int signature = buf.readInt();
		int n = buf.readVarInt();
		if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("airc pools " + n);
		int[] pool = new int[n];
		float[] water = new float[n];
		for (int i = 0; i < n; i++) {
			pool[i] = buf.readVarInt();
			water[i] = buf.readFloat();
		}
		int m = buf.readVarInt();
		if (m < 0 || m > MAX_ENTRIES) throw new IllegalArgumentException("airc openings " + m);
		int[] portal = new int[m];
		float[] flow = new float[m];
		byte[] gas = new byte[m];
		for (int i = 0; i < m; i++) {
			portal[i] = buf.readVarInt();
			flow[i] = buf.readFloat();
			gas[i] = buf.readByte();
		}
		return new AircWaterPacket(ship, signature, pool, water, portal, flow, gas);
	}

	public static void handle(AircWaterPacket p, Supplier<NetworkEvent.Context> ctx) {
		// no client class is touched here: the client's own tick takes it from the inbox
		AircInbox.put(p);
		ctx.get().setPacketHandled(true);
	}
}
