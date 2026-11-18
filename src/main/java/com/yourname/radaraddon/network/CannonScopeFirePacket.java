package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：炮镜内左键开炮（仅当前占用座）。 */
public class CannonScopeFirePacket {

    public final BlockPos mountPos;

    public CannonScopeFirePacket(BlockPos mountPos) {
        this.mountPos = mountPos;
    }

    public static void encode(CannonScopeFirePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
    }

    public static CannonScopeFirePacket decode(FriendlyByteBuf buf) {
        return new CannonScopeFirePacket(buf.readBlockPos());
    }

    public static void handle(CannonScopeFirePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            if (pkt.mountPos == null) return;
            if (!com.yourname.radaraddon.cannon.ScopeAloneGuard.allow(sp, sl, pkt.mountPos, com.yourname.radaraddon.cannon.ScopeAloneRules.FIRE)) return;   // SCOPE-M1 3.1.2
            ScopeTaovBridge.tryFire(sp, sl, pkt.mountPos);
        });
        ctx.get().setPacketHandled(true);
    }
}
