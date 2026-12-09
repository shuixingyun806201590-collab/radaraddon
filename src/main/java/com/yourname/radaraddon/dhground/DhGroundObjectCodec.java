package com.yourname.radaraddon.dhground;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** Bounded binary body shared by network and the observed cache. No Minecraft or compression dependency. */
public final class DhGroundObjectCodec {
    public static final int HEADER_BYTES = 22 + DhGroundObjectChunk.COLUMNS;
    public static final int MAX_BYTES = HEADER_BYTES + DhGroundObjectChunk.MAX_SPANS * 8;
    private DhGroundObjectCodec() {}

    public static byte[] encode(DhGroundObjectChunk chunk) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(HEADER_BYTES + chunk.size() * 8);
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(chunk.chunkX); out.writeInt(chunk.chunkZ);
            out.writeShort(chunk.minY); out.writeShort(chunk.maxY); out.writeLong(chunk.revision); out.writeShort(chunk.size());
            for (int c = 0; c < DhGroundObjectChunk.COLUMNS; c++) out.writeByte(chunk.end(c) - chunk.offset(c));
            for (int i = 0; i < chunk.size(); i++) {
                out.writeShort(chunk.bottom(i)); out.writeShort(chunk.top(i));
                int rgb = chunk.color(i); out.writeByte(rgb >> 16); out.writeByte(rgb >> 8); out.writeByte(rgb);
                out.writeByte(chunk.kind(i));
            }
            return bytes.toByteArray();
        } catch (IOException impossible) { throw new IllegalStateException(impossible); }
    }

    public static DhGroundObjectChunk decode(byte[] bytes) {
        if (bytes.length < HEADER_BYTES || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Observed chunk payload length");
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
            int cx = in.readInt(), cz = in.readInt(), min = in.readShort(), max = in.readShort();
            long revision = in.readLong(); int count = in.readUnsignedShort();
            if (count > DhGroundObjectChunk.MAX_SPANS || bytes.length != HEADER_BYTES + count * 8)
                throw new IllegalArgumentException("Observed chunk span count/length");
            int[] offsets = new int[DhGroundObjectChunk.COLUMNS + 1];
            for (int c = 0; c < DhGroundObjectChunk.COLUMNS; c++) {
                int n = in.readUnsignedByte();
                if (n > DhGroundObjectChunk.MAX_COLUMN_SPANS || offsets[c] + n > count)
                    throw new IllegalArgumentException("Observed chunk column count");
                offsets[c + 1] = offsets[c] + n;
            }
            if (offsets[DhGroundObjectChunk.COLUMNS] != count) throw new IllegalArgumentException("Observed chunk column sum");
            short[] bottom = new short[count], top = new short[count]; int[] rgb = new int[count]; byte[] kind = new byte[count];
            for (int i = 0; i < count; i++) {
                bottom[i] = in.readShort(); top[i] = in.readShort();
                rgb[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte(); kind[i] = in.readByte();
            }
            return new DhGroundObjectChunk(cx, cz, min, max, revision, offsets, bottom, top, rgb, kind);
        } catch (IOException e) { throw new IllegalArgumentException("Truncated observed chunk", e); }
    }
}
