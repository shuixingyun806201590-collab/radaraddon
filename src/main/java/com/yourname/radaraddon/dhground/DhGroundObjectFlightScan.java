package com.yourname.radaraddon.dhground;

/** Independent server/player and client/camera cursors. No extra lookup quota or chunk tickets. */
public final class DhGroundObjectFlightScan {
    private double x, z, forwardX, forwardZ, velocity;
    private int aheadIndex, aheadX, aheadZ;
    private double dirX, dirZ, scanX, scanZ, headingX, headingZ;
    private int cursor, size, reach;
    // At most 16 rows about three pages wide, plus diagonal edges. Reuse the arrays.
    private final long[] corridor = new long[64];
    private final double[] cost = new double[64];

    public void position(double x, double z, boolean positioned) {
        double dx = x - this.x, dz = z - this.z;
        if (!positioned || dx * dx + dz * dz > 4096) {
            forwardX = forwardZ = 0;
            aheadIndex = size = 0;
        } else {
            // Stop chasing the old heading immediately on a sharp turn or reversal.
            double dot = dx * forwardX + dz * forwardZ;
            if (dx * dx + dz * dz >= 1 && dot <= 0) {
                forwardX = dx; forwardZ = dz;
                aheadIndex = size = 0;
            } else {
                forwardX = forwardX * .75 + dx * .25;
                forwardZ = forwardZ * .75 + dz * .25;
            }
        }
        this.x = x; this.z = z;
        double speed = velocity = Math.sqrt(forwardX * forwardX + forwardZ * forwardZ);
        dirX = speed >= .5 ? forwardX / speed : 0;
        dirZ = speed >= .5 ? forwardZ / speed : 0;
        if (!moving()) size = 0;
    }

    public double headingX() { return dirX; }
    public double headingZ() { return dirZ; }
    public double speed() { return velocity; }

    public boolean moving() { return dirX != 0 || dirZ != 0; }

    /** Distance score only, never used for range, visibility or ownership. */
    public double priority(double dx, double dz) {
        double d2 = dx * dx + dz * dz;
        if (!moving() || d2 <= 96 * 96) return d2;
        double along = dx * dirX + dz * dirZ;
        double side = Math.abs(dx * dirZ - dz * dirX);
        if (along <= 0 || along > 1152 || side > 112 + along * .20) return d2;
        return Math.min(d2, 96 * 96 + d2 * .05 + side * side * .25);
    }

    /** Loading is slower than sending a resident tile. Give unloaded forward
     * cells lead time, without changing the score of a packet ready to send. */
    public double preparationScore(double dx, double dz) { return preparationScore(dx, dz, 0); }

    double lead(int serviceTicks) {
        double base = Math.min(640, 128 + 32 * Math.max(Math.abs(forwardX), Math.abs(forwardZ)));
        if (serviceTicks <= 4 || !moving()) return base;
        // Reserve 192 blocks of foreground plus twelve ticks for mesh handoff and
        // position drift. The length of the horizontal velocity matters on diagonals.
        double speed = speed();
        return speed < 3 ? base : Math.max(base, Math.min(960, 192 + speed * (serviceTicks + 12)));
    }

    double preparationScore(double dx, double dz, int serviceTicks) {
        double normal = priority(dx, dz);
        if (!moving()) return normal;
        double along = dx * dirX + dz * dirZ;
        double cross = Math.abs(dx * dirZ - dz * dirX);
        // The vanilla view already follows the player. At speed a still-unstarted
        // request behind the camera should not beat an approaching empty cell.
        if (along < 96) {
            // With measured service, use horizontal speed on diagonals as well.
            // Without samples keep the original startup score.
            double motion = serviceTicks > 0 ? speed() : Math.max(Math.abs(forwardX), Math.abs(forwardZ));
            return motion >= 3 ? normal + 96 * 96 : normal;
        }
        if (along > 1024 || cross > 96) return normal;
        double lead = lead(serviceTicks);
        double offset = along - lead;
        return Math.min(normal, 256 + .04 * offset * offset + .25 * cross * cross);
    }

    /** 64-block DH pages. Keep a second look out of the first-read band. */
    public boolean distantPage(int px, int pz) {
        double dx = px * 64.0 + 32 - x, dz = pz * 64.0 + 32 - z;
        return moving() && dx * dirX + dz * dirZ >= 480 && Math.abs(dx * dirZ - dz * dirX) <= 112;
    }

    public double approachRank(int px, int pz) {
        double dx = px * 64.0 + 32 - x, dz = pz * 64.0 + 32 - z;
        double along = dx * dirX + dz * dirZ, side = Math.abs(dx * dirZ - dz * dirX);
        if (along < 96 || along > 352 || side > 96) return Double.POSITIVE_INFINITY;
        return Math.abs(along - 256) + 3 * side;
    }

