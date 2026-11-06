package com.yourname.radaraddon.observer.net;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.Arrays;
import java.util.function.Supplier;

/**
 * Server -> operator (OBS-07, observer channel v4, id 5): one CHUNK-byte piece of a downloaded segment file, in order. total is the file
 * size (≤ MAX_TOTAL, the client codec's file limit), count = ceil(total / CHUNK); every piece but the last is exactly CHUNK bytes.
 * Two pieces per tick per download (~1.2 MiB/s). Top-level record.
 */
public record ObserverArchiveChunkPacket(int ticket, String recordingId, String file, int index, int count, int total, byte[] data) {
    public static final int CHUNK = 30 * 1024;
    public static final int MAX_TOTAL = 96 * 1024 * 1024;

    public static int count(int total) {
        return Math.max(1, (total + CHUNK - 1) / CHUNK);
    }

    public boolean valid() {
        if (ticket <= 0 || recordingId == null || recordingId.isEmpty() || recordingId.length() > ObserverArchiveEntry.MAX_ID
                || file == null || file.isEmpty() || file.length() > ObserverArchiveSegment.MAX_FILE || data == null
                || total < 0 || total > MAX_TOTAL || count != count(total) || index < 0 || index >= count) return false;
        int expected = index < count - 1 ? CHUNK : total - (count - 1) * CHUNK;
        return data.length == expected;
    }

    public static void encode(ObserverArchiveChunkPacket p, FriendlyByteBuf b) {
        if (!p.valid()) throw new IllegalArgumentException("Invalid archive chunk");
        b.writeVarInt(p.ticket);
        b.writeUtf(p.recordingId, ObserverArchiveEntry.MAX_ID);
        b.writeUtf(p.file, ObserverArchiveSegment.MAX_FILE);
        b.writeVarInt(p.index);
        b.writeVarInt(p.count);
        b.writeVarInt(p.total);
        b.writeByteArray(p.data);
    }

    public static ObserverArchiveChunkPacket decode(FriendlyByteBuf b) {
        try {
            ObserverArchiveChunkPacket p = new ObserverArchiveChunkPacket(b.readVarInt(), b.readUtf(ObserverArchiveEntry.MAX_ID),
                    b.readUtf(ObserverArchiveSegment.MAX_FILE), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readByteArray(CHUNK));
            if (b.readableBytes() != 0) throw new DecoderException("Trailing archive chunk data");
            if (!p.valid()) throw new DecoderException("Invalid archive chunk");
            return p;
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new DecoderException("Malformed archive chunk", ex);
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ObserverArchiveChunkPacket p && ticket == p.ticket && index == p.index && count == p.count && total == p.total
                && recordingId.equals(p.recordingId) && file.equals(p.file) && Arrays.equals(data, p.data);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * ticket + index) + Arrays.hashCode(data);
    }

    public static void handle(ObserverArchiveChunkPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> ObserverClientBridge.acceptChunk(p));
        c.setPacketHandled(true);
    }
}
