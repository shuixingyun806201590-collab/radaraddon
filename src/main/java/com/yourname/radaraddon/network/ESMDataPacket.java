package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ew.EwPodSnap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ESMDataPacket {
    public final BlockPos pos;
    public final int threatDirection;
    public final boolean isLocked;
    public final int threatLevel;
    public final int chaffCooldown;
    public final int jammingCooldown;
    public final int jammingRemaining;
    public final boolean powered;
    public final boolean deceptionActive;
    public final int deceptionCooldown;
    public final int deceptionRemaining;
    public final int missileDir;
    public final boolean missileActive;
    public final int chaffCount;
    public final boolean chaffDispensing;
    public final byte rwrKind;
    /** 协议 324：末尾吊舱遥测。协议 325：再追加 rwrPacked。 */
    public final EwPodSnap ew;
    public final int rwrPacked;

    public ESMDataPacket(BlockPos pos, int threatDirection, boolean isLocked, int threatLevel,
                         int chaffCooldown, int jammingCooldown, int jammingRemaining, boolean powered,
                         boolean deceptionActive, int deceptionCooldown, int deceptionRemaining,
                         int missileDir, boolean missileActive) {
        this(pos, threatDirection, isLocked, threatLevel, chaffCooldown, jammingCooldown, jammingRemaining, powered,
                deceptionActive, deceptionCooldown, deceptionRemaining, missileDir, missileActive, 0, false);
    }

    public ESMDataPacket(BlockPos pos, int threatDirection, boolean isLocked, int threatLevel,
                         int chaffCooldown, int jammingCooldown, int jammingRemaining, boolean powered,
                         boolean deceptionActive, int deceptionCooldown, int deceptionRemaining,
                         int missileDir, boolean missileActive,
                         int chaffCount, boolean chaffDispensing) {
        this(pos, threatDirection, isLocked, threatLevel, chaffCooldown, jammingCooldown, jammingRemaining, powered,
                deceptionActive, deceptionCooldown, deceptionRemaining, missileDir, missileActive,
                chaffCount, chaffDispensing, (byte) 0);
    }

    public ESMDataPacket(BlockPos pos, int threatDirection, boolean isLocked, int threatLevel,
                         int chaffCooldown, int jammingCooldown, int jammingRemaining, boolean powered,
                         boolean deceptionActive, int deceptionCooldown, int deceptionRemaining,
                         int missileDir, boolean missileActive,
                         int chaffCount, boolean chaffDispensing, byte rwrKind) {
        this(pos, threatDirection, isLocked, threatLevel, chaffCooldown, jammingCooldown, jammingRemaining, powered,
                deceptionActive, deceptionCooldown, deceptionRemaining, missileDir, missileActive,
                chaffCount, chaffDispensing, rwrKind, EwPodSnap.EMPTY);
    }

    public ESMDataPacket(BlockPos pos, int threatDirection, boolean isLocked, int threatLevel,
                         int chaffCooldown, int jammingCooldown, int jammingRemaining, boolean powered,
                         boolean deceptionActive, int deceptionCooldown, int deceptionRemaining,
                         int missileDir, boolean missileActive,
                         int chaffCount, boolean chaffDispensing, byte rwrKind, EwPodSnap ew) {
        this(pos, threatDirection, isLocked, threatLevel, chaffCooldown, jammingCooldown, jammingRemaining, powered,
                deceptionActive, deceptionCooldown, deceptionRemaining, missileDir, missileActive,
                chaffCount, chaffDispensing, rwrKind, ew, 0);
    }

    public ESMDataPacket(BlockPos pos, int threatDirection, boolean isLocked, int threatLevel,
                         int chaffCooldown, int jammingCooldown, int jammingRemaining, boolean powered,
                         boolean deceptionActive, int deceptionCooldown, int deceptionRemaining,
                         int missileDir, boolean missileActive,
                         int chaffCount, boolean chaffDispensing, byte rwrKind, EwPodSnap ew, int rwrPacked) {
        this.pos = pos;
        this.threatDirection = threatDirection;
        this.isLocked = isLocked;
        this.threatLevel = threatLevel;
        this.chaffCooldown = chaffCooldown;
        this.jammingCooldown = jammingCooldown;
        this.jammingRemaining = jammingRemaining;
        this.powered = powered;
        this.deceptionActive = deceptionActive;
        this.deceptionCooldown = deceptionCooldown;
        this.deceptionRemaining = deceptionRemaining;
        this.missileDir = missileDir;
        this.missileActive = missileActive;
        this.chaffCount = chaffCount;
        this.chaffDispensing = chaffDispensing;
        this.rwrKind = rwrKind;
        this.ew = ew == null ? EwPodSnap.EMPTY : ew;
        this.rwrPacked = rwrPacked;
    }

    public static void encode(ESMDataPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeInt(pkt.threatDirection);
        buf.writeBoolean(pkt.isLocked);
        buf.writeInt(pkt.threatLevel);
        buf.writeInt(pkt.chaffCooldown);
        buf.writeInt(pkt.jammingCooldown);
        buf.writeInt(pkt.jammingRemaining);
        buf.writeBoolean(pkt.powered);
        buf.writeBoolean(pkt.deceptionActive);
        buf.writeInt(pkt.deceptionCooldown);
        buf.writeInt(pkt.deceptionRemaining);
        buf.writeInt(pkt.missileDir);
        buf.writeBoolean(pkt.missileActive);
        buf.writeInt(pkt.chaffCount);
        buf.writeBoolean(pkt.chaffDispensing);
        buf.writeByte(pkt.rwrKind);
        EwPodSnap.write(buf, pkt.ew);
        buf.writeInt(pkt.rwrPacked);
    }

    public static ESMDataPacket decode(FriendlyByteBuf buf) {
        return new ESMDataPacket(
                buf.readBlockPos(),
                buf.readInt(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readBoolean(),
                buf.readByte(),
                EwPodSnap.read(buf),
                buf.readInt()
        );
    }

    public static void handle(ESMDataPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("esmData", ESMDataPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
