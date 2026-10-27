package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.vehicle.catapult.CatapultHud;
import com.yourname.radaraddon.vehicle.catapult.EmalsControllerBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S（弹射器通道协议 2）：弹射器 / 尾钩操作。
 * <ul>
 *   <li>{@link #SOURCE_CONSOLE}：pos = 控制台方块；action = {@link EmalsControllerBlockEntity} 的 ACT_*；玩家须在控制台 8 m 内（船上按世界坐标）。</li>
 *   <li>{@link #SOURCE_HUD}：pos = 机载雷达控制台；action = {@link CatapultHud} 的 HUD_*；操作的是这台雷达所在飞机挂着 / 停在挂钩区里的弹射器，
 *       雷达查找与"在旁边"判定同 {@code SetAirborneModePacket}；{@code HUD_HOOK}（协议 2）= 放下 / 收起本机尾钩。</li>
 * </ul>
 */
public final class CatapultActionPacket {
	public static final int SOURCE_CONSOLE = 0, SOURCE_HUD = 1;
	private static final double CONSOLE_RANGE = 8.0;

	public final BlockPos pos;
	public final int source, action;

	public CatapultActionPacket(BlockPos pos, int source, int action) {
		this.pos = pos;
		this.source = source;
		this.action = action;
	}

	public static void encode(CatapultActionPacket p, FriendlyByteBuf buf) {
		buf.writeBlockPos(p.pos);
		buf.writeByte(p.source);
		buf.writeByte(p.action);
	}

	public static CatapultActionPacket decode(FriendlyByteBuf buf) {
		return new CatapultActionPacket(buf.readBlockPos(), buf.readUnsignedByte(), buf.readUnsignedByte());
	}

	public static void handle(CatapultActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null || pkt.pos == null) return;
			if (pkt.source == SOURCE_CONSOLE) {
				BlockEntity be = ExistingBlockEntities.get(sender.serverLevel(), pkt.pos);
				if (be instanceof EmalsControllerBlockEntity console && NetworkGuards.requireNearBlock(sender, pkt.pos, CONSOLE_RANGE)) {
					console.act(pkt.action, sender);
				}
			} else if (pkt.source == SOURCE_HUD) {
				BlockEntity be = ExistingBlockEntities.radarAction(sender, pkt.pos);
				if (!(be instanceof AirborneRadarBlockEntity)) {
					AirborneRadarBlockEntity held = AirborneRadarBlockEntity.heldFor(sender.getUUID());
					if (held != null) be = held;
				}
				boolean held = be instanceof AirborneRadarBlockEntity radar && radar == AirborneRadarBlockEntity.heldFor(sender.getUUID());
				if (be instanceof AirborneRadarBlockEntity && (held || ExistingBlockEntities.radarActionNear(sender, pkt.pos, be))) {
					CatapultHud.action(sender, be, pkt.action);
				}
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
