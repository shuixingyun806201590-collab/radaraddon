package com.yourname.radaraddon.munition.stress;

import java.util.Locale;

/** Counts and formats one MUNSTAT line. Called only from the status command. */
public final class MunitionStatLine {
    private MunitionStatLine() {}

    public static MunitionStatCounts count(Iterable<MunitionStatRow> rows) {
        if (rows == null) throw new IllegalArgumentException("rows");
        int total = 0, k0 = 0, k1 = 0, k2 = 0, k3 = 0, k4 = 0, k5 = 0;
        int flying = 0, waitTerrain = 0, waitEvent = 0, dud = 0, virtual = 0;
        for (MunitionStatRow row : rows) {
            if (row == null) throw new IllegalArgumentException("row");
            total++;
            switch (row.kind()) {
                case 0 -> k0++;
                case 1 -> k1++;
                case 2 -> k2++;
                case 3 -> k3++;
                case 4 -> k4++;
                case 5 -> k5++;
                default -> { }
            }
            if (row.virtual()) virtual++;
            if (row.dud()) dud++;
            else if (row.pendingImpact()) waitEvent++;
            else if (row.waitingTerrain()) waitTerrain++;
            else flying++;
        }
        return new MunitionStatCounts(total, k0, k1, k2, k3, k4, k5, flying, waitTerrain, waitEvent, dud, virtual);
    }

    public static String line(long gameTime, String dim, MunitionStatCounts counts,
            int quarantine, int tickets, int ticketsPending, long ticketsRejected,
            double rtP50, double rtP95, double srvP50, double srvP95, long srvOver50,
            long impacts, long waitTimeouts, long eventTimeouts, long invalid,
            int salvoQueued, int salvoFailed) {
        if (dim == null || counts == null) throw new IllegalArgumentException("line");
        return String.format(Locale.ROOT,
                "MUNSTAT t=%d dim=%s total=%d k0=%d k1=%d k2=%d k3=%d k4=%d k5=%d flying=%d waitTerrain=%d waitEvent=%d dud=%d virtual=%d quarantine=%d tickets=%d ticketsPending=%d ticketsRejected=%d rtP50=%.3f rtP95=%.3f srvP50=%.3f srvP95=%.3f srvOver50=%d impacts=%d waitTimeouts=%d eventTimeouts=%d invalid=%d salvoQueued=%d salvoFailed=%d",
                gameTime, dim, counts.total(), counts.k0(), counts.k1(), counts.k2(), counts.k3(), counts.k4(), counts.k5(),
                counts.flying(), counts.waitTerrain(), counts.waitEvent(), counts.dud(), counts.virtual(),
                quarantine, tickets, ticketsPending, ticketsRejected,
                rtP50, rtP95, srvP50, srvP95, srvOver50,
                impacts, waitTimeouts, eventTimeouts, invalid, salvoQueued, salvoFailed);
    }
}
