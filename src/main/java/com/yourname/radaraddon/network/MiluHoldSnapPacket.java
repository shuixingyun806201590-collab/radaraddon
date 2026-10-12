package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 米露任务状态：0 空闲 / 1 挂起 / 2 开火中。末尾 S2C，协议 320。禁止内部 record。
 */
public final class MiluHoldSnapPacket {

    public static final byte IDLE = 0;
    public static final byte HOLD = 1;
    public static final byte HOT = 2;

    public final byte state;

    public MiluHoldSnapPacket(byte state) {
        this.state = state;
    }

    public static void encode(MiluHoldSnapPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.state);
    }

    public static MiluHoldSnapPacket decode(FriendlyByteBuf buf) {
        return new MiluHoldSnapPacket(buf.readByte());
    }

    public static void handle(MiluHoldSnapPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("miluHoldSnap", MiluHoldSnapPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
