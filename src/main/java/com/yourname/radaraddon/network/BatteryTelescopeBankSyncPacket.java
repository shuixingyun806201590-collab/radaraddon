package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 服务端 → 客户端：当前炮组索引 / 列表 / 装药。 */
public class BatteryTelescopeBankSyncPacket {

    public final BlockPos telescopePos;
    public final BlockPos controllerPos;
    public final int selectedBank;
    public final List<Integer> bankGunCounts;
    public final double charge;
    public final double gravity;
    public final double drag;
    public final boolean quadratic;
    public final String label;
    public final int votes;

    public BatteryTelescopeBankSyncPacket(BlockPos telescopePos, BlockPos controllerPos,
                                          int selectedBank, List<Integer> bankGunCounts,
                                          double charge, double gravity, double drag,
                                          boolean quadratic, String label, int votes) {
        this.telescopePos = telescopePos;
        this.controllerPos = controllerPos;
        this.selectedBank = selectedBank;
        this.bankGunCounts = bankGunCounts != null ? List.copyOf(bankGunCounts) : List.of();
        this.charge = charge;
        this.gravity = gravity;
        this.drag = drag;
        this.quadratic = quadratic;
        this.label = label == null ? "" : label;
        this.votes = votes;
    }

    public static void encode(BatteryTelescopeBankSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.telescopePos);
        buf.writeBlockPos(p.controllerPos);
        buf.writeVarInt(p.selectedBank);
        buf.writeVarInt(p.bankGunCounts.size());
        for (int g : p.bankGunCounts) buf.writeVarInt(g);
        buf.writeDouble(p.charge);
        buf.writeDouble(p.gravity);
        buf.writeDouble(p.drag);
        buf.writeBoolean(p.quadratic);
        buf.writeUtf(p.label, 128);
        buf.writeVarInt(p.votes);
    }

    public static BatteryTelescopeBankSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos tel = buf.readBlockPos();
        BlockPos ctrl = buf.readBlockPos();
        int sel = buf.readVarInt();
        int n = buf.readVarInt();
        List<Integer> guns = new ArrayList<>(n);
        for (int i = 0; i < n; i++) guns.add(buf.readVarInt());
        return new BatteryTelescopeBankSyncPacket(
                tel, ctrl, sel, guns,
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readBoolean(), buf.readUtf(128), buf.readVarInt());
    }

    public static void handle(BatteryTelescopeBankSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "batteryTelescopeBankSync", BatteryTelescopeBankSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
