package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 进入坐标指示器RTS模式（服务端→客户端）。
 * 若已装定目标，带上锁定点，客户端镜头落到目标上空 Y+200。
 */
public class EnterDesignatorRtsPacket {

    public final BlockPos designatorPos;
    public final double x, y, z;
    public final float yaw;
    public final boolean hasLock;
    public final double lockX, lockY, lockZ;

    public EnterDesignatorRtsPacket(BlockPos designatorPos, double x, double y, double z, float yaw) {
        this(designatorPos, x, y, z, yaw, false, 0, 0, 0);
    }

    public EnterDesignatorRtsPacket(BlockPos designatorPos, double x, double y, double z, float yaw,
                                    boolean hasLock, double lockX, double lockY, double lockZ) {
        this.designatorPos = designatorPos;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.hasLock = hasLock;
        this.lockX = lockX;
        this.lockY = lockY;
        this.lockZ = lockZ;
    }

    public static void encode(EnterDesignatorRtsPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.designatorPos);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeFloat(pkt.yaw);
        buf.writeBoolean(pkt.hasLock);
        if (pkt.hasLock) {
            buf.writeDouble(pkt.lockX);
            buf.writeDouble(pkt.lockY);
            buf.writeDouble(pkt.lockZ);
        }
    }

    public static EnterDesignatorRtsPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        float yaw = buf.readFloat();
        boolean hasLock = buf.readBoolean();
        double lx = 0, ly = 0, lz = 0;
        if (hasLock) {
            lx = buf.readDouble();
            ly = buf.readDouble();
            lz = buf.readDouble();
        }
        return new EnterDesignatorRtsPacket(pos, x, y, z, yaw, hasLock, lx, ly, lz);
    }

    public static void handle(EnterDesignatorRtsPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterDesignatorRts", EnterDesignatorRtsPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
