package com.yourname.radaraddon.network;

import com.yourname.radaraddon.gal.GalOps;
import com.yourname.radaraddon.company.tech.TechEditOps;
import com.yourname.radaraddon.newspaper.NewsPaperOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S：播放 / 保存 / 删除 / 打开编辑器 / 对话步进（执行指令）。 */
public class GalActionPacket {

    public enum Op { PLAY, SAVE, DELETE, OPEN_EDITOR, LOAD, TECH_OPEN, TECH_SAVE, TECH_DELETE, STEP, CLOSE, NEWS_OPEN, NEWS_SAVE, NEWS_DELETE }

    public final Op op;
    public final String id;
    public final String json;
    public final String extra;

    public GalActionPacket(Op op, String id, String json, String extra) {
        this.op = op == null ? Op.PLAY : op;
        this.id = id == null ? "" : id;
        this.json = json == null ? "" : json;
        this.extra = extra == null ? "" : extra;
    }

    public static void encode(GalActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.op);
        buf.writeUtf(pkt.id, 32);
        buf.writeUtf(pkt.json, GalOps.MAX_JSON);
        buf.writeUtf(pkt.extra, 32);
    }

    public static GalActionPacket decode(FriendlyByteBuf buf) {
        return new GalActionPacket(buf.readEnum(Op.class), buf.readUtf(32), buf.readUtf(GalOps.MAX_JSON), buf.readUtf(32));
    }

    public static void handle(GalActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            String msg = switch (pkt.op) {
                case PLAY -> GalOps.play(player, pkt.id);
                case SAVE -> GalOps.save(player, pkt.json);
                case DELETE -> GalOps.delete(player, pkt.id);
                case OPEN_EDITOR -> GalOps.openEditor(player, pkt.id);
                case LOAD -> GalOps.openEditor(player, pkt.id);
                case TECH_OPEN -> {
                    if ("factory".equals(pkt.extra)) yield TechEditOps.openFactoryEditor(player, pkt.id);
                    if ("factory_new".equals(pkt.extra)) yield TechEditOps.createBlankRecipe(player, "", pkt.id);
                    if ("pack_export".equals(pkt.extra)) yield TechEditOps.exportPack(player, pkt.id);
                    if ("pack_import".equals(pkt.extra)) yield TechEditOps.importPack(player, pkt.id);
                    yield TechEditOps.openEditor(player, pkt.id);
                }
                case TECH_SAVE -> TechEditOps.saveJson(player, pkt.json);
                case TECH_DELETE -> "recipe".equals(pkt.extra)
                        ? TechEditOps.deleteRecipe(player, pkt.id)
                        : TechEditOps.delete(player, pkt.id);
                case STEP -> GalOps.step(player, pkt.id, pkt.extra, pkt.json);
                case CLOSE -> GalOps.closeSession(player);
                case NEWS_OPEN -> NewsPaperOps.open(player, pkt.id, pkt.extra);
                case NEWS_SAVE -> NewsPaperOps.saveJson(player, pkt.json, pkt.extra);
                case NEWS_DELETE -> NewsPaperOps.delete(player, pkt.id);
            };
            if (msg != null && !msg.isEmpty()) {
                player.displayClientMessage(Component.literal(msg), false);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
