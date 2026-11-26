package com.yourname.radaraddon.vs2;

/** Monotonic vertical demand until the worker claims it; never mutate an executing fill. */
public final class VsAheadRequest {
    private volatile int low;
    private volatile boolean claimed;
    public VsAheadRequest(int low) { this.low=low; }
    public boolean lower(int requested) {
        if (claimed || requested>=low) return false;
        synchronized (this) {
            if (claimed || requested>=low) return false;
            low=requested;
            return true;
        }
    }
    public synchronized int claim() {
        if (claimed) throw new IllegalStateException("already claimed");
        claimed=true;
        return low;
    }
    /** A result truncated at the previous supplied height cannot bridge a lost upper interval. */
    public static boolean covers(int low, int firstEmpty, int denseLength, int have, int top) {
        int end=Math.min(have,top+1);
        return low>=end || (long)low+denseLength>=Math.min(firstEmpty,end);
    }
}
