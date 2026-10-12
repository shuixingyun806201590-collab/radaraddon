package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 中队选中包（客户端→服务端→客户端广播）
 *
 * 选中状态纯客户端管理，每个玩家可以选中不同中队
 */
public class SquadronSelectPacket {

    private final UUID squadronId;

    public SquadronSelectPacket(UUID squadronId) {
        this.squadronId = squadronId;
    }

    public UUID getSquadronId() {
        return squadronId;
    }

    public static void encode(SquadronSelectPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.squadronId != null);
        if (pkt.squadronId != null) buf.writeUUID(pkt.squadronId);
    }

    public static SquadronSelectPacket decode(FriendlyByteBuf buf) {
        if (buf.readBoolean()) return new SquadronSelectPacket(buf.readUUID());
        return new SquadronSelectPacket(null);
    }

    public static void handle(SquadronSelectPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("squadronSelect", SquadronSelectPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
