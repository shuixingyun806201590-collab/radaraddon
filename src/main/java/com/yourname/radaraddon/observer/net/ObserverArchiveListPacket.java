package com.yourname.radaraddon.observer.net;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server -> operator (OBS-07, observer channel v4, id 4): the server recordings, newest first (≤ MAX_ENTRIES, ≤ 48 segments each), or a
 * refusal / failure message (ok=false, also used when a download fails). Worst case ~160 KiB; sent only on request. Top-level record.
 */
public record ObserverArchiveListPacket(boolean ok, String message, List<ObserverArchiveEntry> entries) {
    public static final int MAX_ENTRIES = 32, MAX_MESSAGE = 200;

    public ObserverArchiveListPacket {
        if (message == null || message.length() > MAX_MESSAGE || entries == null || entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("Invalid archive list");
        entries = List.copyOf(entries);
        for (ObserverArchiveEntry e : entries) if (e == null || !e.valid()) throw new IllegalArgumentException("Invalid archive entry");
    }

    public static void encode(ObserverArchiveListPacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.ok);
        b.writeUtf(p.message, MAX_MESSAGE);
        b.writeVarInt(p.entries.size());
        for (ObserverArchiveEntry e : p.entries) {
            b.writeUtf(e.id(), ObserverArchiveEntry.MAX_ID);
            b.writeUtf(e.name(), ObserverArchiveEntry.MAX_NAME);
            b.writeUtf(e.startedBy(), ObserverArchiveEntry.MAX_BY);
            b.writeLong(e.startedAtEpochMs());
            b.writeLong(e.durationMs());
            b.writeBoolean(e.finished());
            b.writeLong(e.bytes());
            b.writeVarInt(e.segments().size());
            for (ObserverArchiveSegment s : e.segments()) {
                b.writeUtf(s.dimension(), ObserverArchiveSegment.MAX_DIMENSION);
                b.writeVarInt(s.index());
                b.writeUtf(s.file(), ObserverArchiveSegment.MAX_FILE);
                b.writeLong(s.bytes());
                b.writeLong(s.startMs());
                b.writeLong(s.durationMs());
            }
        }
    }

    public static ObserverArchiveListPacket decode(FriendlyByteBuf b) {
        try {
            boolean ok = b.readBoolean();
            String message = b.readUtf(MAX_MESSAGE);
            int n = b.readVarInt();
            if (n < 0 || n > MAX_ENTRIES) throw new DecoderException("Archive entries exceed limit");
            List<ObserverArchiveEntry> entries = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                String id = b.readUtf(ObserverArchiveEntry.MAX_ID), name = b.readUtf(ObserverArchiveEntry.MAX_NAME), by = b.readUtf(ObserverArchiveEntry.MAX_BY);
                long started = b.readLong(), duration = b.readLong();
                boolean finished = b.readBoolean();
                long bytes = b.readLong();
                int m = b.readVarInt();
                if (m < 0 || m > ObserverArchiveEntry.MAX_SEGMENTS) throw new DecoderException("Archive segments exceed limit");
                List<ObserverArchiveSegment> segments = new ArrayList<>(m);
                for (int j = 0; j < m; j++) segments.add(new ObserverArchiveSegment(b.readUtf(ObserverArchiveSegment.MAX_DIMENSION), b.readVarInt(),
                        b.readUtf(ObserverArchiveSegment.MAX_FILE), b.readLong(), b.readLong(), b.readLong()));
                entries.add(new ObserverArchiveEntry(id, name, by, started, duration, finished, bytes, segments));
            }
            if (b.readableBytes() != 0) throw new DecoderException("Trailing archive list data");
            return new ObserverArchiveListPacket(ok, message, entries);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new DecoderException("Malformed archive list", ex);
        }
    }

    public static void handle(ObserverArchiveListPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> ObserverClientBridge.acceptArchive(p));
        c.setPacketHandled(true);
    }
}
