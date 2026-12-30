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

/**
 * op: 0 (retired: mount angles; the server owns the aim now)  1 机枪/机炮  2 锁定船  3 激光开关  4 HEAT
 * 5 灵敏度  6 近炸  7 本站 IFF
 * 8 world aim while slewing (a/b = world yaw/pitch, {@link com.yourname.radaraddon.rcws.RcwsAimSolver#look})
 * 9 world aim, keys released (same fields)  10 stabiliser (a &gt; 0.5 on)  11 hand offset on a lock (a/b = yaw/pitch)
 * Since rcws protocol 3. Every op acts on the station's own ship; none uses the operator's.
 */
public class RcwsActionPacket {
    public static final int AIM_SLEW = 8;
    public static final int AIM_SETTLE = 9;
    public static final int STAB = 10;
    public static final int LEAD = 11;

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
            RcwsStationBlockEntity station = menu.stationOf(player);
            if (station == null) return;
            ServerLevel yard = station.getLevel() instanceof ServerLevel sl ? sl : level;
            if (pkt.op == 1) station.fireGun(yard, player);
            else if (pkt.op == 2) station.lockAlongSight(yard);
            else if (pkt.op == 3) station.toggleLaser(yard);
            else if (pkt.op == 4) station.fireHeat(yard, player);
            else if (pkt.op == AIM_SLEW) station.aimWorld(yard, pkt.a, pkt.b, true);
            else if (pkt.op == AIM_SETTLE) station.aimWorld(yard, pkt.a, pkt.b, false);
            else if (pkt.op == STAB) station.setStab(pkt.a > 0.5F);
            else if (pkt.op == LEAD) station.setLead(pkt.a, pkt.b);
            else if (pkt.op == 5) writeSens(player, Mth.clamp(pkt.a, 0.05F, 4.0F));
            else if (pkt.op == 6) station.toggleProx();
            else if (pkt.op == 7 && station.heavy()
                    && com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(yard,
                    com.yourname.radaraddon.radar.ScanContext.ownShipId(yard,station.getBlockPos())) == 0)
                station.setIff(Math.round(pkt.a));
        });
        ctx.get().setPacketHandled(true);
    }

    private static void writeSens(ServerPlayer player, float sens) {
        ItemStack hand = player.getMainHandItem();
        if (!ModernCannonScopeBind.isRcws(hand)) hand = player.getOffhandItem();
        ModernCannonScopeBind.writeSensitivity(hand, sens);
    }
}

