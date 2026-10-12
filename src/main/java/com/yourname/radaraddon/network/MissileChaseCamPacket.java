package com.yourname.radaraddon.network;

import com.yourname.radaraddon.MissileChaseChunkSupport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：导弹跟飞会话。
 * START/HEARTBEAT 带 entityId → 服务端按实体挂临时票并回推位姿；STOP 立即卸票。
 * 不用 forceload。
 */
public class MissileChaseCamPacket {

    public static final byte START = 0;
    public static final byte HEARTBEAT = 1;
    public static final byte STOP = 2;

    public final byte mode;
    public final int entityId;
    public final double x, y, z;

    public MissileChaseCamPacket(byte mode, int entityId, double x, double y, double z) {
        this.mode = mode;
        this.entityId = entityId;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static void encode(MissileChaseCamPacket pkt, FriendlyByteBuf buf) {
        buf.writeByte(pkt.mode);
        buf.writeVarInt(pkt.entityId);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
    }

    public static MissileChaseCamPacket decode(FriendlyByteBuf buf) {
        return new MissileChaseCamPacket(buf.readByte(), buf.readVarInt(),
                buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(MissileChaseCamPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;

            if (pkt.mode == STOP) {
                MissileChaseChunkSupport.release(sl, player.getUUID());
                return;
            }

            if (pkt.mode == HEARTBEAT) {
                MissileChaseChunkSupport.clientPulse(sl, player, pkt.entityId, pkt.x, pkt.y, pkt.z);
                return;
            }
            if (pkt.mode == START) {
                if (pkt.entityId < 0) return;
                MissileChaseChunkSupport.start(sl, player, pkt.entityId, pkt.x, pkt.y, pkt.z);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
