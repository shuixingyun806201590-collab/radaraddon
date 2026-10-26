package com.yourname.radaraddon.munition;

/**
 * 挂架 HUD 字节。必须是独立顶层类：挂在 {@link MunitionLoad} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code NoClassDefFoundError}。
 */
public final class MunitionLoadHud {
    public static final MunitionLoadHud NONE =
            new MunitionLoadHud((byte) 100, (byte) 0, (byte) 0, (byte) -1, (byte) -1);

    private final byte armingPct;
    private final byte ready;
    private final byte tubes;
    private final byte fuelPct;
    private final byte fuelTgt;

    public MunitionLoadHud(byte armingPct, byte ready, byte tubes, byte fuelPct, byte fuelTgt) {
        this.armingPct = armingPct;
        this.ready = ready;
        this.tubes = tubes;
        this.fuelPct = fuelPct;
        this.fuelTgt = fuelTgt;
    }

    public byte armingPct() {
        return armingPct;
    }

    public byte ready() {
        return ready;
    }

    public byte tubes() {
        return tubes;
    }

    public byte fuelPct() {
        return fuelPct;
    }

    public byte fuelTgt() {
        return fuelTgt;
    }

    public boolean fireReady(byte kind, boolean loaded) {
        if (!loaded) return false;
        int k = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind & 0xFF);
        if (k == 21) return (ready & 0xFF) >= 1;
        if (k == 10 || k == 11 || k == 12) {
            int f = fuelPct & 0xFF;
            return f > 0 && f != 255;
        }
        if (k == 35) {
            int f = fuelPct & 0xFF;
            return f >= 100;
        }
        return (armingPct & 0xFF) >= 100;
    }
}
