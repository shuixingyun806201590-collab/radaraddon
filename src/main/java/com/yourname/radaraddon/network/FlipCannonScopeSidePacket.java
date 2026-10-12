package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeInteract;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：扳手对准炮镜切换左右。 */
public class FlipCannonScopeSidePacket {

    public final BlockPos mountPos;

    public FlipCannonScopeSidePacket(BlockPos mountPos) {
        this.mountPos = mountPos;
    }

    public static void encode(FlipCannonScopeSidePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
    }

    public static FlipCannonScopeSidePacket decode(FriendlyByteBuf buf) {
        return new FlipCannonScopeSidePacket(buf.readBlockPos());
    }

    public static void handle(FlipCannonScopeSidePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            CannonScopeInteract.tryFlipFromClient(sp, sl, pkt.mountPos);
        });
        ctx.get().setPacketHandled(true);
    }
}
