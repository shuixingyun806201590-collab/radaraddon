package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.BlueprintImportOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 蓝图文件分片：C2S 上传 / S2C 导出下载。
 */
public final class BlueprintTransferPacket {

    public enum Kind {
        UPLOAD_BEGIN, UPLOAD_CHUNK, UPLOAD_END,
        DOWNLOAD_BEGIN, DOWNLOAD_CHUNK,
        PAY
    }

    public final Kind kind;
    public final UUID quoteId;
    public final String name;
    public final String sha;
    public final int index;
    public final int total;
    public final int size;
    public final byte[] payload;

    public BlueprintTransferPacket(Kind kind, UUID quoteId, String name, String sha,
                                   int index, int total, int size, byte[] payload) {
        this.kind = kind;
        this.quoteId = quoteId == null ? new UUID(0, 0) : quoteId;
        this.name = name == null ? "" : name;
        this.sha = sha == null ? "" : sha;
        this.index = index;
        this.total = total;
        this.size = size;
        this.payload = payload == null ? new byte[0] : payload;
    }

    public static void encode(BlueprintTransferPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.kind);
        buf.writeUUID(pkt.quoteId);
        buf.writeUtf(pkt.name, 64);
        buf.writeUtf(pkt.sha, 80);
        buf.writeVarInt(pkt.index);
        buf.writeVarInt(pkt.total);
        buf.writeVarInt(pkt.size);
        int n = Math.min(BlueprintImportOps.CHUNK + 128, pkt.payload.length);
        buf.writeVarInt(n);
        if (n > 0) buf.writeBytes(pkt.payload, 0, n);
    }

    public static BlueprintTransferPacket decode(FriendlyByteBuf buf) {
        Kind k = buf.readEnum(Kind.class);
        UUID id = buf.readUUID();
        String name = buf.readUtf(64);
        String sha = buf.readUtf(80);
        int index = buf.readVarInt();
        int total = buf.readVarInt();
        int size = buf.readVarInt();
        int n = buf.readVarInt();
        if (n < 0 || n > BlueprintImportOps.CHUNK + 128) n = 0;
        byte[] payload = new byte[n];
        if (n > 0) buf.readBytes(payload);
        return new BlueprintTransferPacket(k, id, name, sha, index, total, size, payload);
    }

    public static void handle(BlueprintTransferPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                if (!com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.mayUse(sender)) {
                    // 分片不逐条提示，开始/结束/支付时提示一次
                    if (pkt.kind != Kind.UPLOAD_CHUNK) {
                        sender.displayClientMessage(net.minecraft.network.chat.Component.literal(
                                com.yourname.radaraddon.shipyard.ShipYardPlayerAccess.DENY), false);
                    }
                    return;
                }
                try {
                    switch (pkt.kind) {
                        case UPLOAD_BEGIN -> BlueprintImportOps.beginUpload(
                                sender, pkt.name, pkt.size, pkt.total, pkt.sha);
                        case UPLOAD_CHUNK -> BlueprintImportOps.addChunk(sender, pkt.index, pkt.payload);
                        case UPLOAD_END -> BlueprintImportOps.finishUpload(sender);
                        case PAY -> {
                            String msg = BlueprintImportOps.pay(sender, pkt.quoteId);
                            if (msg != null) {
                                sender.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), false);
                            }
                            com.yourname.radaraddon.debug.AgentDebugLog.op(
                                    com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                                    "BlueprintTransferPacket.PAY", sender,
                                    msg == null ? "§aok" : msg,
                                    "{\"quote\":\"" + pkt.quoteId + "\"}");
                            ShipYardActionPacket.sync(sender);
                        }
                        default -> {}
                    }
                } catch (Throwable t) {
                    com.yourname.radaraddon.debug.AgentDebugLog.error(
                            com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                            "BlueprintTransferPacket.handle", "UNCAUGHT",
                            String.valueOf(pkt.kind) + " crashed", t,
                            com.yourname.radaraddon.debug.AgentDebugLog.playerJson(sender));
                }
                return;
            }
            ClientGuiDispatch.call("blueprintTransfer", BlueprintTransferPacket.class, pkt);
        });
        ctx.get().setPacketHandled(true);
    }

    public static void sendDownload(ServerPlayer player, String name, byte[] bytes) {
        if (player == null || bytes == null) return;
        int total = Math.max(1, (bytes.length + BlueprintImportOps.CHUNK - 1) / BlueprintImportOps.CHUNK);
        String sha = BlueprintImportOps.sha256(bytes);
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new BlueprintTransferPacket(Kind.DOWNLOAD_BEGIN, new UUID(0, 0), name, sha,
                        0, total, bytes.length, new byte[0]));
        for (int i = 0; i < total; i++) {
            int from = i * BlueprintImportOps.CHUNK;
            int to = Math.min(bytes.length, from + BlueprintImportOps.CHUNK);
            byte[] slice = new byte[to - from];
            System.arraycopy(bytes, from, slice, 0, slice.length);
            RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                    new BlueprintTransferPacket(Kind.DOWNLOAD_CHUNK, new UUID(0, 0), name, "",
                            i, total, bytes.length, slice));
        }
    }
}
