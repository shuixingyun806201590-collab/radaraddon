package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：炮镜当前膛内装药/弹道参数。 */
public class CannonScopeLoadoutPacket {

    public final BlockPos mountPos;
    public final double charge;
    public final double gravity;
    public final double drag;
    public final boolean quadratic;
    public final String label;

    public CannonScopeLoadoutPacket(BlockPos mountPos, double charge, double gravity, double drag,
                                    boolean quadratic, String label) {
        this.mountPos = mountPos;
        this.charge = charge;
        this.gravity = gravity;
        this.drag = drag;
        this.quadratic = quadratic;
        this.label = label == null ? "" : label;
    }

    public static void encode(CannonScopeLoadoutPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.mountPos);
        buf.writeDouble(pkt.charge);
        buf.writeDouble(pkt.gravity);
        buf.writeDouble(pkt.drag);
        buf.writeBoolean(pkt.quadratic);
        buf.writeUtf(pkt.label, 128);
    }

    public static CannonScopeLoadoutPacket decode(FriendlyByteBuf buf) {
        return new CannonScopeLoadoutPacket(
                buf.readBlockPos(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readBoolean(), buf.readUtf(128));
    }

    public static void handle(CannonScopeLoadoutPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("cannonScopeLoadout", CannonScopeLoadoutPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
