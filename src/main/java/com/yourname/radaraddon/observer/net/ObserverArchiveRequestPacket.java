package com.yourname.radaraddon.observer.net;

import com.yourname.radaraddon.observer.record.ReplayRecordArchive;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client -> server (OBS-07, observer channel v4, id 3): LIST the server recordings, FETCH one listed segment (recording id + segment file
 * name, both checked against the recording's manifest on the IO thread), CANCEL a running download. Operators only (checked by the
 * server). Top-level record.
 */
public record ObserverArchiveRequestPacket(int action, String recordingId, String file) {
    public static final int LIST = 0, FETCH = 1, CANCEL = 2;
    public static final int MAX_ID = ObserverArchiveEntry.MAX_ID, MAX_FILE = ObserverArchiveSegment.MAX_FILE;

    public boolean valid() {
        if (action < LIST || action > CANCEL || recordingId == null || file == null || recordingId.length() > MAX_ID || file.length() > MAX_FILE) return false;
        return action == FETCH ? !recordingId.isEmpty() && !file.isEmpty() : recordingId.isEmpty() && file.isEmpty();
    }

    public static void encode(ObserverArchiveRequestPacket p, FriendlyByteBuf b) {
        if (!p.valid()) throw new IllegalArgumentException("Invalid archive request");
        b.writeByte(p.action);
        b.writeUtf(p.recordingId, MAX_ID);
        b.writeUtf(p.file, MAX_FILE);
    }

    public static ObserverArchiveRequestPacket decode(FriendlyByteBuf b) {
        try {
            ObserverArchiveRequestPacket p = new ObserverArchiveRequestPacket(b.readUnsignedByte(), b.readUtf(MAX_ID), b.readUtf(MAX_FILE));
            if (b.readableBytes() != 0) throw new DecoderException("Trailing archive request data");
            if (!p.valid()) throw new DecoderException("Invalid archive request");
            return p;
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new DecoderException("Malformed archive request", ex);
        }
    }

    public static void handle(ObserverArchiveRequestPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> { if (c.getSender() != null) ReplayRecordArchive.request(c.getSender(), p); });
        c.setPacketHandled(true);
    }
}
