package com.yourname.radaraddon.network;

import com.yourname.radaraddon.navalfc.NavalFcActions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class NavalFcActionPacket {
    public final BlockPos console;
    public final byte op;
    public final byte missionId;
    public final boolean hasBank;
    public final BlockPos bank;
    public final boolean hasPoint;
    public final double x, y, z;
    public final long shipId;
    public final String extra;

    public NavalFcActionPacket(BlockPos console, byte op, byte missionId,
                               boolean hasBank, BlockPos bank,
                               boolean hasPoint, double x, double y, double z,
                               long shipId, String extra) {
        this.console = console;
        this.op = op;
        this.missionId = missionId;
        this.hasBank = hasBank;
        this.bank = bank != null ? bank : BlockPos.ZERO;
        this.hasPoint = hasPoint;
        this.x = x;
        this.y = y;
        this.z = z;
        this.shipId = shipId;
        this.extra = extra != null ? extra : "";
    }

    public static NavalFcActionPacket op(BlockPos c, byte op, byte mid) {
        return new NavalFcActionPacket(c, op, mid, false, BlockPos.ZERO, false, 0, 0, 0, 0L, "");
    }

    public static NavalFcActionPacket bank(BlockPos c, byte op, byte mid, BlockPos bank) {
        return new NavalFcActionPacket(c, op, mid, true, bank, false, 0, 0, 0, 0L, "");
    }

    /** START/FIRE：带上当前发射井和 GPS，避免只发 op 时服务端 bank=ZERO、落点还是旧的。 */
    public static NavalFcActionPacket go(BlockPos c, byte op, byte mid, BlockPos bank, Vec3 p) {
        boolean hp = p != null && p.lengthSqr() > 1;
        return new NavalFcActionPacket(c, op, mid, true, bank != null ? bank : BlockPos.ZERO,
                hp, hp ? p.x : 0, hp ? p.y : 0, hp ? p.z : 0, 0L, "");
    }

    public static NavalFcActionPacket point(BlockPos c, byte op, byte mid, Vec3 p) {
        return new NavalFcActionPacket(c, op, mid, false, BlockPos.ZERO, true, p.x, p.y, p.z, 0L, "");
    }

    public static NavalFcActionPacket ship(BlockPos c, byte op, byte mid, long shipId) {
        return new NavalFcActionPacket(c, op, mid, false, BlockPos.ZERO, false, 0, 0, 0, shipId, "");
    }

    public static void encode(NavalFcActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.console);
        buf.writeByte(p.op);
        buf.writeByte(p.missionId);
        buf.writeBoolean(p.hasBank);
        if (p.hasBank) buf.writeBlockPos(p.bank);
        buf.writeBoolean(p.hasPoint);
        if (p.hasPoint) {
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
        }
        buf.writeLong(p.shipId);
        buf.writeUtf(p.extra, 64);
    }

    public static NavalFcActionPacket decode(FriendlyByteBuf buf) {
        BlockPos c = buf.readBlockPos();
        byte op = buf.readByte();
        byte mid = buf.readByte();
        boolean hb = buf.readBoolean();
        BlockPos bank = hb ? buf.readBlockPos() : BlockPos.ZERO;
        boolean hp = buf.readBoolean();
        double x = 0, y = 0, z = 0;
        if (hp) {
            x = buf.readDouble();
            y = buf.readDouble();
            z = buf.readDouble();
        }
        long sid = buf.readLong();
        String extra = buf.readUtf(64);
        return new NavalFcActionPacket(c, op, mid, hb, bank, hp, x, y, z, sid, extra);
    }

    public static void handle(NavalFcActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.console, NetworkGuards.NAVAL_FC_RANGE)) return;
            Vec3 point = pkt.hasPoint ? new Vec3(pkt.x, pkt.y, pkt.z) : Vec3.ZERO;
            if (pkt.hasPoint && !NetworkGuards.isFiniteVec(point)) return;
            NavalFcActions.handle(sl, player, pkt.console, pkt.op, pkt.missionId,
                    pkt.hasBank ? pkt.bank : BlockPos.ZERO, pkt.hasPoint, point, pkt.shipId, pkt.extra);
        });
        ctx.get().setPacketHandled(true);
    }
}
