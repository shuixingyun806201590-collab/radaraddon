package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class AntennaDirectoryPacket {
    public static final byte RESULT_NONE = 0;
    public static final byte RESULT_OK = 1;
    public static final byte RESULT_DENY_IFF = 2;
    public static final byte RESULT_DENY_RANGE = 3;
    public static final byte RESULT_BUSY = 4;
    public static final byte RESULT_LOST = 5;
    public static final byte RESULT_NOT_FOUND = 6;
    public static final byte RESULT_TAKEN = 7;

    public final BlockPos console;
    public final BlockPos bound;
    public final boolean exclusive;
    public final boolean lost;
    public final List<AntennaDirectoryRow> rows;
    public final byte bindResult;
    public final boolean remoteRf;
    /** 控制台此刻实际在用的碟/阵面（显式绑定或同舰自动）；没有则 null。协议 372 起。 */
    public final BlockPos active;

    public AntennaDirectoryPacket(BlockPos console, BlockPos bound, boolean exclusive, boolean lost, List<AntennaDirectoryRow> rows) {
        this(console, bound, exclusive, lost, rows, RESULT_NONE, false);
    }

    public AntennaDirectoryPacket(BlockPos console, BlockPos bound, boolean exclusive, boolean lost,
                                  List<AntennaDirectoryRow> rows, byte bindResult, boolean remoteRf) {
        this(console, bound, exclusive, lost, rows, bindResult, remoteRf, null);
    }

    public AntennaDirectoryPacket(BlockPos console, BlockPos bound, boolean exclusive, boolean lost,
                                  List<AntennaDirectoryRow> rows, byte bindResult, boolean remoteRf,
                                  BlockPos active) {
        this.console = console;
        this.bound = bound;
        this.exclusive = exclusive;
        this.lost = lost;
        this.rows = rows != null ? rows : List.of();
        this.bindResult = bindResult;
        this.remoteRf = remoteRf;
        this.active = active;
    }

    public static String resultLabel(byte result) {
        return switch (result) {
            case RESULT_OK -> "OK";
            case RESULT_DENY_IFF -> "DENY IFF";
            case RESULT_DENY_RANGE -> "DENY RANGE";
            case RESULT_BUSY -> "BUSY";
            case RESULT_LOST -> "LOST";
            case RESULT_NOT_FOUND -> "NOT FOUND";
            case RESULT_TAKEN -> "TAKEN";
            default -> "";
        };
    }

    public static void encode(AntennaDirectoryPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.console);
        buf.writeBoolean(pkt.bound != null);
        if (pkt.bound != null) buf.writeBlockPos(pkt.bound);
        buf.writeBoolean(pkt.exclusive);
        buf.writeBoolean(pkt.lost);
        buf.writeByte(pkt.bindResult);
        buf.writeBoolean(pkt.remoteRf);
        buf.writeBoolean(pkt.active != null);
        if (pkt.active != null) buf.writeBlockPos(pkt.active);
        int n = Math.min(16, pkt.rows.size());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            AntennaDirectoryRow r = pkt.rows.get(i);
            buf.writeBlockPos(r.pos());
            buf.writeUtf(r.callsign(), 8);
            buf.writeFloat(r.distM());
            buf.writeUtf(r.shipLabel(), 12);
            buf.writeByte(r.drive());
            buf.writeUtf(r.occupant(), 16);
            buf.writeBoolean(r.mine());
            buf.writeBoolean(r.myExcl());
            buf.writeBoolean(r.otherExcl());
            buf.writeBoolean(r.share());
            buf.writeBoolean(r.canBind());
        }
    }

    public static AntennaDirectoryPacket decode(FriendlyByteBuf buf) {
        BlockPos console = buf.readBlockPos();
        BlockPos bound = buf.readBoolean() ? buf.readBlockPos() : null;
        boolean exclusive = buf.readBoolean();
        boolean lost = buf.readBoolean();
        byte bindResult = buf.readByte();
        boolean remoteRf = buf.readBoolean();
        BlockPos active = buf.readBoolean() ? buf.readBlockPos() : null;
        int n = buf.readUnsignedByte();
        List<AntennaDirectoryRow> rows = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            rows.add(new AntennaDirectoryRow(buf.readBlockPos(), buf.readUtf(8), buf.readFloat(), buf.readUtf(12),
                    buf.readByte(), buf.readUtf(16), buf.readBoolean(), buf.readBoolean(),
                    buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
        }
        return new AntennaDirectoryPacket(console, bound, exclusive, lost, rows, bindResult, remoteRf, active);
    }

    public static void handle(AntennaDirectoryPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("antennaDirectory", AntennaDirectoryPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
