package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 追踪客户端：同步空空弹出膛轴（PersistentData 不同步） */
public class AamLaunchDirPacket {
    public final int entityId;
    public final double dx;
    public final double dy;
    public final double dz;

    public Vec3 position, velocity, shipLocal, relativeVelocity;
    public long shipId;

    public AamLaunchDirPacket(int entityId, double dx, double dy, double dz) {
        this.entityId = entityId;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public static void encode(AamLaunchDirPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeDouble(msg.dx);
        buf.writeDouble(msg.dy);
        buf.writeDouble(msg.dz);
        buf.writeBoolean(msg.position != null);
        if (msg.position != null) {
            writeVec(buf, msg.position);
            writeVec(buf, msg.velocity);
            buf.writeLong(msg.shipId);
            if (msg.shipId != 0) {
                writeVec(buf, msg.shipLocal);
                writeVec(buf, msg.relativeVelocity);
            }
        }
    }

    public static AamLaunchDirPacket decode(FriendlyByteBuf buf) {
        var msg = new AamLaunchDirPacket(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
        if (buf.readBoolean()) {
            msg.position = readVec(buf);
            msg.velocity = readVec(buf);
            msg.shipId = buf.readLong();
            if (msg.shipId != 0) {
                msg.shipLocal = readVec(buf);
                msg.relativeVelocity = readVec(buf);
            }
        }
        return msg;
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(AamLaunchDirPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("aamLaunchDir", AamLaunchDirPacket.class, msg));
        ctx.get().setPacketHandled(true);
    }
}
