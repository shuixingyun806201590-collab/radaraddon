package com.yourname.radaraddon.campaign.siege;

/** One clock per assault, not per player. Never queues debt while the bridgehead is lost. */
public final class BridgeheadWaves {
    public static final int LIMIT = 24;
    private long next;
    private int left;
    private boolean announced;

    public void restored() { announced = true; }

    public boolean first(int held) {
        if (held < 1 || announced) return false;
        announced = true;
        return true;
    }

    public int request(long now, int held, int observers, int living) {
        int room = (observers > 1 ? LIMIT : 20) - living;
        if (held < 1 || observers < 1 || room <= 0) {
            left = 0;
            return 0;
        }
        if (left == 0 && now >= next) {
            left = Math.min(5, room);
            next = now + (living < 15 ? 100 : 200);
        }
        // Campaign runs once per second. A bad landing cell doesn't cost a soldier.
        return Math.min(2, Math.min(left, room));
    }

    public void joined() {
        if (left == 0) throw new IllegalStateException("no bridgehead wave");
        --left;
    }

    /** Edge chosen only from an occupied sector to a directly adjacent non-friendly one. */
    public static int edge(SiegeCapture[] sectors, boolean[][] touch, int start) {
        int n = sectors.length;
        for (int k=0; k<n; k++) {
            int from = Math.floorMod(start + k, n);
            if (sectors[from].holder != SiegeCapture.OURS) continue;
            for (int j=0; j<n; j++) {
                int to = Math.floorMod(start + j, n);
                if (touch[from][to] && sectors[to].holder != SiegeCapture.OURS)
                    return from * n + to;
            }
        }
        return -1;
    }
}
