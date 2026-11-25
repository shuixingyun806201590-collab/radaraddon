package com.yourname.radaraddon.dhground;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** C2S: the tiles of rough ground a client would like, in the world it is in. The server answers what it sees fit ({@link DhGroundServer#asked}). v2 (DH-B2-P2): each with its tier. v3 (FAR-MESH): whether colour codes are wanted (only the mesh draws them; the boxes are not to wait for them), the top bit of the count. */
public final class DhGroundAskPacket {
	public static final int MOST = 48;
	/** {@link DhGroundTile#key} each. */
	public final long[] tiles;
	public final boolean colours;
	/**
	 * v4 (with colours only, round 8): the client's camera and its way (blocks a second): where the mesh is about, for the tiles
	 * made ahead (DhGroundAhead); the player's own place is not that (a bench, or a camera away from the player).
	 */
	public final double camX, camY, camZ, wayX, wayZ;

	public DhGroundAskPacket(long[] tiles, boolean colours) {
		this(tiles, colours, 0, 0, 0, 0, 0);
	}

	public DhGroundAskPacket(long[] tiles, boolean colours, double camX, double camY, double camZ, double wayX, double wayZ) {
		this.tiles = tiles;
		this.colours = colours;
		this.camX = camX;
		this.camY = camY;
		this.camZ = camZ;
		this.wayX = wayX;
		this.wayZ = wayZ;
	}

	public static void encode(DhGroundAskPacket m, FriendlyByteBuf b) {
		b.writeByte(DhGroundNetwork.FORMAT);
		int n = Math.min(MOST, m.tiles.length);
		b.writeByte(n | (m.colours ? 0x80 : 0));
		if (m.colours) {
			b.writeDouble(m.camX);
			b.writeFloat((float) m.camY);
			b.writeDouble(m.camZ);
			b.writeFloat((float) m.wayX);
			b.writeFloat((float) m.wayZ);
		}
		for (int i = 0; i < n; i++) {
			b.writeByte(DhGroundTile.keyTier(m.tiles[i]));
			b.writeVarInt(DhGroundTile.keyX(m.tiles[i]));
			b.writeVarInt(DhGroundTile.keyZ(m.tiles[i]));
		}
	}

	public static DhGroundAskPacket decode(FriendlyByteBuf b) {
		if (!DhGroundNetwork.sameFormat(b.readUnsignedByte(), "asks")) {
			b.skipBytes(b.readableBytes());
			return new DhGroundAskPacket(new long[0], false);
		}
		int head = b.readUnsignedByte(), n = head & 0x7F;
		boolean colours = (head & 0x80) != 0;
		double cx = 0, cy = 0, cz = 0, vx = 0, vz = 0;
		if (colours) {
			cx = b.readDouble();
			cy = b.readFloat();
			cz = b.readDouble();
			vx = b.readFloat();
			vz = b.readFloat();
			// (not trusted: checked where used, DhGroundAhead.trusted; not a number here is no camera told, not a broken packet)
			if (!Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(cz) || !Double.isFinite(vx) || !Double.isFinite(vz)) cx = cy = cz = vx = vz = Double.NaN;
		}
		if (n > MOST) throw new IllegalArgumentException("rough ground tiles asked " + n);
		long[] tiles = new long[n];
		for (int i = 0; i < n; i++) {
			int tier = b.readUnsignedByte(), x = b.readVarInt(), z = b.readVarInt();
			if (tier >= DhGroundTile.TIERS) throw new IllegalArgumentException("rough ground tier " + tier);
			tiles[i] = DhGroundTile.key(tier, x, z);
		}
		return new DhGroundAskPacket(tiles, colours, cx, cy, cz, vx, vz);
	}

	public static void handle(DhGroundAskPacket m, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer p = ctx.get().getSender();
			// (none: a layout this side cannot read, skipped; not to be taken as an ask without colours)
			if (p != null && m.tiles.length > 0) DhGroundServer.asked(p, m.tiles, m.colours, m);
		});
		ctx.get().setPacketHandled(true);
	}
}
