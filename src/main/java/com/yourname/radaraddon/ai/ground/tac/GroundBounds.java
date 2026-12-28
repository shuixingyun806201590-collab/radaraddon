package com.yourname.radaraddon.ai.ground.tac;

/** One platoon's clock. Bit positions are stable slots, never tick order or reusable ship numbers. */
public final class GroundBounds {
    private long contact, change, leg, last, regroup;
    private int roster, moving, parity;
    private GroundPush phase = GroundPush.DEFEND;
    private long initiative;
    public int swaps;

    public GroundPush phase() { return phase; }

    public void clear() {
        phase = GroundPush.DEFEND;
        contact = change = leg = last = regroup = initiative = 0;
        moving = roster = parity = swaps = 0;
    }

    public GroundBoundRole role(int slot) {
        if (phase == GroundPush.DEFEND) return GroundBoundRole.DEFEND;
        return (moving & 1 << slot) != 0 ? GroundBoundRole.BOUND : GroundBoundRole.OVERWATCH;
    }

    public void update(long now, int mobile, int settled, int enemies, boolean kill, boolean screen,
                       boolean supplied, boolean heavyLoss, int covering, int eligible) {
        if (now < last || now - last > 20) clear();
        last = now;
        int n = Integer.bitCount(mobile);
        if (contact == 0 || mobile != roster) {
            contact = now;
            roster = mobile;
            moving = 0;
            leg = now;
        }
        if (kill || screen) initiative = now + 160;
        if (n < 2 || heavyLoss || enemies >= n + 2) {
            moving = 0;
            phase = GroundPush.DEFEND;
            regroup = now + 80;
            contact = now;
            initiative = 0;
            return;
        }
        if (phase == GroundPush.DEFEND) {
            if (now < regroup || now - contact < 20 || covering == 0) return;
            phase = GroundPush.SUPPRESS;
            change = now;
        }
        boolean advantage = enemies > 0 && n >= enemies * 1.5;
        if (phase == GroundPush.SUPPRESS && now - change >= 30
                && (advantage || now < initiative || now - contact >= 700 && supplied)) {
            phase = GroundPush.ASSAULT;
            change = now;
        } else if (phase == GroundPush.ASSAULT && now - change >= 120 && now >= initiative
                && (enemies > n || !supplied && !advantage)) {
            phase = GroundPush.SUPPRESS;
            change = now;
        }
        if ((moving & ~eligible) != 0 || moving != 0 && now - leg > 350) {
            parity ^= 1;
            moving = 0;
        } else if (moving != 0 && (settled & moving) == moving) {
            swaps++;
            parity ^= 1;
            moving = 0;
        }
        if (moving != 0 || covering == 0 && now >= initiative) return;
        // Alternate ranks of the available vehicles. A disabled middle slot cannot empty one group.
        int index = 0;
        for (int bits = mobile; bits != 0; bits &= bits - 1) {
            if ((index++ & 1) == parity) moving |= Integer.lowestOneBit(bits) & eligible;
        }
        // Keep a clear gun in the rear group, even when only one member has a usable lane.
        if (covering != 0 && (covering & ~moving) == 0) moving &= ~Integer.lowestOneBit(covering);
        if (moving == 0) parity ^= 1;
        leg = now;
    }
}
