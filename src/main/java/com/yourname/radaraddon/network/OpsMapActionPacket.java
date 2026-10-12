package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ops.ServerOpsControl;
import com.yourname.radaraddon.ops.ServerOpsSavedData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：运维 GPS 请求打开 / 改刷怪 / 清理。 */
public final class OpsMapActionPacket {

	public enum Action {
		OPEN, CLOSE, SET_AI, SET_VANILLA, CLEAR_ITEMS, CLEAR_MOBS, TOGGLE_AUTO_ITEMS, TOGGLE_AUTO_MOBS
	}

	public final Action action;
	public final int value;

	public OpsMapActionPacket(Action action, int value) {
		this.action = action;
		this.value = value;
	}

	public static void encode(OpsMapActionPacket p, FriendlyByteBuf buf) {
		buf.writeEnum(p.action);
		buf.writeVarInt(p.value);
	}

	public static OpsMapActionPacket decode(FriendlyByteBuf buf) {
		return new OpsMapActionPacket(buf.readEnum(Action.class), buf.readVarInt());
	}

	public static void handle(OpsMapActionPacket p, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null) return;
			if (!ServerOpsControl.isOp(player)) {
				if (p.action == Action.OPEN) {
					RadarAddonNetwork.sendToClient(player, OpsMapSyncPacket.denied());
					player.displayClientMessage(Component.literal(
							"§c运维 GPS（J）仅 OP。机载火控 GPS 请从雷达屏幕进入。"), true);
				}
				return;
			}
			if (!(player.level() instanceof ServerLevel sl)) return;
			ServerOpsSavedData d = ServerOpsControl.data(player.getServer());
			switch (p.action) {
				case OPEN -> {
					ServerOpsControl.watchMap(player, true);
					ServerOpsControl.syncTo(player, true);
				}
				case CLOSE -> ServerOpsControl.watchMap(player, false);
				case SET_AI -> {
					d.aiSpawnBoost = com.yourname.radaraddon.ops.ServerOpsControl.setAiBoost(player.getServer(), p.value);
					player.displayClientMessage(Component.literal("§aTAOV AI 刷怪加速 " + d.aiSpawnBoost + "%"), true);
					ServerOpsControl.syncTo(player, false);
				}
				case SET_VANILLA -> {
					int v = ServerOpsControl.setVanillaPercent(player.getServer(), p.value);
					player.displayClientMessage(Component.literal("§a原版实体刷怪 " + v + "%"), true);
					ServerOpsControl.syncTo(player, false);
				}
				case CLEAR_ITEMS -> {
					int n = ServerOpsControl.clearItems(sl, d, true);
					player.displayClientMessage(Component.literal("§e已扫掉落 " + n + " → 回收站"), false);
					ServerOpsControl.syncTo(player, false);
				}
				case CLEAR_MOBS -> {
					int n = ServerOpsControl.clearFarMobs(sl, true);
					player.displayClientMessage(Component.literal("§e已清远离玩家的敌对实体 " + n), false);
					ServerOpsControl.syncTo(player, false);
				}
				case TOGGLE_AUTO_ITEMS -> {
					d.autoClearItems = !d.autoClearItems;
					d.setDirty();
					player.displayClientMessage(Component.literal(d.autoClearItems
							? "§a自动清掉落：开" : "§e自动清掉落：关"), true);
					ServerOpsControl.syncTo(player, false);
				}
				case TOGGLE_AUTO_MOBS -> {
					d.autoClearMobs = !d.autoClearMobs;
					d.setDirty();
					player.displayClientMessage(Component.literal(d.autoClearMobs
							? "§a自动清敌对：开（远离玩家）" : "§e自动清敌对：关"), true);
					ServerOpsControl.syncTo(player, false);
				}
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
