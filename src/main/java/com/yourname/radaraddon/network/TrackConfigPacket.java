package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vehicle.wheel.TrackAdjust;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackHydroControl;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * TR-3 履带悬挂界面（C2S，{@link TrackNetwork} 编号 0）：pos = 打开界面时点的那格（服务端按它找整排）。
 * <ul>
 *   <li>{@link #OP_CHANNEL}：第 a 格（0 = 车头格）对通道 b 的响应设成 c（−1 / 0 / 1）；</li>
 *   <li>{@link #OP_PATTERN}：通道 b 整排套用 c（0 清空 / 1 全升 / 2 全降 / 3 前升后降 / 4 前降后升）；</li>
 *   <li>{@link #OP_END}：a = 0 诱导轮 / 1 主动轮，dy 挪 b、dz 挪 c px；{@link #OP_PRESET} 换外形；{@link #OP_SKIRT} 拆装侧裙；</li>
 *   <li>{@link #OP_LEVEL}：整排升高目标归零。</li>
 * </ul>
 */
public final class TrackConfigPacket {
	public static final int OP_CHANNEL = 0, OP_PATTERN = 1, OP_END = 2, OP_PRESET = 3, OP_SKIRT = 4, OP_LEVEL = 5;
	public static final int PAT_CLEAR = 0, PAT_ALL_UP = 1, PAT_ALL_DOWN = 2, PAT_PITCH_UP = 3, PAT_PITCH_DOWN = 4;
	private static final double RANGE = 8.0;

	public final BlockPos pos;
	public final int op, a, b, c;

	public TrackConfigPacket(BlockPos pos, int op, int a, int b, int c) {
		this.pos = pos;
		this.op = op;
		this.a = a;
		this.b = b;
		this.c = c;
	}

	public static void encode(TrackConfigPacket p, FriendlyByteBuf buf) {
		buf.writeBlockPos(p.pos);
		buf.writeByte(p.op);
		buf.writeVarInt(p.a);
		buf.writeVarInt(p.b);
		buf.writeVarInt(p.c);
	}

	public static TrackConfigPacket decode(FriendlyByteBuf buf) {
		return new TrackConfigPacket(buf.readBlockPos(), buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
	}

	public static void handle(TrackConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null || pkt.pos == null) return;
			ServerLevel level = sender.serverLevel();
			if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !NetworkGuards.requireNearBlock(sender, pkt.pos, RANGE)) return;
			if (!(ExistingBlockEntities.get(level, pkt.pos) instanceof TrackBlockEntity)) return;
			apply(level, pkt, sender);
		});
		ctx.get().setPacketHandled(true);
	}

	private static void apply(ServerLevel level, TrackConfigPacket pkt, ServerPlayer sender) {
		int n = TrackAdjust.rowSize(level, pkt.pos);
		if (pkt.op == OP_CHANNEL) {
			TrackBlockEntity t = TrackAdjust.rowCell(level, pkt.pos, pkt.a);
			if (t != null) t.setHydroChannel(pkt.b, pkt.c);
		} else if (pkt.op == OP_PATTERN) {
			if (pkt.b < 0 || pkt.b >= TrackHydroControl.CHANNELS) return;
			for (int i = 0; i < n; i++) {
				TrackBlockEntity t = TrackAdjust.rowCell(level, pkt.pos, i);
				if (t != null) t.setHydroChannel(pkt.b, pattern(pkt.c, i, n));
			}
		} else if (pkt.op == OP_END) {
			int ddy = Math.max(-4, Math.min(4, pkt.b)), ddz = Math.max(-4, Math.min(4, pkt.c));
			TrackAdjust.nudgeEnd(level, pkt.pos, pkt.a == 0, ddy, ddz, sender);
		} else if (pkt.op == OP_PRESET) {
			TrackAdjust.nextPreset(level, pkt.pos, sender);
		} else if (pkt.op == OP_SKIRT) {
			TrackAdjust.flipSkirt(level, pkt.pos, sender);
		} else if (pkt.op == OP_LEVEL) {
			for (int i = 0; i < n; i++) {
				TrackBlockEntity t = TrackAdjust.rowCell(level, pkt.pos, i);
				if (t != null) t.setHydroTarget(0.0);
			}
		}
	}

	/** 整排套用：第 i 格（0 = 车头）在 n 格里的响应；奇数格时正中那格不动。 */
	static int pattern(int pat, int i, int n) {
		double mid = (n - 1) / 2.0;
		int frontHalf = i < mid ? 1 : i > mid ? -1 : 0;
		if (pat == PAT_ALL_UP) return 1;
		if (pat == PAT_ALL_DOWN) return -1;
		if (pat == PAT_PITCH_UP) return frontHalf;
		if (pat == PAT_PITCH_DOWN) return -frontHalf;
		return 0;
	}
}
