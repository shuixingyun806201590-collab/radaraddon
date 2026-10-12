package com.yourname.radaraddon.network;

import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationMenu;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** op: 0 瞄准  1 机枪/机炮  2 锁定船  3 激光开关  4 HEAT  5 灵敏度  6 近炸  7 本站 IFF */
public class RcwsActionPacket {
    public final BlockPos pos;
    public final int op;
    public final float a;
    public final float b;

    public RcwsActionPacket(BlockPos pos, int op, float a, float b) {
        this.pos = pos == null ? BlockPos.ZERO : pos;
        this.op = op;
        this.a = a;
        this.b = b;
    }

    public static void encode(RcwsActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeByte(pkt.op);
        buf.writeFloat(pkt.a);
        buf.writeFloat(pkt.b);
    }

    public static RcwsActionPacket decode(FriendlyByteBuf buf) {
        return new RcwsActionPacket(buf.readBlockPos(), buf.readByte(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(RcwsActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)) return;
            if (!(player.containerMenu instanceof RcwsStationMenu menu) || !menu.pos().equals(pkt.pos)) return;
            if (!menu.stillValid(player)) return;
            net.minecraft.world.level.block.entity.BlockEntity raw = ExistingBlockEntities.sensorAt(level, pkt.pos);
            if (raw == null) raw = ExistingBlockEntities.sensorFor(player, pkt.pos);
            if (!(raw instanceof RcwsStationBlockEntity station)) return;
            ServerLevel yard = station.getLevel() instanceof ServerLevel sl ? sl : level;
            if (pkt.op == 0) station.aim(pkt.a, pkt.b);
            else if (pkt.op == 1) station.fireGun(level, player);
            else if (pkt.op == 2) station.lockAlongSight(yard);
            else if (pkt.op == 3) station.toggleLaser(yard);
            else if (pkt.op == 4) station.fireHeat(level, player);
            else if (pkt.op == 5) writeSens(player, Mth.clamp(pkt.a, 0.05F, 4.0F));
            else if (pkt.op == 6) station.toggleProx();
            else if (pkt.op == 7 && station.heavy()) station.setIff(Math.round(pkt.a));
        });
        ctx.get().setPacketHandled(true);
    }

    private static void writeSens(ServerPlayer player, float sens) {
        ItemStack hand = player.getMainHandItem();
        if (!ModernCannonScopeBind.isRcws(hand)) hand = player.getOffhandItem();
        ModernCannonScopeBind.writeSensitivity(hand, sens);
    }
}
