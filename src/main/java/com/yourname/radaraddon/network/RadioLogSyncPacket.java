package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import com.yourname.radaraddon.radio.RadioLogEntry;

/** S2C：电报日志同步 */
public class RadioLogSyncPacket {
    public final boolean fullReplace;
    public final List<RadioLogEntry> entries;

    public RadioLogSyncPacket(boolean fullReplace, List<RadioLogEntry> entries) {
        this.fullReplace = fullReplace;
        this.entries = entries;
    }

    public static RadioLogSyncPacket single(RadioLogEntry e) {
        return new RadioLogSyncPacket(false, List.of(e));
    }

    public static RadioLogSyncPacket full(List<RadioLogEntry> list) {
        List<RadioLogEntry> out = new ArrayList<>(list.size());
        for (RadioLogEntry e : list) out.add(e);
        return new RadioLogSyncPacket(true, out);
    }

    public static void encode(RadioLogSyncPacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.fullReplace);
        b.writeVarInt(p.entries.size());
        for (RadioLogEntry e : p.entries) {
            b.writeVarInt(e.freq);
            b.writeUtf(e.callsign, 16);
            b.writeUtf(e.text, 96);
            b.writeLong(e.ms);
            b.writeBoolean(e.urgent);
        }
    }

    public static RadioLogSyncPacket decode(FriendlyByteBuf b) {
        boolean full = b.readBoolean();
        int n = b.readVarInt();
        List<RadioLogEntry> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new RadioLogEntry(b.readVarInt(), b.readUtf(16), b.readUtf(96), b.readLong(), b.readBoolean()));
        }
        return new RadioLogSyncPacket(full, list);
    }

    public static void handle(RadioLogSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("radioLogSync", RadioLogSyncPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
