package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 服务端 → 客户端：进入炮队镜（含同船炮组列表）。 */
public class EnterBatteryTelescopePacket {

    public final BlockPos telescopePos;
    public final BlockPos controllerPos;
    public final float facingYaw;
    public final float pitch;
    public final int rangeZero;
    public final double charge;
    public final double gravity;
    public final double drag;
    public final boolean quadratic;
    public final String label;
    public final int votes;
    /** 各炮组门数；index = 数字键 1..n */
    public final List<Integer> bankGunCounts;
    public final int selectedBank;

    public EnterBatteryTelescopePacket(BlockPos telescopePos, BlockPos controllerPos,
                                       float facingYaw, float pitch, int rangeZero,
                                       double charge, double gravity, double drag,
                                       boolean quadratic, String label, int votes,
                                       List<Integer> bankGunCounts, int selectedBank) {
        this.telescopePos = telescopePos;
        this.controllerPos = controllerPos;
        this.facingYaw = facingYaw;
        this.pitch = pitch;
        this.rangeZero = rangeZero;
        this.charge = charge;
        this.gravity = gravity;
        this.drag = drag;
        this.quadratic = quadratic;
        this.label = label == null ? "" : label;
        this.votes = votes;
        this.bankGunCounts = bankGunCounts != null ? List.copyOf(bankGunCounts) : List.of();
        this.selectedBank = selectedBank;
    }

    public static void encode(EnterBatteryTelescopePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.telescopePos);
        buf.writeBlockPos(p.controllerPos);
        buf.writeFloat(p.facingYaw);
        buf.writeFloat(p.pitch);
        buf.writeVarInt(p.rangeZero);
        buf.writeDouble(p.charge);
        buf.writeDouble(p.gravity);
        buf.writeDouble(p.drag);
        buf.writeBoolean(p.quadratic);
        buf.writeUtf(p.label, 128);
        buf.writeVarInt(p.votes);
        buf.writeVarInt(p.bankGunCounts.size());
        for (int g : p.bankGunCounts) buf.writeVarInt(g);
        buf.writeVarInt(p.selectedBank);
    }

    public static EnterBatteryTelescopePacket decode(FriendlyByteBuf buf) {
        BlockPos tel = buf.readBlockPos();
        BlockPos ctrl = buf.readBlockPos();
        float yaw = buf.readFloat();
        float pitch = buf.readFloat();
        int rz = buf.readVarInt();
        double charge = buf.readDouble();
        double gravity = buf.readDouble();
        double drag = buf.readDouble();
        boolean quad = buf.readBoolean();
        String label = buf.readUtf(128);
        int votes = buf.readVarInt();
        int n = buf.readVarInt();
        List<Integer> guns = new ArrayList<>(n);
        for (int i = 0; i < n; i++) guns.add(buf.readVarInt());
        int sel = buf.readVarInt();
        return new EnterBatteryTelescopePacket(
                tel, ctrl, yaw, pitch, rz, charge, gravity, drag, quad, label, votes, guns, sel);
    }

    public static void handle(EnterBatteryTelescopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "enterBatteryTelescope", EnterBatteryTelescopePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
