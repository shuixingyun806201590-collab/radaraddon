package com.yourname.radaraddon.network;

import com.yourname.radaraddon.display.TacOsStratIndex;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.network.NetworkEvent;

/**
 * C2S：战略桌视角 / MOVE 示意 / 清除。
 * cmd: 0 VIEW, 1 ORDER, 2 CLEAR
 */
public final class TacOsStratActionPacket {

    public static final byte VIEW = 0;
    public static final byte ORDER = 1;
    public static final byte CLEAR = 2;

    public final BlockPos display;
    public final byte cmd;
    public final long shipId;
    public final int destX;
    public final int destZ;
    public final float camX;
    public final float camZ;
    public final float pxPerBlock;

    public TacOsStratActionPacket(BlockPos display, byte cmd, long shipId, int destX, int destZ,
                                  float camX, float camZ, float pxPerBlock) {
        this.display = display;
        this.cmd = cmd;
        this.shipId = shipId;
        this.destX = destX;
        this.destZ = destZ;
        this.camX = camX;
        this.camZ = camZ;
        this.pxPerBlock = pxPerBlock;
    }

    public static TacOsStratActionPacket view(BlockPos display, float camX, float camZ, float ppb) {
        return new TacOsStratActionPacket(display, VIEW, 0L, 0, 0, camX, camZ, ppb);
    }

    public static TacOsStratActionPacket order(BlockPos display, long shipId, int destX, int destZ) {
        return new TacOsStratActionPacket(display, ORDER, shipId, destX, destZ, 0f, 0f, 0f);
    }

    public static TacOsStratActionPacket clear(BlockPos display, long shipId) {
        return new TacOsStratActionPacket(display, CLEAR, shipId, 0, 0, 0f, 0f, 0f);
    }

    public static void encode(TacOsStratActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.display);
        buf.writeByte(p.cmd);
        buf.writeLong(p.shipId);
        buf.writeInt(p.destX);
        buf.writeInt(p.destZ);
        buf.writeFloat(p.camX);
        buf.writeFloat(p.camZ);
        buf.writeFloat(p.pxPerBlock);
    }

    public static TacOsStratActionPacket decode(FriendlyByteBuf buf) {
        return new TacOsStratActionPacket(
                buf.readBlockPos(),
                buf.readByte(),
                buf.readLong(),
                buf.readInt(),
                buf.readInt(),
                buf.readFloat(),
                buf.readFloat(),
                Mth.clamp(buf.readFloat(), 0f, 8f));
    }

    public static void handle(TacOsStratActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || p.display == null) return;
            if (!(player.level() instanceof ServerLevel level)) return;
            TacOsStratIndex.apply(player, level, p);
        });
        ctx.get().setPacketHandled(true);
    }
}