    /** Interleave the front of the live view with the old square spiral.
     * At 300 blocks/s a 128-block recenter can happen before that spiral
     * ever reaches its outer rings. Use only the existing discovery quota. */
    public long liveEdge(int pass, int viewChunks, int radius) {
        int outer = Math.min(radius / 16 - 1, Math.max(2, viewChunks - 1));
        int band = pass & 3;
        int ahead = band == 0 ? outer : band == 1 ? Math.min(outer, 5)
                : band == 2 ? Math.max(2, outer - 2) : Math.max(2, outer / 2);
        int slot = (pass >>> 2) % 9;
        int lateral = (slot + 1) / 2 * ((slot & 1) == 1 ? 16 : -16);
        return sampleChunk(ahead * 16, lateral);
    }

    public long sampleChunk(int ahead, int lateral) {
        return DhGroundObjectChunk.key((int)Math.floor((x + dirX * ahead - dirZ * lateral) / 16),
                (int)Math.floor((z + dirZ * ahead + dirX * lateral) / 16));
    }

    /** Enumerate page centres once. Rounding rotated points separately duplicates
     * some diagonal pages and skips others. Cover the nose and both flanks together. */
    private void plan(int radius) {
        scanX = x; scanZ = z; headingX = dirX; headingZ = dirZ;
        size = cursor = 0; reach = radius;
        int limit = Math.min(1024, radius - 32);
        // Aim beyond the 512-block detail band so a page has time to arrive
        // before entering it. Ease the lead back at walking and low flight speeds.
        double lead = Math.min(limit - 32, Math.min(608, 192 + 72 * Math.hypot(forwardX, forwardZ)));
        double halfWidth = 32 * (Math.abs(dirX) + Math.abs(dirZ));
        int px = (int)Math.floor(x / 64), pz = (int)Math.floor(z / 64);
        int span = (limit >> 6) + 2;
        for (int i = px - span; i <= px + span; i++) {
            double dx = i * 64.0 + 32 - x;
            for (int j = pz - span; j <= pz + span; j++) {
                double dz = j * 64.0 + 32 - z;
                double along = dirX * dx + dirZ * dz, side = dirX * dz - dirZ * dx;
                if (along < 128 || along >= limit || side < -96 || side >= 96) continue;
                // Pages intersected by the centreline win ties over the side lanes.
                double rank = Math.abs(along - lead) + 2 * Math.max(0, Math.abs(side) - halfWidth);
                int slot = size;
                while (slot > 0 && cost[slot - 1] > rank) {
                    if (slot < corridor.length) {
                        cost[slot] = cost[slot - 1];
                        corridor[slot] = corridor[slot - 1];
                    }
                    slot--;
                }
                if (slot == corridor.length) continue;
                cost[slot] = rank;
                corridor[slot] = DhGroundObjectChunk.key(i, j);
                if (size < corridor.length) size++;
            }
        }
    }

    /** One choice within the original four probes per read. A filled first
     * choice can fall through to two more front pages, then the normal spiral. */
    public long candidate(int radius, DhGroundObjectScan near, DhGroundObjectScan far, int turn, int attempt) {
        if (!moving() || radius < 320) return ((turn + attempt) & 3) == 0 ? far.next() : near.next();
        boolean ahead = (turn & 3) != 0;
        if (ahead ? attempt < 3 : attempt >= 2) return nextPage(radius, near);
        return ((turn + attempt) & 7) == 0 ? far.next() : near.next();
    }

    /** Unread alternatives for an unproductive retry. Rotate through the
     * approaching centreline and sides without rewinding the long scan. */
    public long nearPage(int turn) {
        int slot = (turn >>> 2) % 9;
        long point = sampleChunk(192 + (slot % 3) * 64, slot < 3 ? 0 : slot < 6 ? -64 : 64);
        return DhGroundObjectChunk.key(DhGroundObjectChunk.x(point) >> 2, DhGroundObjectChunk.z(point) >> 2);
    }

    public long nextPage(int radius, DhGroundObjectScan fallbackPages) {
        if (!moving() || radius < 320) return fallbackPages.next();
        double dx = x - scanX, dz = z - scanZ;
        if (cursor >= size || radius != reach || dx * dx + dz * dz >= 128 * 128
                || headingX * dirX + headingZ * dirZ < .965) plan(radius);
        return size == 0 ? fallbackPages.next() : corridor[cursor++];
    }

    public long next(int radius, DhGroundObjectScan near) {
        // Spend one existing scan slot in four on a complete 64-block page along actual travel.
        double speed2 = forwardX * forwardX + forwardZ * forwardZ;
        if (speed2 < .25 || radius < 320) return near.next();
        int cell = aheadIndex & 15;
        if (cell == 0) {
            int pages = Math.min(12, (radius - 256) / 64 + 1);
            double along = (224 + 64 * ((aheadIndex >>> 4) % pages)) / Math.sqrt(speed2);
            aheadX = (int) Math.floor((x + forwardX * along) / 64) * 4;
            aheadZ = (int) Math.floor((z + forwardZ * along) / 64) * 4;
        }
        aheadIndex++;
        int cx = aheadX + (cell >> 2), cz = aheadZ + (cell & 3);
        return DhGroundObjectScan.within(cx, cz, x, z, radius) ? DhGroundObjectChunk.key(cx, cz) : near.next();
    }
}
