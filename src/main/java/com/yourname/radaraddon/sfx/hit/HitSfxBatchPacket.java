package com.yourname.radaraddon.sfx.hit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import com.yourname.radaraddon.vs2.ShipAnchorCodec;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * SFX-HIT-1: a batch of hit events for one player (radaraddon:hitsfx; at most {@link #MAX} per packet). Protocol 2 (VFX-HIT-1):
 * each event carries a TK-015 ship anchor ({@link ShipAnchorCodec}) and the quantised direction / normal ({@link HitVfxMath#q}).
 * Protocol 4: origin high bits carry the vehicle domain. The byte layout and legacy ordinals stay unchanged.
 * Protocol 3 (VFX-HIT-2): then the struck face (255 = unknown) and the back face distance ({@link HitVfxMath#qExit}).
 */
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
			buf.writeByte(e.taggedOrigin());
			buf.writeByte(e.count());
			ShipAnchorCodec.write(buf, new ShipAnchorPoint(e.shipId, e.lx, e.ly, e.lz, e.x, e.y, e.z));
			buf.writeFloat(e.speed);
			buf.writeByte(HitVfxMath.q(e.dx));
			buf.writeByte(HitVfxMath.q(e.dy));
			buf.writeByte(HitVfxMath.q(e.dz));
			buf.writeByte(HitVfxMath.q(e.nx));
			buf.writeByte(HitVfxMath.q(e.ny));
			buf.writeByte(HitVfxMath.q(e.nz));
			buf.writeByte(e.face >= 0 ? e.face : 255);
			buf.writeByte(HitVfxMath.qExit(e.exit));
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
			ShipAnchorPoint a = ShipAnchorCodec.read(buf);
			float speed = buf.readFloat();
			float dx = HitVfxMath.dq(buf.readByte()), dy = HitVfxMath.dq(buf.readByte()), dz = HitVfxMath.dq(buf.readByte());
			float nx = HitVfxMath.dq(buf.readByte()), ny = HitVfxMath.dq(buf.readByte()), nz = HitVfxMath.dq(buf.readByte());
			int face = buf.readUnsignedByte();
			double exit = HitVfxMath.dqExit(buf.readUnsignedByte());
			if (k != null && m != null && c != null && a.sane()) {
				list.add(new HitSfxEvent(k, m, c, origin, count, a.wx, a.wy, a.wz, speed, a.shipId, a.lx, a.ly, a.lz, dx, dy, dz, nx, ny, nz,
						face == 255 ? -1 : face, (float) exit));
			}
		}
		return new HitSfxBatchPacket(list);
	}

	public static void handle(HitSfxBatchPacket p, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> com.yourname.radaraddon.network.SafeClientDispatch.run(
				"com.yourname.radaraddon.client.HitSfxClient", "receive", HitSfxBatchPacket.class, p));
		ctx.get().setPacketHandled(true);
	}
}
