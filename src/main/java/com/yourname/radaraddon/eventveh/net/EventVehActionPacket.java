package com.yourname.radaraddon.eventveh.net;

import com.yourname.radaraddon.eventveh.EventVehAction;
import com.yourname.radaraddon.eventveh.EventVehOps;
import com.yourname.radaraddon.eventveh.EventVehRules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * PL-010 C2S 动作（radaraddon:event 协议 1，编号 0）：动作号、条目 id、船 id、整数参数、文本（≤32）。
 * 未知动作号解码为 null 并在处理端丢弃；所有权限/开关/绑定/区域/冷却/速率在 {@link EventVehOps} 服务端复核。
 * 顶层类。
 */
public final class EventVehActionPacket {

    public static final int MAX_TEXT = EventVehRules.MAX_NAME;

    public final EventVehAction action;
    public final UUID entry;
    public final long shipId;
    public final int arg;
    public final String text;

    public EventVehActionPacket(EventVehAction action, UUID entry, long shipId, int arg, String text) {
        this.action = action;
        this.entry = entry == null ? new UUID(0, 0) : entry;
        this.shipId = shipId;
        this.arg = arg;
        this.text = text == null ? "" : text;
    }

    public static void encode(EventVehActionPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.action == null ? 255 : p.action.id);
        buf.writeUUID(p.entry);
        buf.writeLong(p.shipId);
        buf.writeVarInt(p.arg);
        buf.writeUtf(EventVehEntryView.clip(p.text, MAX_TEXT), MAX_TEXT);
    }

    public static EventVehActionPacket decode(FriendlyByteBuf buf) {
        EventVehAction a = EventVehAction.fromId(buf.readUnsignedByte());
        UUID e = buf.readUUID();
        long s = buf.readLong();
        int arg = buf.readVarInt();
        String t = buf.readUtf(MAX_TEXT);
        return new EventVehActionPacket(a, e, s, arg, t);
    }

    public static void handle(EventVehActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender == null || p.action == null) return;
            EventVehOps.handle(sender, p);
        });
        ctx.get().setPacketHandled(true);
    }
}
