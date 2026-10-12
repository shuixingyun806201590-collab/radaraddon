package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：进入炮镜（倍率、准星、已存射程零位、是否可 WASD 舵控）。 */
public class EnterCannonScopePacket {

    public final BlockPos scopePos;
    public final BlockPos mountPos;
    public final float defaultMag;
    public final float maxMag;
    public final String reticle;
    public final int rangeZero;
    public final boolean taovSteer;

    public EnterCannonScopePacket(BlockPos scopePos, BlockPos mountPos,
                                  float defaultMag, float maxMag, String reticle, int rangeZero,
                                  boolean taovSteer) {
        this.scopePos = scopePos;
        this.mountPos = mountPos;
        this.defaultMag = defaultMag;
        this.maxMag = maxMag;
        this.reticle = reticle == null ? CannonScopeSettings.RETICLE_DE_TZF : reticle;
        this.rangeZero = rangeZero;
        this.taovSteer = taovSteer;
    }

    public EnterCannonScopePacket(BlockPos scopePos, BlockPos mountPos,
                                  float defaultMag, float maxMag, String reticle, int rangeZero) {
        this(scopePos, mountPos, defaultMag, maxMag, reticle, rangeZero, false);
    }

    public EnterCannonScopePacket(BlockPos scopePos, BlockPos mountPos,
                                  float defaultMag, float maxMag, String reticle) {
        this(scopePos, mountPos, defaultMag, maxMag, reticle, 0, false);
    }

    public static EnterCannonScopePacket fromLegacyFov(BlockPos scopePos, BlockPos mountPos, float fovMul) {
        float mag = 1f / Math.max(0.12f, fovMul);
        mag = CannonScopeSettings.snap(Math.min(CannonScopeSettings.MAG_MAX, Math.max(CannonScopeSettings.MAG_MIN, mag)));
        return new EnterCannonScopePacket(scopePos, mountPos, mag, mag, CannonScopeSettings.RETICLE_DE_TZF, 0, false);
    }

    public static void encode(EnterCannonScopePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.scopePos);
        buf.writeBlockPos(pkt.mountPos);
        buf.writeFloat(pkt.defaultMag);
        buf.writeFloat(pkt.maxMag);
        buf.writeUtf(pkt.reticle, 128);
        buf.writeVarInt(pkt.rangeZero);
        buf.writeBoolean(pkt.taovSteer);
    }

    public static EnterCannonScopePacket decode(FriendlyByteBuf buf) {
        return new EnterCannonScopePacket(
                buf.readBlockPos(), buf.readBlockPos(),
                buf.readFloat(), buf.readFloat(), buf.readUtf(128), buf.readVarInt(),
                buf.readBoolean());
    }

    public static void handle(EnterCannonScopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterCannonScope", EnterCannonScopePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
