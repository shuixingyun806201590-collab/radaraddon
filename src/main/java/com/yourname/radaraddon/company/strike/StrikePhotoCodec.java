package com.yourname.radaraddon.company.strike;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * 侦察照片编码：头 "RP" + 版本 1 + 边长(2 字节) + 每像素 4 bit（高半字节在前），整体 Deflate。
 * 解码严格限长（边长 16..256、压缩 ≤ {@link StrikeConfig#PHOTO_MAX_BYTES}），坏数据返回 null。
 */
public final class StrikePhotoCodec {

    private static final int VERSION = 1;

    private StrikePhotoCodec() {}

    public static byte[] encode(byte[] idx, int size) {
        if (idx == null || size < 16 || size > 256 || idx.length != size * size) throw new IllegalArgumentException("photo");
        int n = size * size;
        byte[] raw = new byte[5 + (n + 1) / 2];
        raw[0] = 'R';
        raw[1] = 'P';
        raw[2] = VERSION;
        raw[3] = (byte) (size >>> 8);
        raw[4] = (byte) size;
        for (int i = 0; i < n; i++) {
            int v = idx[i] & 0x0F;
            if ((i & 1) == 0) raw[5 + i / 2] = (byte) (v << 4);
            else raw[5 + i / 2] |= (byte) v;
        }
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            d.setInput(raw);
            d.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length / 2);
            byte[] buf = new byte[4096];
            while (!d.finished()) {
                int k = d.deflate(buf);
                out.write(buf, 0, k);
            }
            return out.toByteArray();
        } finally {
            d.end();
        }
    }

    /** 边长；坏数据 -1。 */
    public static int size(byte[] packed) {
        byte[] raw = inflate(packed);
        return raw == null ? -1 : (((raw[3] & 0xFF) << 8) | (raw[4] & 0xFF));
    }

    /** 解出每像素索引（长度 size²）；坏数据 null。 */
    public static byte[] decode(byte[] packed) {
        byte[] raw = inflate(packed);
        if (raw == null) return null;
        int size = ((raw[3] & 0xFF) << 8) | (raw[4] & 0xFF);
        int n = size * size;
        byte[] idx = new byte[n];
        for (int i = 0; i < n; i++) {
            int b = raw[5 + i / 2] & 0xFF;
            idx[i] = (byte) ((i & 1) == 0 ? b >>> 4 : b & 0x0F);
        }
        return idx;
    }

    private static byte[] inflate(byte[] packed) {
        if (packed == null || packed.length < 8 || packed.length > StrikeConfig.PHOTO_MAX_BYTES) return null;
        Inflater inf = new Inflater();
        try {
            inf.setInput(packed);
            byte[] head = new byte[5];
            if (inf.inflate(head) != 5 || head[0] != 'R' || head[1] != 'P' || head[2] != VERSION) return null;
            int size = ((head[3] & 0xFF) << 8) | (head[4] & 0xFF);
            if (size < 16 || size > 256) return null;
            int body = (size * size + 1) / 2;
            byte[] raw = new byte[5 + body];
            System.arraycopy(head, 0, raw, 0, 5);
            int off = 5;
            while (off < raw.length) {
                int k = inf.inflate(raw, off, raw.length - off);
                if (k <= 0) return null;   // 截断或字典流
                off += k;
            }
            byte[] extra = new byte[1];
            if (!inf.finished() && inf.inflate(extra) > 0) return null;   // 多余数据
            return raw;
        } catch (DataFormatException e) {
            return null;
        } finally {
            inf.end();
        }
    }
}
