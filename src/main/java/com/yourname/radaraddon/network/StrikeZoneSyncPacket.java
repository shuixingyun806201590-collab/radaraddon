package com.yourname.radaraddon.network;

import com.yourname.radaraddon.strike.BomberRaidSnap;
import com.yourname.radaraddon.strike.StrikeZoneSnap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/** 炸战区 GPS 叠层。协议 353 起末尾附轰炸机编队（主通道不能再加第 257 个包）。顶层类。 */
public final class StrikeZoneSyncPacket {

	public final StrikeZoneSnap snap;
	public final List<StrikeZoneSnap> snaps;
	public final BomberRaidSnap raid;

	public StrikeZoneSyncPacket(StrikeZoneSnap snap) {
		this(snap == null || !snap.active ? List.of() : List.of(snap), BomberRaidSnap.inactive());
	}

	public StrikeZoneSyncPacket(List<StrikeZoneSnap> snaps) {
		this(snaps, BomberRaidSnap.inactive());
	}

	public StrikeZoneSyncPacket(List<StrikeZoneSnap> snaps, BomberRaidSnap raid) {
		List<StrikeZoneSnap> copy = new ArrayList<>();
		if (snaps != null) {
			for (StrikeZoneSnap s : snaps) {
				if (s != null && s.active && copy.size() < 4) {
					copy.add(s);
				}
			}
		}
		this.snaps = Collections.unmodifiableList(copy);
		this.snap = this.snaps.isEmpty() ? StrikeZoneSnap.inactive() : this.snaps.get(0);
		this.raid = raid == null ? BomberRaidSnap.inactive() : raid;
	}

	public static void encode(StrikeZoneSyncPacket pkt, FriendlyByteBuf buf) {
		List<StrikeZoneSnap> list = pkt == null || pkt.snaps == null ? List.of() : pkt.snaps;
		int n = Math.min(4, list.size());
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			StrikeZoneSnap s = list.get(i);
			if (s == null) {
				s = StrikeZoneSnap.inactive();
			}
			buf.writeVarInt(Math.max(0, s.id));
			buf.writeDouble(s.x);
			buf.writeDouble(s.y);
			buf.writeDouble(s.z);
			buf.writeFloat(s.radius);
			buf.writeFloat(s.hp);
			buf.writeFloat(s.maxHp);
			buf.writeVarInt(Math.max(0, s.remainSec));
		}
		BomberRaidSnap r = pkt == null || pkt.raid == null ? BomberRaidSnap.inactive() : pkt.raid;
		boolean on = r.active && r.count > 0;
		buf.writeBoolean(on);
		if (!on) {
			return;
		}
		buf.writeBoolean(r.live);
		buf.writeFloat(r.heading);
		int m = Math.max(0, Math.min(BomberRaidSnap.MAX, r.count));
		buf.writeVarInt(m);
		for (int i = 0; i < m; i++) {
			buf.writeDouble(r.x[i]);
			buf.writeDouble(r.y[i]);
			buf.writeDouble(r.z[i]);
		}
	}

	public static StrikeZoneSyncPacket decode(FriendlyByteBuf buf) {
		int n = Math.max(0, Math.min(4, buf.readVarInt()));
		List<StrikeZoneSnap> list = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			StrikeZoneSnap s = new StrikeZoneSnap();
			s.active = true;
			s.id = buf.readVarInt();
			s.x = buf.readDouble();
			s.y = buf.readDouble();
			s.z = buf.readDouble();
			s.radius = buf.readFloat();
			s.hp = buf.readFloat();
			s.maxHp = buf.readFloat();
			s.remainSec = buf.readVarInt();
			list.add(s);
		}
		BomberRaidSnap raid = BomberRaidSnap.inactive();
		if (buf.isReadable()) {
			boolean on = buf.readBoolean();
			if (on) {
				raid.active = true;
				raid.live = buf.readBoolean();
				raid.heading = buf.readFloat();
				int m = Math.max(0, Math.min(BomberRaidSnap.MAX, buf.readVarInt()));
				raid.count = m;
				for (int i = 0; i < m; i++) {
					raid.x[i] = buf.readDouble();
					raid.y[i] = buf.readDouble();
					raid.z[i] = buf.readDouble();
				}
			}
		}
		return new StrikeZoneSyncPacket(list, raid);
	}

	public static void handle(StrikeZoneSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("strikeZone", StrikeZoneSyncPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
