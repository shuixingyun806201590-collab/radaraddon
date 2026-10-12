package com.yourname.radaraddon.magazine;

/** 一门炮此刻的药室。顶层类，给装填和界面共用。 */
public final class MagazineBoreView {

    public boolean cannon;
    /** 0 空，1 弹头，2 发射药，3 其它。 */
    public int seatKind;
    public boolean hasShell;
    public boolean seatPropellant;
    public boolean full;
    public int power;
    public boolean damp;
    /** 速射闩：一发弹头加一发药筒，定装。 */
    public boolean quickfire;

    public void copyOnto(MagazineMountBind bind) {
        if (bind == null) return;
        bind.seatKind = seatKind;
        bind.borePower = power;
        bind.shellInBore = hasShell;
        bind.boreFull = full;
        bind.boreDamp = damp;
        bind.quickfire = quickfire;
    }

    public boolean sameAs(MagazineMountBind bind) {
        if (bind == null) return false;
        return bind.seatKind == seatKind
                && bind.borePower == power
                && bind.shellInBore == hasShell
                && bind.boreFull == full
                && bind.boreDamp == damp
                && bind.quickfire == quickfire;
    }
}
