package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.EwPodBlockEntity;
import com.yourname.radaraddon.ew.EwMode;
import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.EwShipState;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class EwActionPacket {
    public static final byte CYCLE = 0;
    public static final byte DESIGNATE = 1;
    public static final byte CLEAR = 2;
    public static final byte SET_MODE = 3;
    public static final byte CUE = 4;

    public final BlockPos seat;
    public final byte op;
    public final byte modeOrd;
    public final double x, y, z;
    public final long shipId;

    public EwActionPacket(BlockPos seat, byte op, byte modeOrd, double x, double y, double z, long shipId) {
        this.seat = seat;
        this.op = op;
        this.modeOrd = modeOrd;
        this.x = x;
        this.y = y;
        this.z = z;
        this.shipId = shipId;
    }

    public static EwActionPacket cycle(BlockPos seat) {
        return new EwActionPacket(seat, CYCLE, (byte) 0, 0, 0, 0, 0);
    }

    public static EwActionPacket designate(BlockPos seat, double x, double y, double z, long shipId) {
        return new EwActionPacket(seat, DESIGNATE, (byte) 0, x, y, z, shipId);
    }

    public static EwActionPacket clear(BlockPos seat) {
        return new EwActionPacket(seat, CLEAR, (byte) 0, 0, 0, 0, 0);
    }

    public static EwActionPacket setMode(BlockPos seat, EwMode mode) {
        return new EwActionPacket(seat, SET_MODE, (byte) (mode == null ? 0 : mode.ordinal()), 0, 0, 0, 0);
    }

    public static EwActionPacket cue(BlockPos seat, double bearingDeg) {
        return new EwActionPacket(seat, CUE, (byte) 0, bearingDeg, 0, 0, 0);
    }

    public static void encode(EwActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.seat);
        buf.writeByte(p.op);
        buf.writeByte(p.modeOrd);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeLong(p.shipId);
    }

    public static EwActionPacket decode(FriendlyByteBuf buf) {
        return new EwActionPacket(buf.readBlockPos(), buf.readByte(), buf.readByte(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong());
    }

    public static void handle(EwActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null || !(sender.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.isPlayerNear(sender, sl, p.seat, 48.0)) return;
            long ship = EwPodIndex.shipIdAt(sl, p.seat);
            if (ship == 0) ship = EwPodIndex.shipIdAt(sl, sender.blockPosition());
            EwShipState st = EwPodIndex.get(sl, ship);
            BlockPos podPos = st != null ? st.podPos : p.seat;
            BlockEntity be = ExistingBlockEntities.sensorAt(sl, podPos);
            EwPodBlockEntity pod = be instanceof EwPodBlockEntity pbe ? pbe : null;
            if (pod == null) {
                final EwPodBlockEntity[] found = {null};
                ExistingBlockEntities.forEach(sl, p.seat, 48, 24, 48, b -> {
                    if (found[0] == null && b instanceof EwPodBlockEntity ep) found[0] = ep;
                });
                pod = found[0];
            }
            if (pod == null) return;
            switch (p.op) {
                case CYCLE -> pod.cycleMode();
                case SET_MODE -> pod.setMode(EwMode.byOrd(p.modeOrd));
                case CUE -> pod.setCue(p.x);
                case DESIGNATE -> {
                    Vec3 pos = new Vec3(p.x, p.y, p.z);
                    long sid = p.shipId;
                    if (pos.lengthSqr() < 1.0) {
                        BlockEntity raw = ExistingBlockEntities.sensorAt(sl, p.seat);
                        if (raw instanceof com.yourname.radaraddon.block.entity.ESMBlockEntity esm) {
                            if (esm.threatWorld() != null) {
                                pos = esm.threatWorld();
                                sid = esm.threatShip();
                                Vec3 own = com.yourname.radaraddon.vs2.VsShipCache.getRadarWorldPos(sl, p.seat);
                                if (own != null) {
                                    pod.setCue(Math.toDegrees(Math.atan2(pos.z - own.z, pos.x - own.x)));
                                }
                            } else if (esm.threatDir() >= 0) {
                                pod.setCue(esm.threatDir() * 45.0 + 22.5);
                                break;
                            } else {
                                break;
                            }
                        } else {
                            break;
                        }
                    }
                    pod.setDesignate(pos, sid);
                }
                case CLEAR -> pod.clearDesignate();
                default -> {
                }
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
