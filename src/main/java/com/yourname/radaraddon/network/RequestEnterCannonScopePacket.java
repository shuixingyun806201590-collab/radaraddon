package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeInteract;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：请求进入指定炮座上的炮镜。 */
public class RequestEnterCannonScopePacket {

    public final BlockPos mountPos;

    public RequestEnterCannonScopePacket(BlockPos mountPos) {
        this.mountPos = mountPos;
    }

    public static void encode(RequestEnterCannonScopePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
    }

    public static RequestEnterCannonScopePacket decode(FriendlyByteBuf buf) {
        return new RequestEnterCannonScopePacket(buf.readBlockPos());
    }

    public static void handle(RequestEnterCannonScopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            CannonScopeInteract.tryEnterFromClient(sp, sl, pkt.mountPos);
        });
        ctx.get().setPacketHandled(true);
    }
}
