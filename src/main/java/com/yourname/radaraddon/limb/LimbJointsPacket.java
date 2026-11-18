package com.yourname.radaraddon.limb;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

/**
 * LIMB-7b: a walker on the new core's joint angles this tick (S2C, LimbDriveNetwork id 1): per leg its base position
 * and its servo rows (pitch, yaw per joint, degrees, as floats). Sent every server tick to the players tracking the
 * chunk of its first base (LimbCoreWalker); the client's bases follow them (LimbBaseBlockEntity#coreDrive through
 * LimbJointsClient). At most {@link #MAX_LEGS} legs of {@link #MAX_ROWS} rows (more: the packet is refused). Top-level class.
 */
public final class LimbJointsPacket {
	public static final int MAX_LEGS = 64, MAX_ROWS = 64;

	public final long[] bases;
	public final float[][] rows;

	public LimbJointsPacket(long[] bases, float[][] rows) {
		this.bases = bases;
		this.rows = rows;
	}

	/** Server: the angles of the legs at {@code bases} to whoever tracks the chunk of {@code at}. */
	static void send(ServerLevel level, BlockPos at, long[] bases, double[][] angles) {
		int n = Math.min(MAX_LEGS, bases.length);
		float[][] rows = new float[n][];
		for (int i = 0; i < n; i++) {
			int m = Math.min(MAX_ROWS, angles[i].length);
			rows[i] = new float[m];
			for (int j = 0; j < m; j++) {
				rows[i][j] = (float) angles[i][j];
			}
		}
		long[] b = java.util.Arrays.copyOf(bases, n);
		LimbDriveNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(at)), new LimbJointsPacket(b, rows));
	}

	public static void encode(LimbJointsPacket m, FriendlyByteBuf buf) {
		buf.writeVarInt(m.bases.length);
		for (int i = 0; i < m.bases.length; i++) {
			buf.writeLong(m.bases[i]);
			buf.writeVarInt(m.rows[i].length);
			for (float f : m.rows[i]) {
				buf.writeFloat(f);
			}
		}
	}

	public static LimbJointsPacket decode(FriendlyByteBuf buf) {
		int n = buf.readVarInt();
		if (n < 0 || n > MAX_LEGS) {
			throw new IllegalArgumentException("limb joints: " + n + " legs");
		}
		long[] bases = new long[n];
		float[][] rows = new float[n][];
		for (int i = 0; i < n; i++) {
			bases[i] = buf.readLong();
			int m = buf.readVarInt();
			if (m < 0 || m > MAX_ROWS) {
				throw new IllegalArgumentException("limb joints: " + m + " rows");
			}
			rows[i] = new float[m];
			for (int j = 0; j < m; j++) {
				rows[i][j] = buf.readFloat();
			}
		}
		return new LimbJointsPacket(bases, rows);
	}

	public static void handle(LimbJointsPacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LimbJointsClient.apply(m)));
		c.setPacketHandled(true);
	}
}
