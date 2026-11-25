package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C (dh_ground v8, message 2; FM2-1b): true columns (L0) of a world: x, z, the ground's top block, the water's top
 * (DhGroundSurfaceRule.NO_WATER as Short.MIN_VALUE: none), flags (DhGroundSurfaceRule.F_*). The client lays them into every tile
 * that has them as a sample (DhGroundTruthApply, from L0).
 */
public final class DhGroundTruthPacket {
	public static final int MOST = 256;
	public final int world;
	public final int[] x, z, ground, water, flags;

	public DhGroundTruthPacket(int world, int[] x, int[] z, int[] ground, int[] water, int[] flags) {
		this.world = world;
		this.x = x;
		this.z = z;
		this.ground = ground;
		this.water = water;
		this.flags = flags;
	}

	public int size() {
		return x.length;
	}

	public static void encode(DhGroundTruthPacket m, FriendlyByteBuf b) {
		b.writeByte(DhGroundNetwork.FORMAT);
		b.writeInt(m.world);
		int n = Math.min(MOST, m.size());
		b.writeShort(n);
		for (int i = 0; i < n; i++) {
			b.writeVarInt(m.x[i]);
			b.writeVarInt(m.z[i]);
			b.writeShort(m.ground[i]);
			b.writeShort(m.water[i] == DhGroundSurfaceRule.NO_WATER ? Short.MIN_VALUE : m.water[i]);
			b.writeByte(m.flags[i]);
		}
	}

	public static DhGroundTruthPacket decode(FriendlyByteBuf b) {
		if (!DhGroundNetwork.sameFormat(b.readUnsignedByte(), "true columns")) {
			b.skipBytes(b.readableBytes());
			return new DhGroundTruthPacket(0, new int[0], new int[0], new int[0], new int[0], new int[0]);
		}
		int world = b.readInt(), n = b.readUnsignedShort();
		if (n > MOST) throw new IllegalArgumentException("rough ground true columns " + n);
		int[] x = new int[n], z = new int[n], g = new int[n], w = new int[n], f = new int[n];
		for (int i = 0; i < n; i++) {
			x[i] = b.readVarInt();
			z[i] = b.readVarInt();
			g[i] = b.readShort();
			int wv = b.readShort();
			w[i] = wv == Short.MIN_VALUE ? DhGroundSurfaceRule.NO_WATER : wv;
			f[i] = b.readUnsignedByte();
		}
		return new DhGroundTruthPacket(world, x, z, g, w, f);
	}

	public static void handle(DhGroundTruthPacket m, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			if (m.size() > 0) com.yourname.radaraddon.network.SafeClientDispatch.run(DhGroundNetwork.CLIENT_HOOKS, "truth", DhGroundTruthPacket.class, m);
		});
		ctx.get().setPacketHandled(true);
	}
}
