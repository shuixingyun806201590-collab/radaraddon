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

	public DhGroundAskPacket(long[] tiles, boolean colours) {
		this.tiles = tiles;
		this.colours = colours;
	}

	public static void encode(DhGroundAskPacket m, FriendlyByteBuf b) {
		int n = Math.min(MOST, m.tiles.length);
		b.writeByte(n | (m.colours ? 0x80 : 0));
		for (int i = 0; i < n; i++) {
			b.writeByte(DhGroundTile.keyTier(m.tiles[i]));
			b.writeVarInt(DhGroundTile.keyX(m.tiles[i]));
			b.writeVarInt(DhGroundTile.keyZ(m.tiles[i]));
		}
	}

	public static DhGroundAskPacket decode(FriendlyByteBuf b) {
		int head = b.readUnsignedByte(), n = head & 0x7F;
		if (n > MOST) throw new IllegalArgumentException("rough ground tiles asked " + n);
		long[] tiles = new long[n];
		for (int i = 0; i < n; i++) {
			int tier = b.readUnsignedByte(), x = b.readVarInt(), z = b.readVarInt();
			if (tier >= DhGroundTile.TIERS) throw new IllegalArgumentException("rough ground tier " + tier);
			tiles[i] = DhGroundTile.key(tier, x, z);
		}
		return new DhGroundAskPacket(tiles, (head & 0x80) != 0);
	}

	public static void handle(DhGroundAskPacket m, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer p = ctx.get().getSender();
			if (p != null) DhGroundServer.asked(p, m.tiles, m.colours);
		});
		ctx.get().setPacketHandled(true);
	}
}
