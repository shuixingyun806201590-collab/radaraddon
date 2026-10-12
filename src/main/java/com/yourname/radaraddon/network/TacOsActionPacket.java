package com.yourname.radaraddon.network;

import com.yourname.radaraddon.display.TacOsDesktopIndex;
import com.yourname.radaraddon.display.TacOsDesktopSnap;
import com.yourname.radaraddon.display.TacOsGrabLock;
import com.yourname.radaraddon.display.TacOsWinSnap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：战术电脑桌面 / 光标 / 小游戏 / RADIO / 按窗补丁 / 抢锁。
 * op: 0 HELLO, 1 DESK, 2 POINTER, 3 LEAVE, 4 GAME, 5 CRT, 6 WIN, 7 GRAB, 8 CHROME
 */
public class TacOsActionPacket {

    public static final byte HELLO = 0;
    public static final byte DESK = 1;
    public static final byte POINTER = 2;
    public static final byte LEAVE = 3;
    public static final byte GAME = 4;
    public static final byte CRT = 5;
    public static final byte WIN = 6;
    public static final byte GRAB = 7;
    public static final byte CHROME = 8;

    public final BlockPos display;
    public final byte op;
    public final TacOsDesktopSnap desk;
    public final float u;
    public final float v;
    public final byte gameKind;
    public final short gx;
    public final short gy;
    public final short gw;
    public final short gh;
    public final int extra;
    public final boolean crtOpen;
    public final TacOsWinSnap win;
    public final int grabSlot;
    public final byte grabKind;
    public final int iconPage;
    public final boolean dockCollapsed;
    public final int zTop;
    public final long missionStartMs;

    public TacOsActionPacket(BlockPos display, byte op, TacOsDesktopSnap desk, float u, float v) {
        this(display, op, desk, u, v, (byte) 0, (short) 0, (short) 0, (short) 0, (short) 0, 0, false,
                null, TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE, 0, false, 0, 0L);
    }

    public TacOsActionPacket(BlockPos display, byte op, TacOsDesktopSnap desk, float u, float v,
                             byte gameKind, short gx, short gy, short gw, short gh, int extra, boolean crtOpen,
                             TacOsWinSnap win, int grabSlot, byte grabKind,
                             int iconPage, boolean dockCollapsed, int zTop, long missionStartMs) {
        this.display = display;
        this.op = op;
        this.desk = desk;
        this.u = u;
        this.v = v;
        this.gameKind = gameKind;
        this.gx = gx;
        this.gy = gy;
        this.gw = gw;
        this.gh = gh;
        this.extra = extra;
        this.crtOpen = crtOpen;
        this.win = win;
        this.grabSlot = grabSlot;
        this.grabKind = grabKind;
        this.iconPage = iconPage;
        this.dockCollapsed = dockCollapsed;
        this.zTop = zTop;
        this.missionStartMs = missionStartMs;
    }

    public static TacOsActionPacket hello(BlockPos display) {
        return new TacOsActionPacket(display, HELLO, null, 0f, 0f);
    }

    public static TacOsActionPacket desk(BlockPos display, TacOsDesktopSnap snap) {
        return new TacOsActionPacket(display, DESK, snap, 0f, 0f);
    }

    public static TacOsActionPacket pointer(BlockPos display, float u, float v) {
        return new TacOsActionPacket(display, POINTER, null, u, v);
    }

    public static TacOsActionPacket leave(BlockPos display) {
        return new TacOsActionPacket(display, LEAVE, null, 0f, 0f);
    }

    public static TacOsActionPacket game(BlockPos display, byte kind, int lx, int ly, int bw, int bh, int extra) {
        return new TacOsActionPacket(display, GAME, null, 0f, 0f, kind,
                (short) Mth.clamp(lx, -512, 2048),
                (short) Mth.clamp(ly, -512, 2048),
                (short) Mth.clamp(bw, 8, 2048),
                (short) Mth.clamp(bh, 8, 2048),
                extra, false, null, TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE, 0, false, 0, 0L);
    }

    public static TacOsActionPacket crt(BlockPos display, boolean open) {
        return new TacOsActionPacket(display, CRT, null, 0f, 0f, (byte) 0,
                (short) 0, (short) 0, (short) 0, (short) 0, 0, open,
                null, TacOsGrabLock.SLOT_CRT, open ? TacOsGrabLock.KIND_CRT : TacOsGrabLock.KIND_NONE,
                0, false, 0, 0L);
    }

    public static TacOsActionPacket win(BlockPos display, TacOsWinSnap snap,
                                        int iconPage, boolean dockCollapsed, int zTop, long missionStartMs) {
        return new TacOsActionPacket(display, WIN, null, 0f, 0f, (byte) 0,
                (short) 0, (short) 0, (short) 0, (short) 0, 0, false,
                snap, TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE,
                iconPage, dockCollapsed, zTop, missionStartMs);
    }

    public static TacOsActionPacket grab(BlockPos display, int slot, byte kind) {
        return new TacOsActionPacket(display, GRAB, null, 0f, 0f, (byte) 0,
                (short) 0, (short) 0, (short) 0, (short) 0, 0, false,
                null, slot, kind, 0, false, 0, 0L);
    }

