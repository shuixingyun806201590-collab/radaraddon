package com.yourname.radaraddon.quad;

import com.yourname.radaraddon.ordnance.OrdinanceKind;

/** Storage codes are stable independently of the older missile's layout codes. */
public enum QuadPart {
    ENGINE("engine", OrdinanceKind.MOTOR), FUEL("fuel", OrdinanceKind.CHARGE),
    CHARGE("charge", OrdinanceKind.FILLER), GPS("gps", OrdinanceKind.CORE),
    HE("he", OrdinanceKind.NOSE), CLUSTER("cluster", OrdinanceKind.NOSE_CLUSTER);

    public final String id;
    public final OrdinanceKind layoutKind;

    QuadPart(String id, OrdinanceKind layoutKind) {
        this.id = id;
        this.layoutKind = layoutKind;
    }

    public boolean isHead() {
        return this == HE || this == CLUSTER;
    }

    public byte code() {
        return (byte) (ordinal() + 1);
    }

    public static QuadPart decode(int code) {
        return code >= 1 && code <= ALL.length ? ALL[code - 1] : null;
    }

    public static QuadPart fromLayout(byte code) {
        for (QuadPart part : ALL) if (part.layoutKind.ordinal() == code) return part;
        return null;
    }

    private static final QuadPart[] ALL = values();
}
