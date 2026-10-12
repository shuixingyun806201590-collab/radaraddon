package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：打开僚机战术俯视。顶层类，禁止塞进 Screen。 */
public class WingmanTacticalEnterPacket {
	public final BlockPos pos;

	public WingmanTacticalEnterPacket(BlockPos pos) {
		this.pos = pos;
	}

	public static void encode(WingmanTacticalEnterPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
	}

	public static WingmanTacticalEnterPacket decode(FriendlyByteBuf buf) {
		return new WingmanTacticalEnterPacket(buf.readBlockPos());
	}

	public static void handle(WingmanTacticalEnterPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("wingmanTacticalEnter", WingmanTacticalEnterPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}

	public static void applyClient(WingmanTacticalEnterPacket pkt) {
		com.yourname.radaraddon.client.WingmanTacticalCam.enter(pkt.pos);
	}
}
