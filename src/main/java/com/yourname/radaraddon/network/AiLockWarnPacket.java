package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ai.AiLockWarnSnap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiLockWarnPacket {
	public final BlockPos source;
	public final long shipId;
	public final boolean active;
	public final int lockLeft;
	public final int lockTotal;
	public final double cx;
	public final double cy;
	public final double cz;
	public final double dx;
	public final double dy;
	public final double dz;

	public AiLockWarnPacket(BlockPos source, long shipId, boolean active, int lockLeft, int lockTotal,
							double cx, double cy, double cz, double dx, double dy, double dz) {
		this.source = source == null ? BlockPos.ZERO : source.immutable();
		this.shipId = shipId;
		this.active = active;
		this.lockLeft = lockLeft;
		this.lockTotal = lockTotal;
		this.cx = cx;
		this.cy = cy;
		this.cz = cz;
		this.dx = dx;
		this.dy = dy;
		this.dz = dz;
	}

	public AiLockWarnSnap snap() {
		return new AiLockWarnSnap(source, shipId, active, lockLeft, lockTotal, cx, cy, cz, dx, dy, dz);
	}

	public static void encode(AiLockWarnPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.source);
		buf.writeLong(pkt.shipId);
		buf.writeBoolean(pkt.active);
		buf.writeVarInt(pkt.lockLeft);
		buf.writeVarInt(pkt.lockTotal);
		buf.writeDouble(pkt.cx);
		buf.writeDouble(pkt.cy);
		buf.writeDouble(pkt.cz);
		buf.writeFloat((float) pkt.dx);
		buf.writeFloat((float) pkt.dy);
		buf.writeFloat((float) pkt.dz);
	}

	public static AiLockWarnPacket decode(FriendlyByteBuf buf) {
		return new AiLockWarnPacket(
				buf.readBlockPos(),
				buf.readLong(),
				buf.readBoolean(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readDouble(),
				buf.readDouble(),
				buf.readDouble(),
				buf.readFloat(),
				buf.readFloat(),
				buf.readFloat());
	}

	public static void handle(AiLockWarnPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("aiLockWarn", AiLockWarnPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
