package com.yourname.radaraddon.campaign.city;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleBinaryOperator;

/** V54. Trace blocks after the final road and freight reservations, before filling frontages.
 * Coarse cells are narrower than even the narrowest street. The grid is local to one planning job. */
final class CityDistricts {
    enum District { CENTRE, STATION, QUAY, OLD, MODERN, GARDEN, WORKS, WORKERS, BANK }
    private static final int STEP = 4;
    private final int n, x0, z0, kind;
    private final long seed;
    private final CityPlan plan;
    private final DoubleBinaryOperator water;
    private final District[] blocks;
    private final int[] freight;

    CityDistricts(CityPlan p, long seed, int kind, DoubleBinaryOperator water) {
        this.seed = seed;
        this.kind = kind;
        this.water = water;
        plan = p;
        int half = (p.radius + 40) / STEP;
        n = 2 * half + 1;
        x0 = p.cx - half * STEP;
        z0 = p.cz - half * STEP;
        blocks = new District[n * n];
        freight = new int[n * n];
        Arrays.fill(freight, 10000);
        for (long c : p.rail) mark(c);
        for (long c : p.railWorks) mark(c);
        for (long c : p.pier) mark(c);
        // Distance to actual cargo infrastructure, in cells.
        for (int i = 0; i < freight.length; i++) {
            if (i >= n) freight[i] = Math.min(freight[i], freight[i-n]+1);
            if (i % n > 0) freight[i] = Math.min(freight[i], freight[i-1]+1);
        }
        for (int i = freight.length-1; i >= 0; i--) {
            if (i+n < freight.length) freight[i] = Math.min(freight[i], freight[i+n]+1);
            if (i % n < n-1) freight[i] = Math.min(freight[i], freight[i+1]+1);
        }
        boolean[] seen = new boolean[n*n];
        for (int i = 0; i < seen.length; i++) {
            int x = wx(i), z = wz(i);
            long c = CityPlan.cell(x,z);
            seen[i] = plan.street.containsKey(c) || plan.runway.contains(c) || freight[i] == 0
                    || water.applyAsDouble(x,z) < 1 || plan.haven.contains(c);
        }
        int[] queue = new int[n*n], counts = new int[District.values().length];
        int traced = 0;
        for (int i = 0; i < seen.length; i++) {
            if (seen[i]) continue;
            seen[i] = true;
            int end = 1;
            queue[0] = i;
            long sx = 0, sz = 0;
            for (int j = 0; j < end; j++) {
                int v = queue[j];
                sx += wx(v); sz += wz(v);
                if (v >= n && !seen[v-n]) { seen[v-n] = true; queue[end++] = v-n; }
                if (v+n < seen.length && !seen[v+n]) { seen[v+n] = true; queue[end++] = v+n; }
                if (v%n > 0 && !seen[v-1]) { seen[v-1] = true; queue[end++] = v-1; }
                if (v%n < n-1 && !seen[v+1]) { seen[v+1] = true; queue[end++] = v+1; }
            }
            // Open countryside and strips wrapping around a dead end are classified at the frontage.
            if (end > 720 || end < 4) continue;
            int x = (int)Math.floorDiv(sx,end), z = (int)Math.floorDiv(sz,end);
            District zone = classify(x,z);
            for (int j = 0; j < end; j++) blocks[queue[j]] = zone;
            counts[zone.ordinal()]++;
            traced++;
        }
        StringBuilder stats = new StringBuilder("districts: ").append(traced);
        for (District d : District.values()) stats.append(' ').append(d).append('=').append(counts[d.ordinal()]);
        p.log.add(stats.toString());
    }

    private int wx(int i) { return x0 + i%n*STEP; }
    private int wz(int i) { return z0 + i/n*STEP; }
    private int index(int x,int z) {
        int a = Math.floorDiv(x-x0+2,STEP), b = Math.floorDiv(z-z0+2,STEP);
        return a<0 || b<0 || a>=n || b>=n ? -1 : b*n+a;
    }
    private void mark(long c) {
        int i = index(CityPlan.cellX(c),CityPlan.cellZ(c));
        if (i>=0) freight[i] = 0;
    }

    District at(int x,int z,boolean harbour) {
        if (harbour) return District.QUAY;
        int i = index(x,z);
        return i>=0 && blocks[i]!=null ? blocks[i] : classify(x,z);
    }

    private District classify(int x,int z) {
        double radius = Math.hypot(x-plan.cx,z-plan.cz)/plan.radius;
        double bank = water.applyAsDouble(x,z);
        CityStation s = plan.station;
        boolean industry = kind == CityIdentity.INDUSTRY;
        int i = index(x,z);
        int cargo = i < 0 ? 10000 : freight[i]*STEP;
        if (s != null) {
            int dx = x-s.x(CityStation.MID,0), dz = z-s.z(CityStation.MID,0);
            double station = Math.hypot(dx,dz);
            if (station < 80 && dx*s.vx + dz*s.vz >= 0) return District.STATION;
            // The side away from the passenger entrance and the freight spur form the works belt.
            if (station < (industry ? 126 : 67)) return District.WORKS;
            if (industry && station < 182 && cargo >= 68) return District.WORKERS;
        }
        if (radius < .22) return District.CENTRE;
        if (cargo < (industry ? 68 : 38)) return District.WORKS;
        if (bank < (plan.seaPort ? 52 : 42)) return plan.seaPort ? District.QUAY : District.BANK;
        if (industry && cargo < 120) return District.WORKERS;
        if (radius > (kind == CityIdentity.MARKET ? .68 : .81)) return District.GARDEN;
        // The older core follows the bank and grows further in market towns.
        long key = CitySites.mix(seed, x, z);
        double age = (kind == CityIdentity.MARKET ? .56 : .43) + (bank < 96 ? .18 : 0);
        return radius < age + (key & 15)*.01 ? District.OLD : District.MODERN;
    }

    /** Draw over matches, never over the gaps between them. */
    static CityTemplates.Template model(List<CityTemplates.Template> options, String prefix, Random random) {
        int size = 0;
        for (var t : options) if (t.name.startsWith(prefix)) size++;
        if (size == 0) return null;
        int pick = random.nextInt(size);
        for (var t : options) if (t.name.startsWith(prefix) && pick-- == 0) return t;
        throw new IllegalStateException("city template list changed during selection");
    }
}
