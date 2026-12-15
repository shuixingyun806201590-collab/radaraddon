package com.yourname.radaraddon.dhground;

/** Independent server/player and client/camera cursors. No extra lookup quota or chunk tickets. */
public final class DhGroundObjectFlightScan {
    private double x, z, forwardX, forwardZ;
    private int aheadIndex, aheadX, aheadZ;

    public void position(double x, double z, boolean positioned) {
        double dx = x - this.x, dz = z - this.z;
        if (!positioned || dx * dx + dz * dz > 4096) {
            forwardX = forwardZ = 0;
            aheadIndex = 0;
        } else {
            forwardX = forwardX * .75 + dx * .25;
            forwardZ = forwardZ * .75 + dz * .25;
        }
        this.x = x; this.z = z;
    }

    /** Client reads an entire 64-block source at a time. Never advance the same page
     * sixteen times or make each read chase several unrelated database keys. */
    public long nextPage(int radius, DhGroundObjectScan fallbackPages) {
        double speed2 = forwardX * forwardX + forwardZ * forwardZ;
        if (speed2 < .25 || radius < 320) return fallbackPages.next();
        int pages = Math.min(14, (radius - 256) / 64 + 1);
        int i = Math.floorMod(aheadIndex++, pages * 3);
        double scale = 1.0 / Math.sqrt(speed2);
        double along = (224 + 64 * (i % pages)) * scale;
        double across = (i < pages ? 0 : i < 2 * pages ? 64 : -64) * scale;
        int px = (int)Math.floor((x + forwardX * along - forwardZ * across) / 64);
        int pz = (int)Math.floor((z + forwardZ * along + forwardX * across) / 64);
        return DhGroundObjectChunk.key(px, pz);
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
