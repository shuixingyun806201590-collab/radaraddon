package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.DesignBureauOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** C2S：玩家设计局（创立 / 提交 / 科技树 / 下单提船）。 */
public class DesignBureauPacket {

    public enum Op {
        CREATE, UPDATE, SUBMIT_VAULT, SUBMIT_QUOTE, UNLIST, TOGGLE_FREE, TOGGLE_PREREQ,
        SET_SORT, BUY, CLAIM, OPEN, SET_NOTES
    }

    public final Op op;
    public final UUID bureauId;
    public final UUID catalogId;
    public final UUID extraId;
    public final String name;
    public final String tagline;
    public final String intro;
    public final int price;
    public final int cdSec;
    public final int sortOrder;
    public final boolean flag;

    public DesignBureauPacket(Op op, UUID bureauId, UUID catalogId, UUID extraId,
                              String name, String tagline, String intro,
                              int price, int cdSec, int sortOrder, boolean flag) {
        this.op = op;
        this.bureauId = bureauId == null ? new UUID(0, 0) : bureauId;
        this.catalogId = catalogId == null ? new UUID(0, 0) : catalogId;
        this.extraId = extraId == null ? new UUID(0, 0) : extraId;
        this.name = name == null ? "" : name;
        this.tagline = tagline == null ? "" : tagline;
        this.intro = intro == null ? "" : intro;
        this.price = price;
        this.cdSec = cdSec;
        this.sortOrder = sortOrder;
        this.flag = flag;
    }

    public static void encode(DesignBureauPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.op);
        buf.writeUUID(pkt.bureauId);
        buf.writeUUID(pkt.catalogId);
        buf.writeUUID(pkt.extraId);
        buf.writeUtf(pkt.name, 48);
        buf.writeUtf(pkt.tagline, 80);
        buf.writeUtf(pkt.intro, 400);
        buf.writeVarInt(pkt.price);
        buf.writeVarInt(pkt.cdSec);
        buf.writeVarInt(pkt.sortOrder);
        buf.writeBoolean(pkt.flag);
    }

    public static DesignBureauPacket decode(FriendlyByteBuf buf) {
        return new DesignBureauPacket(
                buf.readEnum(Op.class), buf.readUUID(), buf.readUUID(), buf.readUUID(),
                buf.readUtf(48), buf.readUtf(80), buf.readUtf(400),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(DesignBureauPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            try {
                if (!com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.mayUse(player)) {
                    player.displayClientMessage(Component.literal(
                            com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.DENY), false);
                    return;
                }
                String msg = switch (pkt.op) {
                    case CREATE -> DesignBureauOps.create(player, pkt.name, pkt.tagline, pkt.intro);
                    case UPDATE -> DesignBureauOps.updateMeta(player, pkt.name, pkt.tagline, pkt.intro);
                    case SUBMIT_VAULT -> DesignBureauOps.submitVault(player, pkt.extraId, pkt.name,
                            pkt.price, pkt.cdSec, pkt.flag);
                    case SUBMIT_QUOTE -> DesignBureauOps.submitQuote(player, pkt.name, pkt.price, pkt.cdSec);
                    case UNLIST -> DesignBureauOps.unlist(player, pkt.catalogId);
                    case TOGGLE_FREE -> DesignBureauOps.toggleFree(player, pkt.catalogId);
                    case TOGGLE_PREREQ -> DesignBureauOps.togglePrereq(player, pkt.catalogId, pkt.extraId);
                    case SET_SORT -> DesignBureauOps.setSort(player, pkt.catalogId, pkt.sortOrder);
                    case BUY -> DesignBureauOps.buy(player, pkt.catalogId);
                    case CLAIM -> DesignBureauOps.claim(player, pkt.extraId);
                    case OPEN -> DesignBureauOps.openBureau(player, pkt.bureauId);
                    case SET_NOTES -> DesignBureauOps.setNotes(player, pkt.catalogId, pkt.intro);
                };
                if (msg != null && !msg.isEmpty()) {
                    player.displayClientMessage(Component.literal(msg), false);
                }
                com.yourname.radaraddon.debug.AgentDebugLog.op(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_BUREAU,
                        "DesignBureauPacket." + pkt.op, player,
                        msg == null || msg.isEmpty() ? "§aok" : msg,
                        "{\"op\":\"" + pkt.op
                                + "\",\"bureau\":\"" + pkt.bureauId
                                + "\",\"catalog\":\"" + pkt.catalogId
                                + "\",\"extra\":\"" + pkt.extraId
                                + "\",\"price\":" + pkt.price
                                + ",\"cdSec\":" + pkt.cdSec
                                + ",\"sort\":" + pkt.sortOrder
                                + ",\"flag\":" + pkt.flag
                                + ",\"name\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(pkt.name) + "\"}");
                ShipYardActionPacket.sync(player);
            } catch (Throwable t) {
                com.yourname.radaraddon.debug.AgentDebugLog.error(
                        com.yourname.radaraddon.debug.AgentDebugLog.CAT_BUREAU,
                        "DesignBureauPacket.handle", "UNCAUGHT",
                        String.valueOf(pkt.op) + " crashed", t,
                        com.yourname.radaraddon.debug.AgentDebugLog.playerJson(player));
                try {
                    player.displayClientMessage(Component.literal(
                            "§c设计局操作失败: " + t.getClass().getSimpleName()), false);
                } catch (Throwable ignored) {}
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
