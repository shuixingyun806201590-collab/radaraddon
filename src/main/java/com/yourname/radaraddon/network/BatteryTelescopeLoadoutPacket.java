package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：多数装药同步。 */
public class BatteryTelescopeLoadoutPacket {

    public final BlockPos telescopePos;
    public final double charge;
    public final double gravity;
    public final double drag;
    public final boolean quadratic;
    public final String label;
    public final int votes;
    public final int total;

    public BatteryTelescopeLoadoutPacket(BlockPos telescopePos, double charge, double gravity, double drag,
                                         boolean quadratic, String label, int votes, int total) {
        this.telescopePos = telescopePos;
        this.charge = charge;
        this.gravity = gravity;
        this.drag = drag;
        this.quadratic = quadratic;
        this.label = label == null ? "" : label;
        this.votes = votes;
        this.total = total;
    }

    public static void encode(BatteryTelescopeLoadoutPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.telescopePos);
        buf.writeDouble(p.charge);
        buf.writeDouble(p.gravity);
        buf.writeDouble(p.drag);
        buf.writeBoolean(p.quadratic);
        buf.writeUtf(p.label, 128);
        buf.writeVarInt(p.votes);
        buf.writeVarInt(p.total);
    }

    public static BatteryTelescopeLoadoutPacket decode(FriendlyByteBuf buf) {
        return new BatteryTelescopeLoadoutPacket(
                buf.readBlockPos(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readBoolean(), buf.readUtf(128), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(BatteryTelescopeLoadoutPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "batteryTelescopeLoadout", BatteryTelescopeLoadoutPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }

    public static void syncTo(ServerPlayer sp, ServerLevel sl, BlockPos telescope, BlockPos controller) {
        BatteryTelescopeBridge.LoadoutVote v = BatteryTelescopeBridge.majorityLoadout(sl, controller);
        RadarAddonNetwork.sendToClient(sp, new BatteryTelescopeLoadoutPacket(
                telescope, v.charge(), v.gravity(), v.drag(), v.quadratic(),
                v.label(), v.votes(), v.total()));
    }
}
