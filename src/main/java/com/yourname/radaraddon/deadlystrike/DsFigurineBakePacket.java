package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 手办表面格。每格是外壳方块和伪装材质在调色板里的下标。
 * 服务端切成小包，调色板只放在第一包。
 */
public final class DsFigurineBakePacket {

	public static final int PART = 480;
	public static final int PALETTE_MAX = 4096;

	public final BlockPos pos;
	public final long shipId;
	public final int gen;
	public final int part;
	public final int parts;
	public final int spanX;
	public final int spanY;
	public final int spanZ;
	public final int total;
	public final int offset;
	public final int n;
	public final short[] xs;
	public final short[] ys;
	public final short[] zs;
	public static final int CREW_MAX = 12;

	public final int[] shell;
	public final int[] mat;
	public final BlockState[] palette;
	public final int crew;
	public final long[] crewMost;
	public final long[] crewLeast;
	public final float[] crewX;
	public final float[] crewY;
	public final float[] crewZ;
	public final float[] crewYaw;

	public DsFigurineBakePacket(BlockPos pos, long shipId, int gen, int part, int parts,
			int spanX, int spanY, int spanZ, int total, int offset,
			short[] xs, short[] ys, short[] zs, int[] shell, int[] mat, BlockState[] palette, int n,
			int crew, long[] crewMost, long[] crewLeast, float[] crewX, float[] crewY, float[] crewZ, float[] crewYaw) {
		this.pos = pos;
		this.shipId = shipId;
		this.gen = gen;
		this.part = part;
		this.parts = parts;
		this.spanX = spanX;
		this.spanY = spanY;
		this.spanZ = spanZ;
		this.total = total;
		this.offset = offset;
		this.n = n;
		this.xs = xs;
		this.ys = ys;
		this.zs = zs;
		this.shell = shell;
		this.mat = mat;
		this.palette = palette == null ? new BlockState[0] : palette;
		this.crew = Math.max(0, Math.min(crew, CREW_MAX));
		this.crewMost = crewMost == null ? new long[0] : crewMost;
		this.crewLeast = crewLeast == null ? new long[0] : crewLeast;
		this.crewX = crewX == null ? new float[0] : crewX;
		this.crewY = crewY == null ? new float[0] : crewY;
		this.crewZ = crewZ == null ? new float[0] : crewZ;
		this.crewYaw = crewYaw == null ? new float[0] : crewYaw;
	}

	public static void encode(DsFigurineBakePacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeLong(pkt.shipId);
		buf.writeVarInt(pkt.gen);
		buf.writeVarInt(pkt.part);
		buf.writeVarInt(pkt.parts);
		buf.writeVarInt(pkt.spanX);
		buf.writeVarInt(pkt.spanY);
		buf.writeVarInt(pkt.spanZ);
		buf.writeVarInt(pkt.total);
		buf.writeVarInt(pkt.offset);
		int n = Math.max(0, Math.min(pkt.n, PART));
		buf.writeVarInt(n);
		int pal = pkt.part == 0 && pkt.palette != null ? Math.min(pkt.palette.length, PALETTE_MAX) : 0;
		buf.writeVarInt(pal);
		for (int i = 0; i < pal; i++) {
			buf.writeNbt(stateTag(pkt.palette[i]));
		}
		int crew = pkt.part == 0 ? Math.max(0, Math.min(pkt.crew, CREW_MAX)) : 0;
		buf.writeVarInt(crew);
		for (int i = 0; i < crew; i++) {
			buf.writeLong(pkt.crewMost != null && i < pkt.crewMost.length ? pkt.crewMost[i] : 0L);
			buf.writeLong(pkt.crewLeast != null && i < pkt.crewLeast.length ? pkt.crewLeast[i] : 0L);
			buf.writeFloat(pkt.crewX != null && i < pkt.crewX.length ? pkt.crewX[i] : 0f);
			buf.writeFloat(pkt.crewY != null && i < pkt.crewY.length ? pkt.crewY[i] : 0f);
			buf.writeFloat(pkt.crewZ != null && i < pkt.crewZ.length ? pkt.crewZ[i] : 0f);
			buf.writeFloat(pkt.crewYaw != null && i < pkt.crewYaw.length ? pkt.crewYaw[i] : 0f);
		}
		for (int i = 0; i < n; i++) {
			buf.writeShort(pkt.xs[i]);
			buf.writeShort(pkt.ys[i]);
			buf.writeShort(pkt.zs[i]);
			buf.writeShort(pkt.shell != null && i < pkt.shell.length ? pkt.shell[i] : 0);
			buf.writeShort(pkt.mat != null && i < pkt.mat.length ? pkt.mat[i] : 0);
		}
	}

