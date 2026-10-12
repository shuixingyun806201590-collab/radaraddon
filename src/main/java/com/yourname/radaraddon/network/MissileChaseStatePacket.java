package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：跟飞/MITL 弹药位姿；客户端无实体时仍能维持弹头镜头。 */
public class MissileChaseStatePacket {
    public final boolean alive;
    public final int entityId;
    public final double x, y, z;
    public final float yaw, pitch;

    public MissileChaseStatePacket(boolean alive, int entityId, double x, double y, double z, float yaw, float pitch) {
        this.alive = alive;
        this.entityId = entityId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public static MissileChaseStatePacket alive(int entityId, double x, double y, double z, float yaw, float pitch) {
        return new MissileChaseStatePacket(true, entityId, x, y, z, yaw, pitch);
    }

    public static MissileChaseStatePacket dead() {
        return new MissileChaseStatePacket(false, -1, 0, 0, 0, 0, 0);
    }

    public static void encode(MissileChaseStatePacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.alive);
        if (p.alive) {
            buf.writeVarInt(p.entityId);
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
            buf.writeFloat(p.yaw);
            buf.writeFloat(p.pitch);
        }
    }

    public static MissileChaseStatePacket decode(FriendlyByteBuf buf) {
        boolean alive = buf.readBoolean();
        if (!alive) return dead();
        return alive(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat());
    }

    public static void handle(MissileChaseStatePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("missileChaseState", MissileChaseStatePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
