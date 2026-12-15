package com.yourname.radaraddon.dhground;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Bounded binary body shared by network and the observed cache. No Minecraft or compression dependency. */
public final class DhGroundObjectCodec {
    public static final int MAGIC = 0x4f424a32, VERSION = 3, SPAN_BYTES = 16;
    public static final int HEADER_BYTES = 29 + DhGroundObjectChunk.COLUMNS;
    public static final int MAX_BYTES = HEADER_BYTES + DhGroundObjectChunk.MAX_SPANS * SPAN_BYTES
            + DhGroundObjectChunk.MAX_MATERIALS * (3 + DhGroundObjectChunk.MAX_MATERIAL_BYTES);
    private DhGroundObjectCodec() {}

    public static byte[] encode(DhGroundObjectChunk chunk) {
        // Same big-endian wire and disk format. Write directly into the exactly
        // sized body instead of synchronizing on a stream per byte and copying it.
        ByteBuffer out = ByteBuffer.allocate(encodedSize(chunk));
        out.putInt(MAGIC).put((byte)VERSION).putInt(chunk.chunkX).putInt(chunk.chunkZ);
        out.putShort((short)chunk.minY).putShort((short)chunk.maxY).putLong(chunk.revision)
                .putShort((short)chunk.size()).putShort((short)chunk.materialCount());
        for (int c = 0; c < DhGroundObjectChunk.COLUMNS; c++) out.put((byte)(chunk.end(c) - chunk.offset(c)));
        for (int p = 0; p < chunk.materialCount(); p++) {
            byte[] name = chunk.materialName(p).getBytes(StandardCharsets.UTF_8);
            out.put((byte)chunk.materialTint(p)).putShort((short)name.length).put(name);
        }
        for (int i = 0; i < chunk.size(); i++) {
            out.putShort((short)chunk.bottom(i)).putShort((short)chunk.top(i));
            out.putInt(chunk.color(i) << 8 | chunk.kind(i)).putShort((short)chunk.materialIndex(i));
            for (int face = 0; face < DhGroundObjectChunk.FACE_COUNT; face++) out.put((byte)chunk.light(i, face));
        }
        if (out.hasRemaining()) throw new IllegalStateException("Object payload length mismatch");
        return out.array();
    }

    public static int encodedSize(DhGroundObjectChunk chunk) {
        return HEADER_BYTES + chunk.size() * SPAN_BYTES + chunk.paletteWireBytes();
    }

    public static DhGroundObjectChunk decode(byte[] bytes) {
        if (bytes.length < HEADER_BYTES || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Observed chunk payload length");
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
            if (in.readInt() != MAGIC || in.readUnsignedByte() != VERSION)
                throw new IllegalArgumentException("Unsupported object data format");
            int cx = in.readInt(), cz = in.readInt(), min = in.readShort(), max = in.readShort();
            long revision = in.readLong(); int count = in.readUnsignedShort();
            int paletteCount = in.readUnsignedShort();
            if (count > DhGroundObjectChunk.MAX_SPANS || paletteCount > DhGroundObjectChunk.MAX_MATERIALS
                    || (count != 0 && paletteCount == 0) || bytes.length < HEADER_BYTES + count * SPAN_BYTES + paletteCount * 3)
                throw new IllegalArgumentException("Observed chunk span count/length");
            int[] offsets = new int[DhGroundObjectChunk.COLUMNS + 1];
            for (int c = 0; c < DhGroundObjectChunk.COLUMNS; c++) {
                int n = in.readUnsignedByte();
                if (n > DhGroundObjectChunk.MAX_COLUMN_SPANS || offsets[c] + n > count)
                    throw new IllegalArgumentException("Observed chunk column count");
                offsets[c + 1] = offsets[c] + n;
            }
            if (offsets[DhGroundObjectChunk.COLUMNS] != count) throw new IllegalArgumentException("Observed chunk column sum");
            String[] palette = new String[paletteCount]; byte[] tints = new byte[paletteCount];
            for (int p = 0; p < paletteCount; p++) {
                tints[p] = in.readByte(); int size = in.readUnsignedShort();
                if (size > DhGroundObjectChunk.MAX_MATERIAL_BYTES || size > in.available() - count * SPAN_BYTES)
                    throw new IllegalArgumentException("Object palette string exceeds body");
                byte[] utf8 = in.readNBytes(size);
                if (utf8.length != size) throw new IllegalArgumentException("Truncated object palette string");
                palette[p] = decodeUtf8(utf8);
            }
            if (in.available() != count * SPAN_BYTES) throw new IllegalArgumentException("Object payload length mismatch");
            short[] bottom = new short[count], top = new short[count]; int[] rgb = new int[count]; byte[] kind = new byte[count];
            short[] ids = new short[count]; byte[] lights = new byte[count * DhGroundObjectChunk.FACE_COUNT];
            for (int i = 0; i < count; i++) {
                bottom[i] = in.readShort(); top[i] = in.readShort();
                rgb[i] = (in.readUnsignedByte() << 16) | (in.readUnsignedByte() << 8) | in.readUnsignedByte(); kind[i] = in.readByte();
                ids[i] = in.readShort();
                for (int face = 0; face < DhGroundObjectChunk.FACE_COUNT; face++) lights[i * DhGroundObjectChunk.FACE_COUNT + face] = in.readByte();
            }
            return new DhGroundObjectChunk(cx, cz, min, max, revision, offsets, bottom, top, rgb, kind, palette, tints, ids, lights);
        } catch (IOException e) { throw new IllegalArgumentException("Truncated observed chunk", e); }
    }

    private static String decodeUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) { throw new IllegalArgumentException("Invalid material UTF-8", e); }
    }
}