    public static TacOsActionPacket chrome(BlockPos display, int iconPage, boolean dockCollapsed,
                                           int zTop, long missionStartMs) {
        return new TacOsActionPacket(display, CHROME, null, 0f, 0f, (byte) 0,
                (short) 0, (short) 0, (short) 0, (short) 0, 0, false,
                null, TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE,
                iconPage, dockCollapsed, zTop, missionStartMs);
    }

    public static void encode(TacOsActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.display);
        buf.writeByte(p.op);
        if (p.op == DESK) {
            TacOsDesktopSnap.write(buf, p.desk);
        } else if (p.op == POINTER) {
            buf.writeFloat(p.u);
            buf.writeFloat(p.v);
        } else if (p.op == GAME) {
            buf.writeByte(p.gameKind);
            buf.writeShort(p.gx);
            buf.writeShort(p.gy);
            buf.writeShort(p.gw);
            buf.writeShort(p.gh);
            buf.writeVarInt(p.extra);
        } else if (p.op == CRT) {
            buf.writeBoolean(p.crtOpen);
        } else if (p.op == WIN) {
            TacOsWinSnap.writeOne(buf, p.win);
            writeChrome(buf, p);
        } else if (p.op == GRAB) {
            buf.writeByte(p.grabSlot & 0xFF);
            buf.writeByte(p.grabKind);
        } else if (p.op == CHROME) {
            writeChrome(buf, p);
        }
    }

    private static void writeChrome(FriendlyByteBuf buf, TacOsActionPacket p) {
        buf.writeByte(Mth.clamp(p.iconPage, 0, 15));
        buf.writeBoolean(p.dockCollapsed);
        buf.writeVarInt(Mth.clamp(p.zTop, 0, 4096));
        buf.writeLong(p.missionStartMs);
    }

    public static TacOsActionPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        byte op = buf.readByte();
        TacOsDesktopSnap desk = null;
        float u = 0f;
        float v = 0f;
        byte gameKind = 0;
        short gx = 0, gy = 0, gw = 0, gh = 0;
        int extra = 0;
        boolean crtOpen = false;
        TacOsWinSnap win = null;
        int grabSlot = TacOsGrabLock.SLOT_NONE;
        byte grabKind = TacOsGrabLock.KIND_NONE;
        int iconPage = 0;
        boolean dockCollapsed = false;
        int zTop = 0;
        long missionStartMs = 0L;
        if (op == DESK) {
            desk = TacOsDesktopSnap.read(buf);
        } else if (op == POINTER) {
            u = Mth.clamp(buf.readFloat(), 0f, 1f);
            v = Mth.clamp(buf.readFloat(), 0f, 1f);
        } else if (op == GAME) {
            gameKind = buf.readByte();
            gx = buf.readShort();
            gy = buf.readShort();
            gw = buf.readShort();
            gh = buf.readShort();
            extra = buf.readVarInt();
        } else if (op == CRT) {
            crtOpen = buf.readBoolean();
        } else if (op == WIN) {
            win = TacOsWinSnap.readOne(buf);
            iconPage = buf.readUnsignedByte();
            dockCollapsed = buf.readBoolean();
            zTop = buf.readVarInt();
            missionStartMs = buf.readLong();
        } else if (op == GRAB) {
            grabSlot = buf.readUnsignedByte();
            grabKind = buf.readByte();
        } else if (op == CHROME) {
            iconPage = buf.readUnsignedByte();
            dockCollapsed = buf.readBoolean();
            zTop = buf.readVarInt();
            missionStartMs = buf.readLong();
        }
        return new TacOsActionPacket(pos, op, desk, u, v, gameKind, gx, gy, gw, gh, extra, crtOpen,
                win, grabSlot, grabKind, iconPage, dockCollapsed, zTop, missionStartMs);
    }

    public static void handle(TacOsActionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || p.display == null) return;
            if (!(player.level() instanceof ServerLevel level)) return;
            switch (p.op) {
                case HELLO -> TacOsDesktopIndex.hello(player, level, p.display);
                case DESK -> TacOsDesktopIndex.applyDesk(player, level, p.display, p.desk);
                case POINTER -> TacOsDesktopIndex.applyPointer(player, level, p.display, p.u, p.v);
                case LEAVE -> TacOsDesktopIndex.leave(player, level, p.display);
                case GAME -> TacOsDesktopIndex.applyGame(player, level, p.display,
                        p.gameKind, p.gx, p.gy, p.gw, p.gh, p.extra);
                case CRT -> TacOsDesktopIndex.applyCrt(player, level, p.display, p.crtOpen);
                case WIN -> TacOsDesktopIndex.applyWin(player, level, p.display, p.win,
                        p.iconPage, p.dockCollapsed, p.zTop, p.missionStartMs);
                case GRAB -> TacOsDesktopIndex.applyGrab(player, level, p.display, p.grabSlot, p.grabKind);
                case CHROME -> TacOsDesktopIndex.applyChrome(player, level, p.display,
                        p.iconPage, p.dockCollapsed, p.zTop, p.missionStartMs);
                default -> {}
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
