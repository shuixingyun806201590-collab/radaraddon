package com.yourname.radaraddon.deadlystrike;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 程序库操作。走 ds_policy 通道，不进主协议。 */
public final class DsLibraryActionPacket {

	public static final int LIST = 0;
	public static final int SAVE = 1;
	public static final int RENAME = 2;
	public static final int DELETE = 3;
	public static final int APPLY = 4;
	public static final int SET_DEFAULT = 5;
	public static final int OPEN_EDIT = 6;
	public static final int EXPORT_SHIP = 7;
	public static final int REGISTER_TAOV = 8;
	public static final int HOT_REFRESH = 9;
	public static final int REPLACE = 10;
	public static final int NEW = 11;
	public static final int SAVE_AS = 12;
	public static final int SPAWN = 13;
	public static final int SAVE_STAY = 14;

	public final BlockPos pos;
	public final int action;
	public final String name;
	public final String name2;
	public final boolean bomber;
	public final DsGraphProgram program;
	public final DsEngagePolicy policy;
	public final long shipId;

	public DsLibraryActionPacket(BlockPos pos, int action, String name, String name2, boolean bomber,
			DsGraphProgram program, DsEngagePolicy policy) {
		this(pos, action, name, name2, bomber, program, policy, 0L);
	}

	public DsLibraryActionPacket(BlockPos pos, int action, String name, String name2, boolean bomber,
			DsGraphProgram program, DsEngagePolicy policy, long shipId) {
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.action = action;
		this.name = name == null ? "" : name;
		this.name2 = name2 == null ? "" : name2;
		this.bomber = bomber;
		this.program = program;
		this.policy = policy;
		this.shipId = shipId;
	}

	public static DsLibraryActionPacket of(BlockPos pos, int action, String name) {
		return new DsLibraryActionPacket(pos, action, name, "", false, null, null, 0L);
	}

	public static DsLibraryActionPacket ofShip(BlockPos pos, int action, String name, long shipId) {
		return new DsLibraryActionPacket(pos, action, name, "", false, null, null, shipId);
	}

	public static void encode(DsLibraryActionPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeByte(pkt.action);
		buf.writeUtf(pkt.name, 48);
		buf.writeUtf(pkt.name2, 48);
		buf.writeBoolean(pkt.bomber);
		buf.writeLong(pkt.shipId);
		boolean has = pkt.program != null && !pkt.program.isEmpty();
		buf.writeBoolean(has);
		if (has) {
			pkt.program.write(buf);
			DsPolicySyncPacket.writePolicy(buf, pkt.policy);
		}
	}

	public static DsLibraryActionPacket decode(FriendlyByteBuf buf) {
		BlockPos pos = buf.readBlockPos();
		int action = buf.readUnsignedByte();
		String name = buf.readUtf(48);
		String name2 = buf.readUtf(48);
		boolean bomber = buf.readBoolean();
		long shipId = buf.readLong();
		DsGraphProgram program = null;
		DsEngagePolicy policy = null;
		if (buf.readBoolean()) {
			program = DsGraphProgram.read(buf);
			policy = DsPolicySyncPacket.readPolicy(buf);
		}
		return new DsLibraryActionPacket(pos, action, name, name2, bomber, program, policy, shipId);
	}

	public static void handle(DsLibraryActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) {
				DsLibraryOps.handle(sender, pkt);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
