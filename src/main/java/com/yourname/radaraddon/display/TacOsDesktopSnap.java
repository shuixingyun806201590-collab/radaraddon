package com.yourname.radaraddon.display;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;

/**
 * TAC-OS 整桌面。独立顶层类，供 C2S/S2C 共用。
 */
public final class TacOsDesktopSnap {

    public static final int MAX_WINS = 32;

    public int iconPage;
    public boolean dockCollapsed;
    public int zTop;
    public long missionStartMs;
    public TacOsWinSnap[] wins = new TacOsWinSnap[0];

    public TacOsDesktopSnap() {}

    public boolean hasWindows() {
        return wins != null && wins.length > 0;
    }

    public static void write(FriendlyByteBuf buf, TacOsDesktopSnap s) {
        if (s == null) {
            buf.writeBoolean(false);
            return;
        }
        buf.writeBoolean(true);
        buf.writeByte(Mth.clamp(s.iconPage, 0, 15));
        buf.writeBoolean(s.dockCollapsed);
        buf.writeVarInt(Mth.clamp(s.zTop, 0, 4096));
        buf.writeLong(s.missionStartMs);
        TacOsWinSnap[] wins = s.wins != null ? s.wins : new TacOsWinSnap[0];
        int n = Math.min(MAX_WINS, wins.length);
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            TacOsWinSnap w = wins[i] != null ? wins[i] : new TacOsWinSnap();
            TacOsWinSnap.writeOne(buf, w);
        }
    }

    public static TacOsDesktopSnap read(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        TacOsDesktopSnap s = new TacOsDesktopSnap();
        s.iconPage = buf.readUnsignedByte();
        s.dockCollapsed = buf.readBoolean();
        s.zTop = buf.readVarInt();
        s.missionStartMs = buf.readLong();
        int n = Math.min(MAX_WINS, buf.readUnsignedByte());
        s.wins = new TacOsWinSnap[n];
        for (int i = 0; i < n; i++) {
            s.wins[i] = TacOsWinSnap.readOne(buf);
        }
        return s;
    }
}
