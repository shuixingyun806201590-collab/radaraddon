package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.BatteryTelescopeBlockEntity;
import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：炮队镜视线 + 密位抬角。 */
public class BatteryTelescopeAimPacket {

    public final BlockPos telescopePos;
    public final float lookX, lookY, lookZ;
    public final float milElevDeg;
    public final int rangeZero;

    public BatteryTelescopeAimPacket(BlockPos telescopePos, float lookX, float lookY, float lookZ,
                                     float milElevDeg, int rangeZero) {
        this.telescopePos = telescopePos;
        this.lookX = lookX;
        this.lookY = lookY;
        this.lookZ = lookZ;
        this.milElevDeg = milElevDeg;
        this.rangeZero = rangeZero;
    }

    public static void encode(BatteryTelescopeAimPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.telescopePos);
        buf.writeFloat(p.lookX);
        buf.writeFloat(p.lookY);
        buf.writeFloat(p.lookZ);
        buf.writeFloat(p.milElevDeg);
        buf.writeVarInt(p.rangeZero);
    }

    public static BatteryTelescopeAimPacket decode(FriendlyByteBuf buf) {
        return new BatteryTelescopeAimPacket(
                buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readVarInt());
    }

    public static void handle(BatteryTelescopeAimPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || !(sp.level() instanceof ServerLevel sl)) return;
            BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.claimForPlayer(sp.getUUID());
            if (claim == null || !claim.telescope().equals(pkt.telescopePos)) return;
            int rz = CannonScopeBallistics.clampRange(pkt.rangeZero);
            BlockEntity be = sl.getBlockEntity(pkt.telescopePos);
            if (be instanceof BatteryTelescopeBlockEntity tel) {
                tel.setRangeZero(rz);
            }
            BatteryTelescopeBridge.updateAim(sp, pkt.lookX, pkt.lookY, pkt.lookZ, pkt.milElevDeg, rz);
        });
        ctx.get().setPacketHandled(true);
    }
}
