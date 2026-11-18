package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeGps;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：炮镜内 WASD 驱动认领炮座目标角。 */
public class CannonScopeSteerPacket {

    public final BlockPos mountPos;
    public final float targetYaw;
    public final float targetPitch;

    public CannonScopeSteerPacket(BlockPos mountPos, float targetYaw, float targetPitch) {
        this.mountPos = mountPos;
        this.targetYaw = targetYaw;
        this.targetPitch = targetPitch;
    }

    public static void encode(CannonScopeSteerPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
        buf.writeFloat(pkt.targetYaw);
        buf.writeFloat(pkt.targetPitch);
    }

    public static CannonScopeSteerPacket decode(FriendlyByteBuf buf) {
        return new CannonScopeSteerPacket(buf.readBlockPos(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(CannonScopeSteerPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            if (pkt.mountPos == null) return;
            if (!com.yourname.radaraddon.cannon.ScopeAloneGuard.allow(sp, sl, pkt.mountPos, com.yourname.radaraddon.cannon.ScopeAloneRules.STEER)) return;   // SCOPE-M1 3.1.2
            CannonScopeGps.noteSight(sp.getUUID(), pkt.mountPos, pkt.targetYaw, pkt.targetPitch);
            ScopeTaovBridge.applySteer(sp, sl, pkt.mountPos, pkt.targetYaw,
                    CannonScopeGps.gunPitch(sp.getUUID(), pkt.targetPitch));
        });
        ctx.get().setPacketHandled(true);
    }
}
