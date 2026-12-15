package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import com.yourname.radaraddon.dhground.DhGroundObjectScan;
import java.util.HashMap;
import java.util.HashSet;

/** Synthetic page-level delay. Half the pages become readable inside 416 blocks.
 * Each tick allows one read, with no I/O or rendering costs. */
public final class Arrival {
    private static final int TICKS = 400, TTL = 200;
    private static long page(double x, double z) {
        return DhGroundObjectChunk.key((int) Math.floor(x / 64), (int) Math.floor(z / 64));
    }

    private static int run(double speed, double angle, boolean allow) {
        var flight = new DhGroundObjectFlightScan();
        var near = new DhGroundObjectScan();
        var far = new DhGroundObjectScan();
        var approach = new DhGroundObjectApproach();
        var deadlines = new HashMap<Long, Long>();
        var known = new HashSet<Long>();
        int hits = 0, total = 0, reads = 0, retries = 0, recovered = 0;
        double x = -18622, z = -840, vx = Math.cos(angle), vz = Math.sin(angle);
        int ax = 0, az = 0;
        for (int t = 1; t <= TICKS; t++) {
            x += vx * speed / 20;
            z += vz * speed / 20;
            flight.position(x, z, t > 1);
            int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
            if (Math.abs(cx - ax) >= 8 || Math.abs(cz - az) >= 8) {
                ax = cx;
                az = cz;
                near.reset(cx >> 2, cz >> 2, 8);
                far.reset(cx >> 2, cz >> 2, 33);
            }
            for (int n = 0; n < 4; n++) {
                long p = allow && n == 0 ? approach.take(flight, t, t, TTL) : DhGroundObjectApproach.NONE;
                boolean retry = p != DhGroundObjectApproach.NONE;
                if (!retry) p = allow && n == 0 && (t & 3) == 2 && approach.backingOff() && flight.moving()
                        ? flight.nearPage(t) : flight.candidate(2048, near, far, t, n);
                if (known.contains(p)) continue;
                long deadline = deadlines.getOrDefault(p, 0L);
                if (retry ? !approach.selected(4, deadline, TTL) : deadline > t) continue;
                deadlines.put(p, (long) t + TTL);
                reads++;
                int px = DhGroundObjectChunk.x(p), pz = DhGroundObjectChunk.z(p);
                double dx = px * 64 + 32 - x, dz = pz * 64 + 32 - z;
                if (retry) retries++;
                boolean available = ((px + pz) & 1) == 0 || dx * dx + dz * dz <= 416 * 416;
                if (retry) approach.result(available);
                if (available) {
                    known.add(p);
                    if (retry) recovered++;
                } else if (!retry && flight.distantPage(px, pz)) {
                    approach.remember(p, 0xffff, t);
                }
                break;
            }
            if (t < 80) continue;
            for (int ahead = 128; ahead <= 256; ahead += 64) {
                if (known.contains(page(x + vx * ahead, z + vz * ahead))) hits++;
                total++;
            }
        }
        if (reads > TICKS || retries > TICKS / 4) throw new AssertionError("read budget");
        System.out.println(speed + " angle=" + angle + " retry=" + allow + " hits=" + hits + "/" + total
                + " recover=" + recovered + "/" + retries + " reads=" + reads);
        return hits;
    }

    private static void persistentMiss() {
        var flight = new DhGroundObjectFlightScan();
        var approach = new DhGroundObjectApproach();
        flight.position(-24, -32, false);
        flight.position(-32, -32, true);
        long key = page(-288, -32);
        int issued = 0;
        for (int i = 0; i < 80; i++) {
            int t = 100 + 4 * i;
            approach.remember(key, 1, t - 10);
            if (approach.take(flight, t + 2, t, TTL) == key) {
                approach.result(false);
                issued++;
            }
        }
        if (issued != 13 || approach.skipped() != 67) throw new AssertionError("persistent empty page");
        int probes = 0;
        while (approach.backingOff() && ++probes <= 8) {
            approach.remember(key, 1, 490);
            if (approach.take(flight, 502, 500, TTL) == key) approach.result(true);
        }
        if (approach.backingOff() || probes > 8) throw new AssertionError("resume");
        approach.clear();
        if (approach.skipped() != 0 || approach.take(flight, 502, 500, TTL) != DhGroundObjectApproach.NONE)
            throw new AssertionError("world");
        System.out.println("persistent misses, 80 opportunities: " + issued + " retries, resume in " + probes);
    }

    public static void main(String[] args) {
        persistentMiss();
        for (double v : new double[]{120, 250, 300}) {
            for (double a : new double[]{0, Math.PI / 4}) {
                int before = run(v, a, false), after = run(v, a, true);
                if (after <= before) throw new AssertionError("no improvement at " + v + ", " + a);
            }
        }
    }
}
