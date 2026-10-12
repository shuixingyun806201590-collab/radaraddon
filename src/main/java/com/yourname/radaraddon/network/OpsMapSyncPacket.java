package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ops.ServerOpsControl;
import com.yourname.radaraddon.ops.ServerOpsSavedData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** S2C：运维 GPS 开关与热点/刷怪状态。非 OP 只收到 allowed=false。 */
public final class OpsMapSyncPacket {

	public final boolean allowed;
	public final boolean open;
	public final int aiPct;
	public final int vanillaPct;
	public final boolean autoItems;
	public final boolean autoMobs;
	public final List<OpsMapHot> hot;

	public OpsMapSyncPacket(boolean allowed, boolean open, int aiPct, int vanillaPct,
			boolean autoItems, boolean autoMobs, List<OpsMapHot> hot) {
		this.allowed = allowed;
		this.open = open;
		this.aiPct = aiPct;
		this.vanillaPct = vanillaPct;
		this.autoItems = autoItems;
		this.autoMobs = autoMobs;
		this.hot = hot == null ? List.of() : hot;
	}

	public static OpsMapSyncPacket denied() {
		return new OpsMapSyncPacket(false, false, 100, 100, false, false, List.of());
	}

	public static OpsMapSyncPacket of(MinecraftServer server, boolean open, boolean allowed) {
		if (server == null || !allowed) return denied();
		ServerOpsSavedData d = ServerOpsControl.data(server);
		List<OpsMapHot> list = new ArrayList<>();
		list.addAll(ServerOpsControl.hotChunks());
		return new OpsMapSyncPacket(true, open, d.aiSpawnBoost, d.vanillaSpawnPercent,
				d.autoClearItems, d.autoClearMobs, list);
	}

	public static void encode(OpsMapSyncPacket p, FriendlyByteBuf buf) {
		buf.writeBoolean(p.allowed);
		buf.writeBoolean(p.open);
		buf.writeByte(p.aiPct);
		buf.writeByte(p.vanillaPct);
		buf.writeBoolean(p.autoItems);
		buf.writeBoolean(p.autoMobs);
		buf.writeVarInt(Math.min(32, p.hot.size()));
		int n = Math.min(32, p.hot.size());
		for (int i = 0; i < n; i++) {
			OpsMapHot h = p.hot.get(i);
			buf.writeInt(h.cx());
			buf.writeInt(h.cz());
			buf.writeVarInt(h.items());
			buf.writeVarInt(h.living());
			buf.writeVarInt(h.be());
			buf.writeVarInt(h.score());
		}
	}

	public static OpsMapSyncPacket decode(FriendlyByteBuf buf) {
		boolean allowed = buf.readBoolean();
		boolean open = buf.readBoolean();
		int ai = buf.readByte() & 0xFF;
		int va = buf.readByte() & 0xFF;
		boolean aiItems = buf.readBoolean();
		boolean aiMobs = buf.readBoolean();
		int n = buf.readVarInt();
		List<OpsMapHot> hot = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			hot.add(new OpsMapHot(buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt(), buf.readVarInt()));
		}
		return new OpsMapSyncPacket(allowed, open, ai, va, aiItems, aiMobs, hot);
	}

	public static void handle(OpsMapSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
				() -> () -> com.yourname.radaraddon.client.ops.OpsMapClient.onSync(p)));
		ctx.get().setPacketHandled(true);
	}
}
