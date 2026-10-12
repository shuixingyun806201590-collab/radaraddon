package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.CannonScopeSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：进入现代炮镜（GPS / NV / TIS）。 */
public class EnterModernCannonScopePacket {

    public final BlockPos mountPos;
    public final float defaultMag;
    public final float maxMag;
    public final int rangeZero;
    public final boolean taovSteer;
    public final byte camFwd;
    public final byte camSide;

    public EnterModernCannonScopePacket(BlockPos mountPos, float defaultMag, float maxMag,
                                        int rangeZero, boolean taovSteer, byte camFwd, byte camSide) {
        this.mountPos = mountPos;
        this.defaultMag = defaultMag;
        this.maxMag = maxMag;
        this.rangeZero = rangeZero;
        this.taovSteer = taovSteer;
        this.camFwd = camFwd;
        this.camSide = camSide;
    }

    public static void encode(EnterModernCannonScopePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
        buf.writeFloat(pkt.defaultMag);
        buf.writeFloat(pkt.maxMag);
        buf.writeVarInt(pkt.rangeZero);
        buf.writeBoolean(pkt.taovSteer);
        buf.writeByte(pkt.camFwd);
        buf.writeByte(pkt.camSide);
    }

    public static EnterModernCannonScopePacket decode(FriendlyByteBuf buf) {
        return new EnterModernCannonScopePacket(
                buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                buf.readBoolean(), buf.readByte(), buf.readByte());
    }

    public static void handle(EnterModernCannonScopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterModernCannonScope",
                EnterModernCannonScopePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }

    public float clampedDefaultMag() {
        return CannonScopeSettings.snap(Math.max(CannonScopeSettings.MAG_MIN, defaultMag));
    }
}
