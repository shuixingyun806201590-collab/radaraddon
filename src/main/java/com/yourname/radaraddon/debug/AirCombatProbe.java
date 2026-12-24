package com.yourname.radaraddon.debug;

import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Per-frame diagnostics for the existing flight recorder. Store pairs of unsigned
 * 32-bit values in its ring, not per-projectile or per-frame objects. Aggregate
 * timings on the originating thread; nested timings are not additive.
 */
public final class AirCombatProbe {
    private AirCombatProbe() {}
    public static final String CSV = "cbc_smoke_requests,cbc_smoke_emitted,cbc_ticks,cbc_tick_us,cbc_draws,cbc_draw_us"
            + ",ir_tracks,ir_nearest_cm,aam_draws,aam_model_us,munition_proxy_draws,munition_far_batches"
            + ",munition_display_us,munition_fx_us,trail_tracks,trail_segments,trail_details,trail_us"
            + ",plume_requests,plume_emitted,pilot_deferred,rpl_deferred,rpl_chunks,rpl_queue_us,ir_new_tracks,ir_untracked_draws"
            + ",capital_light_shots,capital_heavy_shots,town_light_shots,town_heavy_shots"
            + ",chunk_decode_alloc_bytes,cbc_tick_alloc_bytes,map_tick_alloc_bytes,alloc_sampled,ai_tail_rounds,ai_nose_rounds"
            + ",round_batches,round_segments,round_stream_ticks,round_stream_draws,round_rejected,round_expired";
    public static final int WORDS = 21;
    private static final long[] client = new long[32];
    private static final AtomicLongArray server = new AtomicLongArray(10);
    private static volatile boolean active;
    private static double closest;
    public static boolean enabled() { return active; }
    public static void enable(boolean on) {
        active = false;
        drain(null, 0);
        active = on;
    }
    public static void pilotDeferred() { if (active) server.incrementAndGet(0); }
    public static void projectileQueue(int processed, int deferred, long nanos) {
        if (!active) return;
        if (deferred > 0) server.addAndGet(1, deferred);
        server.addAndGet(2, processed);
        server.addAndGet(3, nanos);
    }
    public static void aircraftRounds(boolean tail,int added) {
        if (active && added>0) server.addAndGet(tail ? 8 : 9,added);
    }
    public static void cityShot(boolean capital,boolean heavy) {
        if (active) server.incrementAndGet((capital ? 4 : 6)+(heavy ? 1 : 0));
    }
    static void measured() { if (active) client[25]=1; }
    public static void chunkBytes(long value) { if (active && value>0) client[22]+=value; }
    public static void roundBytes(long value) { if (active && value>0) client[23]+=value; }
    public static void mapBytes(long value) { if (active && value>0) client[24]+=value; }
    public static void smoke(int requested, int emitted) {
        if (!active) return;
        client[0] += requested; client[1] += emitted;
    }
    public static void batch(int records) {
        if (active) { client[26]++; client[27]+=records; }
    }
    public static void visualTick() { if (active) client[28]++; }
    public static void visualDraw() { if (active) client[29]++; }
    public static void visualRejected() { if (active) client[30]++; }
    public static void visualExpired() { if (active) client[31]++; }
    public static void cbcTick(long ns) {
        if (!active) return;
        client[2]++; client[3] += ns;
    }
    public static void cbcDraw(long ns) {
        if (!active) return;
        client[4]++; client[5] += ns;
    }
    public static void newInfraredTrack() { if (active) client[20]++; }
    public static void untrackedInfrared(double dx, double dy, double dz) {
        if (!active) return;
        client[21]++;
        infrared(dx,dy,dz);
    }
    public static void infrared(double dx, double dy, double dz) {
        double d2 = dx*dx + dy*dy + dz*dz;
        if (!active || !Double.isFinite(d2)) return;
        client[6]++;
        closest = Math.min(closest, d2);
    }
    public static void model(long ns) {
        if (!active) return;
        client[8]++; client[9] += ns;
    }
    public static void display(long ns, int proxies, int batches) {
        if (!active) return;
        client[10] += proxies; client[11] += batches; client[12] += ns;
    }
    public static void effects(long ns) { if (active) client[13] += ns; }
    public static void trail(long ns, int tracks, int segments, int details) {
        if (!active) return;
        client[14] += tracks; client[15] += segments; client[16] += details; client[17] += ns;
    }
    public static void plume(int requested, int emitted) {
        if (!active) return;
        client[18] += requested; client[19] += emitted;
    }
    private static long pack(long lo, long hi) {
        return Math.min(lo, 0xffffffffL) | (Math.min(hi, 0xffffffffL) << 32);
    }
    public static void drain(long[] row, int at) {
        if (row != null) {
            for (int k=0; k<6; k+=2) row[at+k/2] = pack(client[k], k == 0 ? client[1] : client[k+1]/1000);
            row[at+3] = pack(client[6], client[6] == 0 ? 0 : Math.round(Math.sqrt(closest)*100));
            row[at+4] = pack(client[8], client[9]/1000);
            row[at+5] = pack(client[10], client[11]);
            row[at+6] = pack(client[12]/1000, client[13]/1000);
            row[at+7] = pack(client[14], client[15]);
            row[at+8] = pack(client[16], client[17]/1000);
            row[at+9] = pack(client[18], client[19]);
            row[at+12] = pack(client[20], client[21]);
        }
        for (int i=0;i<4;i+=2) {
            long first=server.getAndSet(i, 0), second=server.getAndSet(i+1, 0);
            if (row != null) row[at+10+i/2] = pack(first, i==2 ? second/1000 : second);
        }
        for (int i=4;i<8;i+=2) {
            long a=server.getAndSet(i,0), b=server.getAndSet(i+1,0);
            if (row!=null) row[at+13+(i-4)/2]=pack(a,b);
        }
        if (row!=null) {
            row[at+15]=pack(client[22],client[23]);
            row[at+16]=pack(client[24],client[25]);
            for (int i=0;i<3;i++) row[at+18+i]=pack(client[26+i*2],client[27+i*2]);
        }
        long tail=server.getAndSet(8,0), nose=server.getAndSet(9,0);
        if (row!=null) row[at+17]=pack(tail,nose);
        java.util.Arrays.fill(client, 0);
        closest = Double.POSITIVE_INFINITY;
    }
    public static void append(StringBuilder b, long word, int index) {
        b.append(',').append(word & 0xffffffffL).append(',');
        b.append(index == 3 && (word & 0xffffffffL) == 0 ? -1L : (word >>> 32));
    }
}
