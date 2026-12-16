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
	/** LIMB-10 (protocol 3): each limb's claw, where it goes (0 closed .. 1 open); NaN: none / not told. */
	public final float[] claws;
	/** LIMB-10 (protocol 3): what each limb's claw holds (LimbTentacleWheel HOLD_*: the driver's wheel offers by it). */
	public final byte[] held;
	/**
	 * LIMB-14 (protocol 7; user 11-19 「全都是直接瞬移的 不像是每个关节在运动」): each limb's joint speed (deg/s; NaN: the
	 * walker's default). The client used the sprint speed for every limb, so a tentacle's joints jumped onto each new
	 * target in a tick while the server's turned at the order's speed.
	 */
	public final float[] speeds;
	/**
	 * LIMB-14 (protocol 7): each limb's flags - {@link #CONTACT}: segments not held off blocks this tick. LIMB-14c: this server
	 * never sets it (every task is held off blocks, no arm let through); a client still honours it.
	 */
	public final byte[] flags;
	public final int[][] slides;
	public final byte[][] groups;
	public static final int CONTACT = 1;
    public static final byte FINAL_POSE = 2;

	public LimbJointsPacket(long[] bases, float[][] rows, float[] claws, byte[] held, float[] speeds, byte[] flags) {
		this.bases = bases;
		this.rows = rows;
		this.claws = claws;
		this.held = held;
		this.speeds = speeds;
		this.flags = flags;
		slides=new int[bases.length][];
		groups=new byte[bases.length][];
	}

	/** Server: the angles of the legs at {@code bases} to whoever tracks the chunk of {@code at}. */
	static void send(ServerLevel level, BlockPos at, long[] bases, double[][] angles) {
		send(level, at, bases, angles, null, null);
	}

	/** Server: as {@link #send(ServerLevel, BlockPos, long[], double[][])}, with each limb's claw and what it holds (null: none). */
	static void send(ServerLevel level, BlockPos at, long[] bases, double[][] angles, float[] claws, byte[] held) {
		send(level, at, bases, angles, claws, held, null, null);
	}

	/** Server: as above, with each limb's joint speed (deg/s; null / NaN: the walker's default). */
	static void send(ServerLevel level, BlockPos at, long[] bases, double[][] angles, float[] claws, byte[] held, float[] speeds, byte[] flags) {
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
		float[] c = new float[n];
		byte[] hd = new byte[n];
		float[] sp = new float[n];
		byte[] fl = new byte[n];
		for (int i = 0; i < n; i++) {
			c[i] = claws != null && i < claws.length ? claws[i] : Float.NaN;
			hd[i] = held != null && i < held.length ? held[i] : 0;
			sp[i] = speeds != null && i < speeds.length ? speeds[i] : Float.NaN;
			fl[i] = flags != null && i < flags.length ? flags[i] : 0;
		}
		var packet=new LimbJointsPacket(b,rows,c,hd,sp,fl);
		for (int i=0;i<n;i++) {
			BlockPos pos=BlockPos.of(b[i]);
			if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof LimbBaseBlockEntity be && be.slide.sections>0) {
				packet.slides[i]=be.slide.snapshot();
				packet.groups[i]=be.slide.counts();
			}
		}
		LimbDriveNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(at)), packet);
	}

	public static void encode(LimbJointsPacket m, FriendlyByteBuf buf) {
		buf.writeVarInt(m.bases.length);
		for (int i = 0; i < m.bases.length; i++) {
			buf.writeLong(m.bases[i]);
			buf.writeVarInt(m.rows[i].length);
			for (float f : m.rows[i]) {
				buf.writeFloat(f);
			}
			buf.writeFloat(m.claws[i]);
			buf.writeByte(m.held[i]);
			buf.writeFloat(m.speeds[i]);
			buf.writeByte(m.flags[i]);
			if (m.groups[i]==null) buf.writeVarInt(0);
			else {
				buf.writeByteArray(m.groups[i]);
				for (int mm:m.slides[i]) buf.writeVarInt(mm);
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
		float[] claws = new float[n];
		byte[] held = new byte[n];
		float[] speeds = new float[n];
		byte[] flags = new byte[n];
		var packet=new LimbJointsPacket(bases,rows,claws,held,speeds,flags);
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
			claws[i] = buf.readFloat();
			held[i] = buf.readByte();
			speeds[i] = buf.readFloat();
			flags[i] = buf.readByte();
			packet.groups[i]=buf.readByteArray(LimbChain.MAX_JOINTS-1);
			packet.slides[i]=new int[packet.groups[i].length];
			for(int j=0;j<packet.slides[i].length;j++) packet.slides[i][j]=buf.readVarInt();
		}
		return packet;
	}

	public static void handle(LimbJointsPacket m, Supplier<NetworkEvent.Context> ctx) {
		NetworkEvent.Context c = ctx.get();
		c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LimbJointsClient.apply(m)));
		c.setPacketHandled(true);
	}
}
