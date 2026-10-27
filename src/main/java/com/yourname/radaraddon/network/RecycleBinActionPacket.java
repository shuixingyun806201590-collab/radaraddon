package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.RecycleBinSnapshot;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

public class RecycleBinActionPacket {

    public enum Action { REFRESH, DEPLOY, DELETE, TOGGLE_AUTO_RECLAIM, CLAIM_ITEM }

    public final Action action;
    public final UUID targetId;

    public RecycleBinActionPacket(Action action, UUID targetId) {
        this.action = action;
        this.targetId = targetId == null ? new UUID(0, 0) : targetId;
    }

    public static void encode(RecycleBinActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.action);
        buf.writeUUID(pkt.targetId);
    }

    public static RecycleBinActionPacket decode(FriendlyByteBuf buf) {
        return new RecycleBinActionPacket(buf.readEnum(Action.class), buf.readUUID());
    }

    public static void handle(RecycleBinActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            try {
                if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(player)
                        && pkt.action != Action.REFRESH && pkt.action != Action.TOGGLE_AUTO_RECLAIM
                        && pkt.action != Action.CLAIM_ITEM) {
                    player.displayClientMessage(Component.literal("§c对战中禁用回收站"), false);
                    com.yourname.radaraddon.debug.AgentDebugLog.op(
                            com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                            "RecycleBinActionPacket." + pkt.action, player, "§c对战中禁用回收站",
                            "{\"action\":\"" + pkt.action + "\"}");
                    return;
                }
                // 回收站平时对普通玩家开放；管理员关闭 /myship 时，放出/删除同样禁用
                if ((pkt.action == Action.DEPLOY || pkt.action == Action.DELETE)
                        && !com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.mayUse(player)) {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.DENY), false);
                    sync(player);
                    return;
                }
                if (pkt.action == Action.DEPLOY) {
                    com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.log(
                            "E",
                            "RecycleBinActionPacket.handle",
                            "server deploy",
                            "{\"id\":\"" + pkt.targetId
                                    + "\",\"playerY\":" + String.format(java.util.Locale.ROOT, "%.3f", player.getY())
                                    + ",\"dim\":\"" + player.serverLevel().dimension().location() + "\"}");
                }
                String msg = switch (pkt.action) {
                    case REFRESH -> null;
                    case DEPLOY -> ShipYardOps.adminDeployUnclaimed(player, pkt.targetId);
                    case DELETE -> ShipYardOps.adminDeleteUnclaimed(player, pkt.targetId);
                    case TOGGLE_AUTO_RECLAIM -> ShipYardOps.toggleAutoReclaimUnclaimed(player);
                    case CLAIM_ITEM -> com.yourname.radaraddon.ops.ServerOpsControl.claimSweepItem(player, pkt.targetId);
                };
                if (msg != null) {
                    player.displayClientMessage(Component.literal(msg), false);
                }
                if (pkt.action != Action.REFRESH) {
                    com.yourname.radaraddon.debug.AgentDebugLog.op(
                            com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                            "RecycleBinActionPacket." + pkt.action, player,
                            msg == null ? "§aok" : msg,
                            "{\"action\":\"" + pkt.action + "\",\"target\":\"" + pkt.targetId + "\"}");
                }
                sync(player);
            } catch (Throwable t) {
                com.yourname.radaraddon.debug.AgentDebugLog.error(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                        "RecycleBinActionPacket.handle", "UNCAUGHT",
                        String.valueOf(pkt.action) + " crashed", t,
                        com.yourname.radaraddon.debug.AgentDebugLog.playerJson(player));
            }
        });
        ctx.get().setPacketHandled(true);
    }

    public static void sync(ServerPlayer player) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new RecycleBinSyncPacket(RecycleBinSnapshot.build(player)));
    }

    public static void open(ServerPlayer player) {
        try {
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new RecycleBinOpenPacket(RecycleBinSnapshot.build(player)));
        } catch (Throwable t) {
            player.displayClientMessage(Component.literal(
                    "§c打开回收站失败: " + t.getClass().getSimpleName() + " — 请确认专用服与客户端 jar 一致"), false);
            t.printStackTrace();
        }
    }
}
