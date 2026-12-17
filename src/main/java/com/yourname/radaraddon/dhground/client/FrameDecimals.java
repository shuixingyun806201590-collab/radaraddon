package com.yourname.radaraddon.dhground.client;

/** Fixed three decimal CSV fields, without a Formatter or a String per cell. */
final class FrameDecimals {
    private FrameDecimals() {}

    static void millis(StringBuilder out, long nanos) {
        long micros = nanos / 1000;
        long remainder = nanos % 1000;
        if (remainder >= 500) micros++;
        if (remainder <= -500) micros--;
        if (nanos < 0 && micros == 0) out.append('-');
        thousandths(out, micros);
    }

    static void thousandths(StringBuilder out, long value) {
        if (value < 0) out.append('-');
        int tail = (int)Math.abs(value % 1000);
        out.append(Math.abs(value / 1000)).append('.');
        if (tail < 100) out.append('0');
        if (tail < 10) out.append('0');
        out.append(tail);
    }
}
