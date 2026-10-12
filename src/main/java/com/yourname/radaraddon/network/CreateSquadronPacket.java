package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 创建中队包（已停用）：旧羊毛中队入口，统一引导到航母指挥台 / 飞机库坞。
 */
public class CreateSquadronPacket {

    private final BlockPos hangarPos;

    public CreateSquadronPacket(BlockPos hangarPos) {
        this.hangarPos = hangarPos;
    }

    public static void encode(CreateSquadronPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.hangarPos);
    }

    public static CreateSquadronPacket decode(FriendlyByteBuf buf) {
        return new CreateSquadronPacket(buf.readBlockPos());
    }

    public static void handle(CreateSquadronPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal(
                            "§e[机库] 羊毛中队已停用。请用「航母指挥台」幽灵编队，或「飞机库坞」收放真机。"),
                    false);
        });
        ctx.get().setPacketHandled(true);
    }
}
