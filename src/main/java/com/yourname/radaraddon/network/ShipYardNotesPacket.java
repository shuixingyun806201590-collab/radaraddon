package com.yourname.radaraddon.network;

import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import com.yourname.radaraddon.shipyard.ShipYardOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** 保存船坞图纸标注（随蓝图入库/上架）。 */
public class ShipYardNotesPacket {

    public final UUID storageId;
    public final byte[] notes;

    public ShipYardNotesPacket(UUID storageId, byte[] notes) {
        this.storageId = storageId == null ? new UUID(0, 0) : storageId;
        this.notes = notes == null ? new byte[0] : notes;
    }

    public static void encode(ShipYardNotesPacket pkt, FriendlyByteBuf buf) {
        buf.writeUUID(pkt.storageId);
        int len = Math.min(pkt.notes.length, BlueprintSchematicNotes.MAX_BYTES);
        buf.writeVarInt(len);
        if (len > 0) buf.writeBytes(pkt.notes, 0, len);
    }

    public static ShipYardNotesPacket decode(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        int len = buf.readVarInt();
        if (len < 0 || len > BlueprintSchematicNotes.MAX_BYTES + 512) {
            return new ShipYardNotesPacket(id, new byte[0]);
        }
        byte[] data = new byte[len];
        if (len > 0) buf.readBytes(data);
        return new ShipYardNotesPacket(id, data);
    }

    public static void handle(ShipYardNotesPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (com.yourname.radaraddon.arena.ArenaOps.blocksShipYard(player)) {
                player.displayClientMessage(Component.literal("§c对战中禁用船坞功能"), false);
                return;
            }
            String msg = ShipYardOps.saveSchematicNotes(player, pkt.storageId, pkt.notes);
            if (msg != null) {
                player.displayClientMessage(Component.literal(msg), false);
            }
            ShipYardActionPacket.sync(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
