package com.yourname.radaraddon.network;

import com.yourname.radaraddon.display.TacOsDesktopSnap;
import com.yourname.radaraddon.display.TacOsPlaySnap;
import com.yourname.radaraddon.display.TacOsPointerSnap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C：战术电脑桌面 / 光标 / 小游戏。
 * kind 位：1 desk, 2 pointers, 4 play。BOTH=3 仍是桌面+光标。
 */
public class TacOsSyncPacket {

    public static final byte KIND_DESK = 1;
    public static final byte KIND_POINTERS = 2;
    public static final byte KIND_BOTH = 3;
    public static final byte KIND_PLAY = 4;
    public static final byte KIND_ALL = 7;
    public static final int MAX_POINTERS = 8;

    public final BlockPos display;
    public final byte kind;
    public final TacOsDesktopSnap desk;
    public final List<TacOsPointerSnap> pointers;
    public final TacOsPlaySnap play;

    public TacOsSyncPacket(BlockPos display, byte kind, TacOsDesktopSnap desk, List<TacOsPointerSnap> pointers) {
        this(display, kind, desk, pointers, null);
    }

    public TacOsSyncPacket(BlockPos display, byte kind, TacOsDesktopSnap desk,
                           List<TacOsPointerSnap> pointers, TacOsPlaySnap play) {
        this.display = display;
        this.kind = kind;
        this.desk = desk;
        this.pointers = pointers != null ? pointers : List.of();
        this.play = play;
    }

    public static TacOsSyncPacket desk(BlockPos display, TacOsDesktopSnap snap) {
        return new TacOsSyncPacket(display, KIND_DESK, snap, List.of(), null);
    }

    public static TacOsSyncPacket pointers(BlockPos display, List<TacOsPointerSnap> ptrs) {
        return new TacOsSyncPacket(display, KIND_POINTERS, null, ptrs, null);
    }

    public static TacOsSyncPacket both(BlockPos display, TacOsDesktopSnap snap, List<TacOsPointerSnap> ptrs) {
        return new TacOsSyncPacket(display, KIND_BOTH, snap, ptrs, null);
    }

    public static TacOsSyncPacket play(BlockPos display, TacOsPlaySnap snap) {
        return new TacOsSyncPacket(display, KIND_PLAY, null, List.of(), snap);
    }

    public static TacOsSyncPacket all(BlockPos display, TacOsDesktopSnap snap,
                                      List<TacOsPointerSnap> ptrs, TacOsPlaySnap play) {
        return new TacOsSyncPacket(display, KIND_ALL, snap, ptrs, play);
    }

    public boolean hasDesk() {
        return (kind & KIND_DESK) != 0;
    }

    public boolean hasPointers() {
        return (kind & KIND_POINTERS) != 0;
    }

    public boolean hasPlay() {
        return (kind & KIND_PLAY) != 0;
    }

    public static void encode(TacOsSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.display);
        buf.writeByte(p.kind);
        if (p.hasDesk()) {
            TacOsDesktopSnap.write(buf, p.desk);
        }
        if (p.hasPointers()) {
            int n = Math.min(MAX_POINTERS, p.pointers.size());
            buf.writeByte(n);
            int i = 0;
            for (TacOsPointerSnap ptr : p.pointers) {
                if (i++ >= n) break;
                TacOsPointerSnap.write(buf, ptr != null ? ptr : new TacOsPointerSnap());
            }
        }
        if (p.hasPlay()) {
            TacOsPlaySnap.write(buf, p.play);
        }
    }

    public static TacOsSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        byte kind = buf.readByte();
        TacOsDesktopSnap desk = null;
        List<TacOsPointerSnap> ptrs = List.of();
        TacOsPlaySnap play = null;
        if ((kind & KIND_DESK) != 0) {
            desk = TacOsDesktopSnap.read(buf);
        }
        if ((kind & KIND_POINTERS) != 0) {
            int n = Math.min(MAX_POINTERS, buf.readUnsignedByte());
            ptrs = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                ptrs.add(TacOsPointerSnap.read(buf));
            }
        }
        if ((kind & KIND_PLAY) != 0) {
            play = TacOsPlaySnap.read(buf);
        }
        return new TacOsSyncPacket(pos, kind, desk, ptrs, play);
    }

    public static void handle(TacOsSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("tacOsSync", TacOsSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
