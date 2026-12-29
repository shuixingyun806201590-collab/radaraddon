package com.yourname.radaraddon.logistics;

import net.minecraft.nbt.CompoundTag;

/** Deterministic server and real-time clocks; no game or sleeping. */
public final class FastCdClockCheck {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    public static FastCd on(long tick) {
        FastCd c = new FastCd();
        c.set(true,tick,100_000);
        return FastCd.load(c.save(new CompoundTag()));
    }
    public static void main(String[] args) {
        int merc = SupplyRules.VEHICLE_SECONDS * 1000;
        for (int duration : new int[]{700,3600,4800,6000,7200,7200*16}) {
            FastCd c = FastCd.load(new CompoundTag());
            long due = 200 + duration;
            check(!c.enabled() && c.deadline(due,duration)==due, "default off");
            c.set(true,250,100_000);
            c.set(true,270,101_000);
            check(c.deadline(due,duration)==350 && c.ticks(duration)==100, "running + repeated on");
            check(c.deadline(due+80,duration)==380, "new service");
            check(c.deadline(287,duration)==287 && c.deadline(0,duration)==0, "no extension");
            check(c.millisDeadline(90_000L+merc,merc)==105_000, "old offer");
            check(c.millisDeadline(101_000L+merc,merc)==106_000, "new offer");
            c.set(false,349,104_999);
            check(c.deadline(due,duration)==due && c.ticks(duration)==duration, "off at tick 99");
            check(c.millisDeadline(90_000L+merc,merc)==90_000L+merc,"off at 4999ms");
            c.set(true,350,105_000);
            c.set(false,450,110_000);
            c=FastCd.load(c.save(new CompoundTag()));
            check(!c.enabled() && c.deadline(due,duration)==450, "finished stays finished");
            check(c.deadline(351+duration,duration)==351+duration, "incomplete restored");
            check(c.millisDeadline(90_000L+merc,merc)==110_000, "expired offer stays expired");
            check(c.millisDeadline(105_001L+merc,merc)==105_001L+merc, "pending offer restored");
            var unit = new SupplyUnit("n54",false);
            unit.state="REARM";
            unit.ready(due,duration);
            unit=new SupplyUnit(unit.save());
            check(unit.readyAt(on(150))==300 && unit.readyAt(new FastCd())==due, "persisted service");
        }
        var retry = new SupplyUnit("n54",false);
        retry.ready(300,100);
        check(new SupplyUnit(retry.save()).readyAt(on(1))==300, "pad retry unchanged");
        System.out.println("PASS fastcd on/off, save, repeated on, 99/100 ticks, 4999/5000ms and six durations");
    }
}
