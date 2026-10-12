package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/** 程序库列表。S2C，走 ds_policy。 */
public final class DsLibraryListPacket {

	public static final int MAX = 192;

	public final BlockPos pos;
	public final long shipId;
	public final boolean airConsole;
	public final String currentName;
	public final String status;
	public final String sidecarName;
	public final CompoundTag sidecar;
	public final List<DsLibraryEntry> entries;

	public DsLibraryListPacket(BlockPos pos, long shipId, boolean airConsole, String currentName, String status,
			String sidecarName, CompoundTag sidecar, List<DsLibraryEntry> entries) {
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.shipId = shipId;
		this.airConsole = airConsole;
		this.currentName = currentName == null ? "" : currentName;
		this.status = status == null ? "" : status;
		this.sidecarName = sidecarName == null ? "" : sidecarName;
		this.sidecar = sidecar;
		this.entries = entries == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(entries));
	}

	public static void encode(DsLibraryListPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeLong(pkt.shipId);
		buf.writeBoolean(pkt.airConsole);
		buf.writeUtf(pkt.currentName, 48);
		buf.writeUtf(pkt.status, 200);
		buf.writeUtf(pkt.sidecarName, 48);
		buf.writeBoolean(pkt.sidecar != null);
		if (pkt.sidecar != null) {
			buf.writeNbt(pkt.sidecar);
		}
		int n = Math.min(pkt.entries.size(), MAX);
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			DsLibraryEntry e = pkt.entries.get(i);
			buf.writeUtf(e.name == null ? "" : e.name, 48);
			buf.writeBoolean(e.bomber);
			buf.writeBoolean(e.air);
			buf.writeLong(e.time);
			buf.writeByte(e.source);
			buf.writeLong(e.shipId);
			buf.writeUtf(e.note == null ? "" : e.note, 24);
		}
	}

	public static DsLibraryListPacket decode(FriendlyByteBuf buf) {
		BlockPos pos = buf.readBlockPos();
		long shipId = buf.readLong();
		boolean air = buf.readBoolean();
		String current = buf.readUtf(48);
		String status = buf.readUtf(200);
		String sidecarName = buf.readUtf(48);
		CompoundTag sidecar = buf.readBoolean() ? buf.readNbt() : null;
		int n = buf.readVarInt();
		if (n < 0 || n > MAX) {
			throw new IllegalArgumentException("ds library");
		}
		List<DsLibraryEntry> entries = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			DsLibraryEntry e = new DsLibraryEntry();
			e.name = buf.readUtf(48);
			e.bomber = buf.readBoolean();
			e.air = buf.readBoolean();
			e.time = buf.readLong();
			e.source = buf.readUnsignedByte();
			e.shipId = buf.readLong();
			e.note = buf.readUtf(24);
			entries.add(e);
		}
		return new DsLibraryListPacket(pos, shipId, air, current, status, sidecarName, sidecar, entries);
	}

	public static void handle(DsLibraryListPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run(
				"com.yourname.radaraddon.client.DsConsoleClientHooks",
				"openLibrary",
				DsLibraryListPacket.class,
				pkt));
		ctx.get().setPacketHandled(true);
	}
}
