package com.yourname.radaraddon.newspaper;

/** 服务端只认 PNG 头，不解码、不用 AWT。 */
public final class NewsDailyImage {

    private NewsDailyImage() {}

    public static boolean isPng(byte[] b) {
        return b != null && b.length >= 8
                && (b[0] & 0xFF) == 0x89
                && b[1] == 0x50
                && b[2] == 0x4E
                && b[3] == 0x47
                && b[4] == 0x0D
                && b[5] == 0x0A
                && b[6] == 0x1A
                && b[7] == 0x0A;
    }

    public static byte[] acceptPng(byte[] raw) {
        if (!isPng(raw)) return new byte[0];
        if (raw.length > NewsPaperCatalog.MAX_IMAGE_BYTES) return new byte[0];
        return raw;
    }
}
