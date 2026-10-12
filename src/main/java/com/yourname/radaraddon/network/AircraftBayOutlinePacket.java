package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.function.Supplier;

/** 服务端 → 客户端：显示库坞线框 */
public class AircraftBayOutlinePacket {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.AircraftBayClientHooks";

    public final double minX, minY, minZ, maxX, maxY, maxZ;
    public final boolean clear;

    public AircraftBayOutlinePacket(AABB box, boolean clear) {
        this.minX = box.minX;
        this.minY = box.minY;
        this.minZ = box.minZ;
        this.maxX = box.maxX;
        this.maxY = box.maxY;
        this.maxZ = box.maxZ;
        this.clear = clear;
    }

    private AircraftBayOutlinePacket(double minX, double minY, double minZ,
                                     double maxX, double maxY, double maxZ, boolean clear) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
        this.clear = clear;
    }

    public static void encode(AircraftBayOutlinePacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.minX);
        buf.writeDouble(pkt.minY);
        buf.writeDouble(pkt.minZ);
        buf.writeDouble(pkt.maxX);
        buf.writeDouble(pkt.maxY);
        buf.writeDouble(pkt.maxZ);
        buf.writeBoolean(pkt.clear);
    }

    public static AircraftBayOutlinePacket decode(FriendlyByteBuf buf) {
        return new AircraftBayOutlinePacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readBoolean());
    }

    public static void handle(AircraftBayOutlinePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("outline", AircraftBayOutlinePacket.class)
                        .invoke(null, pkt);
            } catch (Throwable t) {
                LOGGER.error("[RadarAddon] AircraftBayOutline client hook failed", t);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
