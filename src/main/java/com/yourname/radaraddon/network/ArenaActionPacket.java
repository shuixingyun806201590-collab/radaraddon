package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.arena.ArenaRoom;
import com.yourname.radaraddon.arena.ArenaSide;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public class ArenaActionPacket {

    public enum Action {
        OPEN, REFRESH, JOIN_BLUE, JOIN_RED, JOIN_SPEC, LEAVE,
        READY, UNREADY, SELECT_SHIP, START, SURRENDER, DEV_SOLO,
        OPEN_MATCH_HUD, SPECTATE_TP, SPECTATE_TP_BLUE, SPECTATE_TP_RED,
        ADJUST_LOSE_HP,
        ADD_AI_BOT, REMOVE_BOT, TOGGLE_PVE
    }

    public final Action action;
    public final UUID shipId;
    public final int value;
    /** ADD_AI_BOT：示意图全名；其它可空 */
    public final String extra;

    public ArenaActionPacket(Action action, UUID shipId) {
        this(action, shipId, 0, "");
    }

    public ArenaActionPacket(Action action, UUID shipId, int value) {
        this(action, shipId, value, "");
    }

    public ArenaActionPacket(Action action, UUID shipId, int value, String extra) {
        this.action = action;
        this.shipId = shipId == null ? new UUID(0, 0) : shipId;
        this.value = value;
        this.extra = extra == null ? "" : extra;
    }

    public static void encode(ArenaActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.action);
        buf.writeUUID(pkt.shipId);
        buf.writeVarInt(pkt.value);
        buf.writeUtf(pkt.extra, 64);
    }

    public static ArenaActionPacket decode(FriendlyByteBuf buf) {
        return new ArenaActionPacket(buf.readEnum(Action.class), buf.readUUID(), buf.readVarInt(), buf.readUtf(64));
    }

    public static void handle(ArenaActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            String msg = switch (pkt.action) {
                case OPEN, REFRESH -> {
                    ArenaOps.openGui(player);
                    yield null;
                }
                case JOIN_BLUE -> ArenaOps.join(player, ArenaSide.BLUE);
                case JOIN_RED -> ArenaOps.join(player, ArenaSide.RED);
                case JOIN_SPEC -> ArenaOps.join(player, ArenaSide.SPEC);
                case LEAVE -> ArenaOps.leave(player);
                case READY -> ArenaOps.ready(player, true);
                case UNREADY -> ArenaOps.ready(player, false);
                case SELECT_SHIP -> ArenaOps.selectShip(player, pkt.shipId);
                case START -> ArenaOps.start(player);
                case SURRENDER -> ArenaOps.surrender(player);
                case OPEN_MATCH_HUD -> {
                    ArenaOps.openMatchHud(player);
                    yield null;
                }
                case SPECTATE_TP -> ArenaOps.spectateTp(player, pkt.shipId);
                case SPECTATE_TP_BLUE -> ArenaOps.spectateTpSide(player, ArenaSide.BLUE);
                case SPECTATE_TP_RED -> ArenaOps.spectateTpSide(player, ArenaSide.RED);
                case ADJUST_LOSE_HP -> ArenaOps.adjustLoseHp(player, pkt.value);
                case ADD_AI_BOT -> {
                    ArenaSide side = pkt.value == 1 ? ArenaSide.RED : ArenaSide.BLUE;
                    yield ArenaOps.addAiBot(player, side, pkt.extra);
                }
                case REMOVE_BOT -> ArenaOps.removeBot(player, pkt.shipId);
                case TOGGLE_PVE -> ArenaOps.setPveMode(player, !ArenaRoom.get().pveMode);
                case DEV_SOLO -> {
                    if (!ArenaOps.canUseDevTools(player)) {
                        yield "§c单人测试不可用：需 OP3 执行 /vsphys arena devmode on";
                    }
                    yield ArenaOps.devSolo(player);
                }
            };
            if (msg != null) {
                player.displayClientMessage(Component.literal(msg), false);
            }
            ArenaOps.sync(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
