package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.shipyard.BlueprintImportOps;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import com.yourname.radaraddon.shipyard.ShipYardSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

public class ShipYardActionPacket {

    public static final int OPEN_GUI = 1;

    public enum Action {
        REFRESH, CLAIM, UNBIND, STORE, RETRIEVE, ABANDON,
        ADD_PARTNER, REMOVE_PARTNER, LEAVE_SHARE,
        LIST_MARKET, UNLIST, BUY, WITHDRAW,
        ADMIN_DEPLOY_UNCLAIMED, ADMIN_DELETE_UNCLAIMED,
        RENAME, TRANSFER, GOTO_SHIP,
        INSURE_BUY, INSURE_CLAIM,
        EXPORT_BOUND
    }

    public final Action action;
    public final UUID targetId;
    public final String text;
    public final String text2;
    public final int number;

    public ShipYardActionPacket(Action action, UUID targetId, String text, String text2, int number) {
        this.action = action;
        this.targetId = targetId == null ? new UUID(0, 0) : targetId;
        this.text = text == null ? "" : text;
        this.text2 = text2 == null ? "" : text2;
        this.number = number;
    }

    public static void encode(ShipYardActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.action);
        buf.writeUUID(pkt.targetId);
        buf.writeUtf(pkt.text, 64);
        buf.writeUtf(pkt.text2, 120);
        buf.writeVarInt(pkt.number);
    }

    public static ShipYardActionPacket decode(FriendlyByteBuf buf) {
        return new ShipYardActionPacket(buf.readEnum(Action.class), buf.readUUID(),
                buf.readUtf(64), buf.readUtf(120), buf.readVarInt());
    }

    public static void handle(ShipYardActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            try {
                if (!com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.mayUse(player)) {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.DENY), false);
                    return;
                }
                if (pkt.action == Action.REFRESH && pkt.number == OPEN_GUI) {
                    if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(player)) {
                        player.displayClientMessage(Component.literal("§c对战中禁用船坞功能"), false);
                        com.yourname.radaraddon.debug.AgentDebugLog.op(
                                com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                                "ShipYardActionPacket.OPEN_GUI", player, "§c对战中禁用船坞功能",
                                "{\"action\":\"OPEN_GUI\"}");
                        return;
                    }
                    open(player);
                    return;
                }
                if (pkt.action == Action.STORE || pkt.action == Action.RETRIEVE) {
                    boolean local = player.server.isSingleplayer();
                    com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.log(
                            "F",
                            "ShipYardActionPacket.handle",
                            "server action",
                            "{\"action\":\"" + pkt.action
                                    + "\",\"singleplayer\":" + local
                                    + ",\"level\":\"" + player.serverLevel().dimension().location() + "\"}");
                }
                if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(player)
                        && pkt.action != Action.REFRESH) {
                    player.displayClientMessage(Component.literal("§c对战中禁用船坞功能"), false);
                    com.yourname.radaraddon.debug.AgentDebugLog.op(
                            com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                            "ShipYardActionPacket." + pkt.action, player, "§c对战中禁用船坞功能",
                            "{\"action\":\"" + pkt.action + "\"}");
                    return;
                }
                String msg = switch (pkt.action) {
                    case REFRESH -> null;
                    case CLAIM -> ShipYardOps.claimNearest(player);
                    case UNBIND -> ShipYardOps.unbind(player, ShipYardOps.parseShipId(pkt.text), false);
                    case STORE -> ShipYardOps.store(player, ShipYardOps.parseShipId(pkt.text));
                    case RETRIEVE -> ShipYardOps.retrieve(player, pkt.targetId);
                    case ABANDON -> ShipYardOps.abandonStored(player, pkt.targetId);
                    case ADD_PARTNER -> ShipYardOps.addPartner(player, pkt.text);
                    case REMOVE_PARTNER -> ShipYardOps.removePartner(player, pkt.text);
                    case LEAVE_SHARE -> ShipYardOps.leaveShare(player, pkt.text);
                    case LIST_MARKET -> ShipYardOps.listOnMarket(player, pkt.targetId, pkt.text, pkt.text2, pkt.number);
                    case UNLIST -> ShipYardOps.unlist(player, pkt.targetId);
                    case BUY -> ShipYardOps.buy(player, pkt.targetId);
                    case WITHDRAW -> ShipYardOps.withdraw(player);
                    case ADMIN_DEPLOY_UNCLAIMED -> {
                        if (!player.hasPermissions(3)) yield "§c权限不足";
                        yield ShipYardOps.adminDeployUnclaimed(player, pkt.targetId);
                    }
                    case ADMIN_DELETE_UNCLAIMED -> {
                        if (!player.hasPermissions(3)) yield "§c权限不足";
                        yield ShipYardOps.adminDeleteUnclaimed(player, pkt.targetId);
                    }
                    case RENAME -> ShipYardOps.renameShip(player, pkt.targetId, pkt.text, ShipYardOps.parseShipId(pkt.text2));
                    case TRANSFER -> ShipYardOps.transferStored(player, pkt.targetId, pkt.text);
                    case GOTO_SHIP -> ShipYardOps.gotoBoundShip(player, ShipYardOps.parseShipId(pkt.text));
                    case INSURE_BUY -> ShipYardOps.insureBuy(player, pkt.targetId);
                    case INSURE_CLAIM -> ShipYardOps.insureClaim(player);
                    case EXPORT_BOUND -> BlueprintImportOps.exportBound(player, ShipYardOps.parseShipId(pkt.text));
                };
                if (msg != null) {
                    player.displayClientMessage(Component.literal(msg), false);
                }
                if (pkt.action != Action.REFRESH) {
                    com.yourname.radaraddon.debug.AgentDebugLog.op(
                            com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                            "ShipYardActionPacket." + pkt.action, player,
                            msg == null ? "§aok" : msg,
                            "{\"action\":\"" + pkt.action
                                    + "\",\"target\":\"" + pkt.targetId
                                    + "\",\"text\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(pkt.text)
                                    + "\",\"n\":" + pkt.number + "}");
                }
                sync(player);
            } catch (Throwable t) {
                com.yourname.radaraddon.debug.AgentDebugLog.error(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                        "ShipYardActionPacket.handle", "UNCAUGHT",
                        String.valueOf(pkt.action) + " crashed", t,
                        com.yourname.radaraddon.debug.AgentDebugLog.playerJson(player));
                try {
                    player.displayClientMessage(Component.literal(
                            "§c船坞操作失败: " + t.getClass().getSimpleName()), false);
                } catch (Throwable ignored) {}
            }
        });
        ctx.get().setPacketHandled(true);
    }

    public static void sync(ServerPlayer player) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new ShipYardSyncPacket(ShipYardOps.buildSnapshot(player)));
    }

    public static void open(ServerPlayer player) {
        try {
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new ShipYardOpenPacket(ShipYardOps.buildSnapshot(player)));
        } catch (Throwable t) {
            String detail = t.getClass().getSimpleName();
            Throwable c = t.getCause();
            if (c != null && c.getMessage() != null && !c.getMessage().isBlank()) {
                detail += ": " + c.getMessage();
            } else if (t.getMessage() != null && !t.getMessage().isBlank()) {
                detail += ": " + t.getMessage();
            }
            player.displayClientMessage(Component.literal(
                    "§c打开船坞失败: " + detail + " — 请确认专用服与客户端 jar 版本一致并重启服务端"), false);
            RadarAddonMod.LOGGER.error("[ShipYard] open failed for {}", player.getGameProfile().getName(), t);
            com.yourname.radaraddon.debug.AgentDebugLog.error(
                    com.yourname.radaraddon.debug.AgentDebugLog.CAT_MYSHIP,
                    "ShipYardActionPacket.open", "NET_PROTOCOL", detail, t,
                    com.yourname.radaraddon.debug.AgentDebugLog.playerJson(player));
        }
    }
}
