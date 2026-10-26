package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 巨炮表现（NG-D2），服务端 → 客户端，走 {@code radaraddon:ext}（主通道已 251/256）。顶层类。
 * kind 见 {@code NavalGunFxKinds}；坐标是世界坐标，dir 是单位方向（开火：炮口朝向；其余：弹道方向）。
 * 字段：byte kind, int entity（开火：炮座 contraption 实体 id，用于炮管后坐动画；其余 0）, double x/y/z,
 * float dx/dy/dz, float power —— 改字段要升 ExtNetwork 协议。
 */
public class NavalGunFxPacket {
    public final byte kind;
    public final int entity;
    public final double x, y, z;
    public final float dx, dy, dz;
    public final float power;

    public NavalGunFxPacket(byte kind, int entity, double x, double y, double z, float dx, float dy, float dz,
            float power) {
        this.kind = kind;
        this.entity = entity;
        this.x = x;
        this.y = y;
        this.z = z;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.power = power;
    }

    public static void encode(NavalGunFxPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.kind);
        buf.writeVarInt(p.entity);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.dx);
        buf.writeFloat(p.dy);
        buf.writeFloat(p.dz);
        buf.writeFloat(p.power);
    }

    public static NavalGunFxPacket decode(FriendlyByteBuf buf) {
        return new NavalGunFxPacket(buf.readByte(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(NavalGunFxPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.NavalGunFxClient",
                "handle", NavalGunFxPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
