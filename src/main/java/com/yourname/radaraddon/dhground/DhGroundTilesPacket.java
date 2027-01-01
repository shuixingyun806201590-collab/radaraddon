package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** S2C: tiles of rough ground a client asked for, and the world they are of (a client that has left it drops them). v2 (DH-B2-P2): each with its tier; v6: the loaded world's top colours (truth). */
public final class DhGroundTilesPacket {
	public static final int MOST = 8;
	/** The world's name, hashed ({@code dimension().location().hashCode()}). */
	public final int world;
	public final DhGroundTile[] tiles;

	public DhGroundTilesPacket(int world, DhGroundTile[] tiles) {
		this.world = world;
		this.tiles = tiles;
	}

	public static void encode(DhGroundTilesPacket m, FriendlyByteBuf b) {
		// (v7: the layout's number first: a later layout is skipped, never read as this one)
		b.writeByte(DhGroundNetwork.FORMAT);
		b.writeInt(m.world);
		int n = Math.min(MOST, m.tiles.length);
		b.writeByte(n);
		for (int i = 0; i < n; i++) {
			DhGroundTile t = m.tiles[i];
			b.writeByte(t.tier);
			b.writeVarInt(t.tx);
			b.writeVarInt(t.tz);
			b.writeShort(t.sea);
			b.writeShort(t.floor);
			for (short h : t.heights) b.writeShort(h);
			for (short k : t.biomes) b.writeShort(k);
			b.writeShort(DhGroundColours.layout(t));
			if (t.colours != null) {
				for (short k : t.palette) b.writeShort(k);
				b.writeBytes(t.colours);
				// v6 (FAR-MESH truth, Fable 11-24): none, or a byte a sample (0 none, 1 map colour, 2 leaves) and 3 bytes of colour after a 1
				if (t.truth == null) b.writeByte(0);
				else {
					b.writeByte(1);
					for (int v : t.truth) {
						int kind = v >>> 24;
						b.writeByte(kind);
						if (kind == 1) b.writeMedium(v & 0xFFFFFF);
					}
				}
			}
			// v7 (corner sampling, 11-25): none, or 1 and the corners' heights, each as its difference from the cells' mean about it
			// (a signed byte where it fits, else -128 and the short; mostly small: about 90 bytes a tile against 162 raw)
			if (t.corners == null) b.writeByte(0);
			else {
				b.writeByte(1);
				for (int ci = -1; ci <= DhGroundTile.N + 1; ci++) for (int cj = -1; cj <= DhGroundTile.N + 1; cj++) {
					int d = t.corner(ci, cj) - predict(t.heights, ci, cj);
					if (d > -128 && d < 128) b.writeByte(d);
					else {
						b.writeByte(-128);
						b.writeShort(t.corner(ci, cj));
					}
				}
				// v8 (FM2-1b adaptive cells, 11-25): none, or 1 and the split flags and fine samples (DhGroundFine.write)
				if (t.fine == null) b.writeByte(0);
				else {
					b.writeByte(1);
					try {
						DhGroundFine.write(new io.netty.buffer.ByteBufOutputStream(b), t);
					} catch (java.io.IOException e) {
						throw new java.io.UncheckedIOException(e);
					}
				}
			}
			try {
				DhGroundWater.write(new io.netty.buffer.ByteBufOutputStream(b), t);
			} catch (java.io.IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		}
	}

	public static DhGroundTilesPacket decode(FriendlyByteBuf b) {
		int format = b.readUnsignedByte();
		if (format != DhGroundNetwork.FORMAT && !DhGroundNetwork.sameFormat(format, "tiles")) {
			b.skipBytes(b.readableBytes());
			return new DhGroundTilesPacket(0, new DhGroundTile[0]);
		}
		int world = b.readInt(), n = b.readUnsignedByte();
		if (n > MOST) throw new IllegalArgumentException("rough ground tiles sent " + n);
		DhGroundTile[] tiles = new DhGroundTile[n];
		for (int i = 0; i < n; i++) {
			int tier = b.readUnsignedByte(), tx = b.readVarInt(), tz = b.readVarInt();
			if (tier >= DhGroundTile.TIERS) throw new IllegalArgumentException("rough ground tier " + tier);
			short sea = b.readShort(), floor = b.readShort();
			short[] heights = new short[DhGroundTile.LATTICE * DhGroundTile.LATTICE], biomes = new short[DhGroundTile.N * DhGroundTile.N];
			for (int k = 0; k < heights.length; k++) heights[k] = b.readShort();
			for (int k = 0; k < biomes.length; k++) biomes[k] = b.readShort();
			int layout = b.readUnsignedShort(), pal = DhGroundColours.paletteSize(layout);
			short[] palette = null;
			byte[] colours = null;
			if (pal >= 0) {
				if (pal > DhGroundColours.PALETTE) throw new IllegalArgumentException("rough ground palette " + pal);
				palette = new short[pal];
				for (int k = 0; k < pal; k++) palette[k] = b.readShort();
				colours = new byte[DhGroundColours.bytes(layout)];
				b.readBytes(colours);
			}
			int[] truth = null;
			if (colours != null && b.readUnsignedByte() == 1) {
				truth = new int[DhGroundColours.SIDE * DhGroundColours.SIDE];
				for (int k = 0; k < truth.length; k++) {
					int kind = b.readUnsignedByte();
					if (kind > 2) throw new IllegalArgumentException("rough ground truth " + kind);
					truth[k] = kind == 0 ? 0 : kind == 2 ? DhGroundTile.TRUTH_LEAVES : DhGroundTile.TRUTH_RGB | b.readUnsignedMedium();
				}
			}
			short[] corners = null;
			if (b.readUnsignedByte() == 1) {
				corners = new short[DhGroundTile.CORNERS * DhGroundTile.CORNERS];
				for (int ci = -1; ci <= DhGroundTile.N + 1; ci++) for (int cj = -1; cj <= DhGroundTile.N + 1; cj++) {
					int d = b.readByte();
					corners[(ci + 1) * DhGroundTile.CORNERS + cj + 1] = d == -128 ? b.readShort() : (short) (predict(heights, ci, cj) + d);
				}
			}
			tiles[i] = new DhGroundTile(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners);
			if (corners != null && b.readUnsignedByte() == 1) {
				try {
					tiles[i] = tiles[i].withFine(DhGroundFine.read(new io.netty.buffer.ByteBufInputStream(b), tiles[i]));
				} catch (java.io.IOException e) {
					throw new IllegalArgumentException("rough ground fine samples", e);
				}
			}
			try {
				tiles[i] = DhGroundWater.read(new io.netty.buffer.ByteBufInputStream(b), tiles[i]);
			} catch (java.io.IOException e) {
				throw new IllegalArgumentException("rough ground water samples", e);
			}
		}
		return new DhGroundTilesPacket(world, tiles);
	}

	/** The rounded mean of the cells with ground about corner (ci, cj) (0 with none): what a corner is sent as a difference from. */
	static int predict(short[] heights, int ci, int cj) {
		int sum = 0, n = 0;
		// (the ring's corners -1 and N + 1: the cells within the tile's own ring, -1 to N)
		for (int a = Math.max(-1, ci - 1); a <= Math.min(DhGroundTile.N, ci); a++) for (int c = Math.max(-1, cj - 1); c <= Math.min(DhGroundTile.N, cj); c++) {
			short h = heights[DhGroundTile.at(a, c)];
			if (h == DhGroundTile.NONE) continue;
			sum += h;
			n++;
		}
		return n == 0 ? 0 : Math.round(sum / (float) n);
	}

	public static void handle(DhGroundTilesPacket m, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(DhGroundNetwork.CLIENT_HOOKS, "tiles", DhGroundTilesPacket.class, m));
		ctx.get().setPacketHandled(true);
	}
}

