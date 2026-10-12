package com.yourname.radaraddon.network;

import com.yourname.radaraddon.display.TacOsStratSnap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C：战略桌 GPS 视角 / 友舰 / MOVE 示意。
 */
public final class TacOsStratPacket {

    public final BlockPos display;
    public final TacOsStratSnap snap;

    public TacOsStratPacket(BlockPos display, TacOsStratSnap snap) {
        this.display = display;
        this.snap = snap;
    }

    public static void encode(TacOsStratPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.display);
        TacOsStratSnap.write(buf, p.snap);
    }

    public static TacOsStratPacket decode(FriendlyByteBuf buf) {
        return new TacOsStratPacket(buf.readBlockPos(), TacOsStratSnap.read(buf));
    }

    public static void handle(TacOsStratPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("tacOsStrat", TacOsStratPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
