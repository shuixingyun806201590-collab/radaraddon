package com.yourname.radaraddon.campaign.soldier;

/** Campaign ticks. Freeze the deficit at muster time so new losses wait until the next wave. */
public final class SiegeStrength {
    public static final int SQUAD = 5, POST = 3 * SQUAD;
    public static final long INTERVAL = 60 * 20L;
    private long generation;
    int remaining(){return queued;}
    long generation(){return generation;}
    private long next = Long.MIN_VALUE;
    private int queued;
    private int lastLimit;
    private long interval=INTERVAL;

    /** A director checked every five seconds may cross a non-integral wave boundary.
     * Count it once, including a 9-second wave between checks at 5 and 10 seconds. */
    public static boolean window(long seconds,long delayTicks){
        long period=Math.max(100,delayTicks);
        return seconds*20>=period && seconds*20/period>(seconds-5)*20/period;
    }
    /** Director is sampled once per second, independently from legacy five-second muster windows. */
    public static boolean crossed(long seconds,long delayTicks){
        long interval=Math.max(20,delayTicks);
        return seconds>0 && seconds*20/interval>(seconds-1)*20/interval;
    }
    public static int enemyLimit(int ours, int enemy) {
        return enemy <= 0 ? 0 : POST * Math.min(Math.max(1,ours),enemy);
    }

    public int due(long now, int alive) { return due(now,alive,POST); }

    public int due(long now, int alive, int limit) {return due(now,alive,limit,INTERVAL);}

    public int due(long now, int alive, int limit,long delay) {
        // Preserve completed progress when a neighbouring line changes intensity.
        if(delay!=interval && now<next)next=now+Math.round((next-now)*(double)delay/interval);
        interval=delay;
        int vacancies = Math.max(0, limit - Math.max(0,alive));
        if (now >= next || limit > lastLimit) {
            next = now + interval;
            generation++;
            queued = vacancies;
        }
        lastLimit = limit;
        queued = Math.min(queued,vacancies);
        return Math.min(SQUAD,queued);
    }

    public void joined() { if (queued > 0) queued--; }
    long[] snapshot(){return new long[]{next,queued,lastLimit,interval};}
    void restore(long[] state){
        if(state==null || state.length!=4 || state[3]<1)return;
        next=state[0];
        queued=(int)Math.max(0,Math.min(POST,state[1]));
        lastLimit=(int)Math.max(0,Math.min(POST,state[2]));
        interval=state[3];
    }
    public void suspend() { queued = 0; next = Long.MIN_VALUE; }
}
