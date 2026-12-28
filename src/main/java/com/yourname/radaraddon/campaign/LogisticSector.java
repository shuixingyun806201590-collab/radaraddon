package com.yourname.radaraddon.campaign;

/** One district's industrial formations. Strength stays virtual, independent of RTS seats and entity count. */
final class LogisticSector {
    static final int MAX_STRENGTH = 65535;
    static final int MINUTE = 1200;
    static final int RAID_TICKS = 20 * MINUTE;
    int supply, strength, reserve, advance;
    long disruptedUntil, nextMarch, nextMuster;

    static int coverage(double distance, int stock) {
        if (!Double.isFinite(distance) || distance < 0 || stock <= 0) return 0;
        // At full stock 600 and 1500 are inclusive. Do not round a point just outside back up.
        double percent = distance <= 600 ? 100 - distance / 20
                : distance <= 1500 ? 70 - (distance - 600) * 35 / 900
                : Math.max(0, 35 - (distance - 1500) * 35 / 900);
        int maximum = distance <= 600 ? 100 : distance <= 1500 ? 69 : 34;
        return Math.min(maximum, (int) (percent * Math.min(100, stock) / 100));
    }

    boolean assign(int amount, long clock) {
        if (amount <= 0 || amount > MAX_STRENGTH - strength) return false;
        if (strength == 0) nextMuster = clock + MINUTE;
        strength += amount;
        reserve += amount;
        return true;
    }

    void defeated(long clock) {
        reserve -= (reserve + 2) / 3;
        disruptedUntil = clock + RAID_TICKS;
        nextMuster = clock + MINUTE;
    }

    int disruption(long clock) {
        long ticks = Math.min(RAID_TICKS, Math.max(0L, disruptedUntil - clock));
        return (int) ((ticks * 70 + RAID_TICKS - 1) / RAID_TICKS);
    }

    void relieve(long clock) {
        disruptedUntil = Math.max(clock, disruptedUntil - RAID_TICKS / 2);
    }

    boolean muster(long clock) {
        if (strength == 0 || clock < nextMuster) return false;
        nextMuster = clock + MINUTE;
        if (supply >= 70) reserve = Math.min(strength, reserve + Math.max(2, strength / 4));
        else if (supply >= 35) reserve = Math.min(strength, reserve + 1);
        else reserve = Math.max(0, reserve - Math.max(1, strength / 10));
        return true;
    }

    /** Signed allied morale for the existing pressure and reinforcement clocks. */
    int morale(int local) {
        if (strength == 0) return 0;
        if (local < 35) return -Math.min(100, 50 + 35 - local + (strength - reserve) * 15 / strength);
        if (local < 70 || reserve == 0) return 0;
        return Math.min(100, 25 + reserve * 3 + local - 70);
    }

    int direction(int local) {
        if (strength == 0) return 0;
        if (local < 35) return -1;
        return local >= 70 && reserve > 0 ? 1 : 0;
    }

    void moved(int direction, long clock) {
        advance += direction;
        nextMarch = clock + (direction > 0 ? Math.max(100, 400 - reserve * 10) : 300);
    }
}