	public static DsFigurineBakePacket decode(FriendlyByteBuf buf) {
		BlockPos pos = buf.readBlockPos();
		long shipId = buf.readLong();
		int gen = buf.readVarInt();
		int part = buf.readVarInt();
		int parts = buf.readVarInt();
		int spanX = buf.readVarInt();
		int spanY = buf.readVarInt();
		int spanZ = buf.readVarInt();
		int total = buf.readVarInt();
		int offset = buf.readVarInt();
		int wireN = buf.readVarInt();
		int n = wireN;
		if (n < 0 || n > PART || total < 0 || total > DsFigurineBake.MAX || offset < 0 || offset > total
				|| offset + n > total) {
			n = 0;
			total = 0;
			offset = 0;
		}
		int pal = buf.readVarInt();
		if (pal < 0 || pal > PALETTE_MAX) {
			pal = 0;
		}
		BlockState[] palette = new BlockState[pal];
		for (int i = 0; i < pal; i++) {
			palette[i] = readState(buf.readNbt());
		}
		int crew = buf.readVarInt();
		if (crew < 0 || crew > CREW_MAX) {
			crew = 0;
		}
		long[] crewMost = new long[crew];
		long[] crewLeast = new long[crew];
		float[] crewX = new float[crew];
		float[] crewY = new float[crew];
		float[] crewZ = new float[crew];
		float[] crewYaw = new float[crew];
		for (int i = 0; i < crew; i++) {
			crewMost[i] = buf.readLong();
			crewLeast[i] = buf.readLong();
			crewX[i] = buf.readFloat();
			crewY[i] = buf.readFloat();
			crewZ[i] = buf.readFloat();
			crewYaw[i] = buf.readFloat();
		}
		int take = n;
		if (wireN < 0 || wireN > PART) {
			wireN = take;
		}
		short[] xs = new short[take];
		short[] ys = new short[take];
		short[] zs = new short[take];
		int[] shell = new int[take];
		int[] mat = new int[take];
		for (int i = 0; i < wireN; i++) {
			short x = buf.readShort();
			short y = buf.readShort();
			short z = buf.readShort();
			int sh = buf.readShort() & 65535;
			int mt = buf.readShort() & 65535;
			if (i < take) {
				xs[i] = x;
				ys[i] = y;
				zs[i] = z;
				shell[i] = sh;
				mat[i] = mt;
			}
		}
		return new DsFigurineBakePacket(pos, shipId, gen, part, parts, spanX, spanY, spanZ, total, offset,
				xs, ys, zs, shell, mat, palette, n, crew, crewMost, crewLeast, crewX, crewY, crewZ, crewYaw);
	}

	public static void handle(DsFigurineBakePacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			if (ctx.get().getSender() != null) {
				return;
			}
			SafeClientDispatch.run(
					"com.yourname.radaraddon.client.DsFigurineClientHooks",
					"bake",
					DsFigurineBakePacket.class,
					pkt);
		});
		ctx.get().setPacketHandled(true);
	}

	private static CompoundTag stateTag(BlockState state) {
		try {
			BlockState st = state == null ? Blocks.AIR.defaultBlockState() : state;
			return NbtUtils.writeBlockState(st);
		} catch (Throwable ignored) {
			return NbtUtils.writeBlockState(Blocks.AIR.defaultBlockState());
		}
	}

	private static BlockState readState(CompoundTag tag) {
		if (tag == null) {
			return Blocks.AIR.defaultBlockState();
		}
		try {
			BlockState st = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
			return st == null ? Blocks.AIR.defaultBlockState() : st;
		} catch (Throwable ignored) {
			return Blocks.AIR.defaultBlockState();
		}
	}
}
