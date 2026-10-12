package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.function.Supplier;

/** 弹道辅助 HUD 同步（仅客户端显示，不驱动炮）。含目标速度供客户端外推。 */
public class BallisticAssistHudPacket {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.BallisticAssistClientHooks";

    public final boolean active;
    public final boolean hasLock;
    public final boolean hasSolution;
    public final long targetId;
    public final double tx, ty, tz;
    public final double tdx, tdy, tdz;
    public final double tvx, tvy, tvz;
    public final double ax, ay, az;
    public final double gx, gy, gz;
    public final double pitchDeg, yawDeg, range, tof;
    public final double charge;
    public final String status;

    public BallisticAssistHudPacket(
            boolean active, boolean hasLock, boolean hasSolution,
            long targetId,
            double tx, double ty, double tz,
            double tdx, double tdy, double tdz,
            double tvx, double tvy, double tvz,
            double ax, double ay, double az,
            double gx, double gy, double gz,
            double pitchDeg, double yawDeg, double range, double tof,
            double charge, String status
    ) {
        this.active = active;
        this.hasLock = hasLock;
        this.hasSolution = hasSolution;
        this.targetId = targetId;
        this.tx = tx; this.ty = ty; this.tz = tz;
        this.tdx = tdx; this.tdy = tdy; this.tdz = tdz;
        this.tvx = tvx; this.tvy = tvy; this.tvz = tvz;
        this.ax = ax; this.ay = ay; this.az = az;
        this.gx = gx; this.gy = gy; this.gz = gz;
        this.pitchDeg = pitchDeg; this.yawDeg = yawDeg;
        this.range = range; this.tof = tof;
        this.charge = charge;
        this.status = clipStatus(status);
    }

    /** {@code writeUtf(..., 96)}：超长会 EncoderException，射击计算机 tick 直接崩服。 */
    private static String clipStatus(String status) {
        if (status == null || status.isEmpty()) return "";
        return status.length() > 96 ? status.substring(0, 96) : status;
    }

    public static BallisticAssistHudPacket off() {
        return new BallisticAssistHudPacket(false, false, false, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, "");
    }

    public static BallisticAssistHudPacket noLock(double charge) {
        return new BallisticAssistHudPacket(true, false, false, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, charge, "无雷达锁");
    }

    public static BallisticAssistHudPacket fail(long id, Vec3 pos,
                                               double dx, double dy, double dz,
                                               double vx, double vy, double vz,
                                               double charge, String reason) {
        return new BallisticAssistHudPacket(true, true, false, id,
                pos.x, pos.y, pos.z, dx, dy, dz, vx, vy, vz,
                0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, charge, reason == null ? "无解" : reason);
    }

    public static void encode(BallisticAssistHudPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.active);
        buf.writeBoolean(p.hasLock);
        buf.writeBoolean(p.hasSolution);
        buf.writeLong(p.targetId);
        buf.writeDouble(p.tx); buf.writeDouble(p.ty); buf.writeDouble(p.tz);
        buf.writeFloat((float) p.tdx); buf.writeFloat((float) p.tdy); buf.writeFloat((float) p.tdz);
        buf.writeFloat((float) p.tvx); buf.writeFloat((float) p.tvy); buf.writeFloat((float) p.tvz);
        buf.writeDouble(p.ax); buf.writeDouble(p.ay); buf.writeDouble(p.az);
        buf.writeDouble(p.gx); buf.writeDouble(p.gy); buf.writeDouble(p.gz);
        buf.writeFloat((float) p.pitchDeg); buf.writeFloat((float) p.yawDeg);
        buf.writeFloat((float) p.range); buf.writeFloat((float) p.tof);
        buf.writeFloat((float) p.charge);
        buf.writeUtf(p.status, 96);
    }

    public static BallisticAssistHudPacket decode(FriendlyByteBuf buf) {
        return new BallisticAssistHudPacket(
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                buf.readLong(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readUtf(96)
        );
    }

    public static void handle(BallisticAssistHudPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("apply", BallisticAssistHudPacket.class)
                        .invoke(null, pkt);
            } catch (ReflectiveOperationException e) {
                LOGGER.warn("[BallisticAssist] client hook failed: {}", e.toString());
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
