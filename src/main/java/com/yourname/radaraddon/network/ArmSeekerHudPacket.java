package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C（扩展通道，协议 4 起）：飞行员反辐射导引头视图，只回给轮询的 HUD 操作者。
 * 只有方向（世界单位向量）与种类（{@code RadiatingEmitterKind} 序号），没有距离——被动导引头测不出距离。
 * 锁定的源单独给（state：0 无 / 1 锁定 / 2 关机记忆，方向停在最后测得那刻）。
 */
public final class ArmSeekerHudPacket {
    private static final float[] NO_DIRS = new float[0];
    private static final byte[] NO_KINDS = new byte[0];
    public static final int MAX = 16;
    public static final int SILENT = 1, ALERT = 2, RELOCK = 4, COMMIT = 8, ENDED = 16;
    public static final int MAX_FLIGHTS = 8;
    public static final int OFF_TICKS = 160;
    public static final int OFF_KIND = 0x80;
    public final BlockPos rack, seat;
    // flight=0 is a rack poll. Positive numbers are local flight handles, never target identity.
    public final int flight, remaining, flags;
    public final float ax, ay, az;
    public final float[] dirs;
    public final byte[] kinds;
    public final int state;
    public final int lockKind;
    public final float lx, ly, lz;

    public ArmSeekerHudPacket(BlockPos rack, float ax, float ay, float az, float[] dirs, byte[] kinds,
                              int state, int lockKind, float lx, float ly, float lz,
                              BlockPos seat, int flight, int remaining, int flags) {
        if (seat == null || flight < 0 || remaining < 0 || remaining > 600 || (flags & ~31) != 0
                || state < 0 || state > 3) throw new IllegalArgumentException("ARM status");
        this.seat = seat.immutable();
        this.flight = flight;
        this.remaining = remaining;
        this.flags = flags;
        this.rack = rack == null ? BlockPos.ZERO : rack;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
        int n = Math.min(MAX, Math.min(kinds == null ? 0 : kinds.length, dirs == null ? 0 : dirs.length / 3));
        this.kinds = n == 0 ? NO_KINDS : new byte[n];
        this.dirs = n == 0 ? NO_DIRS : new float[n * 3];
        if (n > 0) {
            System.arraycopy(kinds, 0, this.kinds, 0, n);
            System.arraycopy(dirs, 0, this.dirs, 0, n * 3);
        }
        this.state = state;
        this.lockKind = lockKind;
        this.lx = lx;
        this.ly = ly;
        this.lz = lz;
    }

    public int count() {
        return kinds.length;
    }

    public static void encode(ArmSeekerHudPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.rack);
        buf.writeFloat(p.ax);
        buf.writeFloat(p.ay);
        buf.writeFloat(p.az);
        buf.writeVarInt(p.kinds.length);
        for (int i = 0; i < p.kinds.length; i++) {
            buf.writeFloat(p.dirs[i * 3]);
            buf.writeFloat(p.dirs[i * 3 + 1]);
            buf.writeFloat(p.dirs[i * 3 + 2]);
            buf.writeByte(p.kinds[i]);
        }
        buf.writeByte(p.state);
        buf.writeByte(p.lockKind);
        buf.writeFloat(p.lx);
        buf.writeFloat(p.ly);
        buf.writeFloat(p.lz);
        buf.writeBlockPos(p.seat);
        buf.writeVarInt(p.flight);
        buf.writeVarInt(p.remaining);
        buf.writeByte(p.flags);
    }

    public static ArmSeekerHudPacket decode(FriendlyByteBuf buf) {
        BlockPos rack = buf.readBlockPos();
        float ax = buf.readFloat(), ay = buf.readFloat(), az = buf.readFloat();
        int n = buf.readVarInt();
        if (n < 0 || n > MAX) throw new IllegalArgumentException("arm seeker emitters " + n);
        float[] dirs = n == 0 ? NO_DIRS : new float[n * 3];
        byte[] kinds = n == 0 ? NO_KINDS : new byte[n];
        for (int i = 0; i < n; i++) {
            dirs[i * 3] = buf.readFloat();
            dirs[i * 3 + 1] = buf.readFloat();
            dirs[i * 3 + 2] = buf.readFloat();
            kinds[i] = buf.readByte();
        }
        int state = buf.readUnsignedByte();
        int lockKind = buf.readUnsignedByte();
        return new ArmSeekerHudPacket(rack, ax, ay, az, dirs, kinds, state, lockKind,
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBlockPos(),
                buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte());
    }

    public static void handle(ArmSeekerHudPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("armSeekerHud", ArmSeekerHudPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
