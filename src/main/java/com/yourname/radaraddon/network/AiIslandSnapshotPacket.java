package com.yourname.radaraddon.network;

import com.yourname.radaraddon.island.AiIslandSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiIslandSnapshotPacket {
	public final boolean open;
	public final AiIslandSnapshot snapshot;

	public AiIslandSnapshotPacket(boolean open, AiIslandSnapshot snapshot) {
		this.open = open;
		this.snapshot = snapshot;
	}

	public static void encode(AiIslandSnapshotPacket pkt, FriendlyByteBuf buf) {
		buf.writeBoolean(pkt.open);
		pkt.snapshot.write(buf);
	}

	public static AiIslandSnapshotPacket decode(FriendlyByteBuf buf) {
		return new AiIslandSnapshotPacket(buf.readBoolean(), AiIslandSnapshot.read(buf));
	}

	public static void handle(AiIslandSnapshotPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> ClientGuiDispatch.call("aiIslandSnapshot", AiIslandSnapshotPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
