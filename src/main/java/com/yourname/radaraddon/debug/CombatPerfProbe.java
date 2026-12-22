package com.yourname.radaraddon.debug;

import java.util.concurrent.atomic.AtomicLongArray;

/** Opt-in counters on the frame trace clock. No files, stack walks or allocations on the hot path. */
public final class CombatPerfProbe {
    public static final int SERVER_BURST_NS=0, SERVER_BURST_CALLS=1, SAM_EVENTS=2,
            CLIENT_FX_NS=3, CLIENT_FX_CALLS=4, STORES_NS=5, ICON_NS=6, SHOCK_NS=7, PAC_EVENTS=8, PAC_SELF_DESTRUCTS=9, HMD_NS=10, ICON_COUNT=11, MODEL_NS=12, MODEL_COUNT=13,
            CLIENT_TICK_NS=14, CLIENT_TICKS=15, SERVER_TICK_MAX_NS=16, SERVER_TICKS=17,
            CHUNK_LOADS=18, CHUNK_UNLOADS=19, PRESSURE=20, COMPACT_ICONS=21, DEBRIS_SKIPPED=22, ITEM_DEFER=23, SPRITE_DEFER=24,
            SHIP_SPILLS=25, ITEM_JOINS=26, ITEM_DRAWS=27, ITEM_DRAW_NS=28, GEAR_TERRAIN_OFF=29, SHIP_STACKS=30, DYNAMIC_CALLS=31,
            DYNAMIC_BYTES=32, DYNAMIC_NS=33, NAMED_CALLS=34, NAMED_BYTES=35, NAMED_NS=36,
            NEAR_SAVED=37, STREAM_CALLS=38, STREAM_BYTES=39, STREAM_NS=40, STREAM_BUSY=41,
            CLIENT_PRE_NS=42, CLIENT_POST_NS=43, CLIENT_ENTITY_NS=44, CHUNK_PACKET_NS=45,
            CHUNK_PACKET_COUNT=46, DH_TICK_NS=47, CLIENT_TICK_MAX_NS=48, CLIENT_TICK_ALLOC_BYTES=49, TRACK_HULLS=50, TRACK_NS=51, SOLDIERS=52, SOLDIER_NS=53, SIGHT=54, SIGHT_UNREADY=55, WIDTH=56;
    public static final String CSV="combat_server_burst_ns,combat_server_burst_calls,combat_sam_events,combat_client_fx_ns,combat_client_fx_calls,combat_stores_ns,combat_icon_ns,combat_shock_ns,combat_pac_events,combat_pac_self_destructs"
            +",hmd_ns,icon_count,launcher_model_ns,launcher_model_count,client_tick_ns,client_ticks,integrated_tick_max_ns,integrated_ticks,client_chunk_loads,client_chunk_unloads,frame_pressure_tier,compact_icons,debris_skipped,resting_items_deferred,sprite_interpolations_skipped"
            +",integrated_ship_spills_blocked,client_item_joins,item_draws,item_draw_ns,gear_terrain_off,integrated_ship_stacks_consumed"
            +",dynamic_upload_calls,dynamic_upload_bytes,dynamic_upload_ns,named_upload_calls,named_upload_bytes,named_upload_ns,near_queries_saved,quad_stream_calls,quad_stream_bytes,quad_stream_ns,quad_stream_busy"
            +",client_pre_ns,client_post_ns,client_entities_ns,chunk_packet_ns,chunk_packet_calls,dh_client_tick_ns,client_tick_max_ns,client_tick_alloc_bytes"
            +",track_hulls_seen,track_render_ns,soldier_draws,soldier_render_ns,ground_sight_queries,ground_sight_unready";
    // Appended after the original CSV fields to keep existing column indexes.
    public static final int SERVER_GAP_NS=WIDTH, RACK_ADMITTED=WIDTH+1, RACK_ADMIT_NS=WIDTH+2,
            DIRECT_ADMITTED=WIDTH+3, DIRECT_ADMIT_NS=WIDTH+4, GUIDANCE_BATCHES=WIDTH+5,
            GUIDANCE_NS=WIDTH+6, FLIGHT_STEPS=WIDTH+7, PHYSICS_NS=WIDTH+8, COLLISION_NS=WIDTH+9,
            CAMPAIGN_NEW=WIDTH+10, CAMPAIGN_MOVED=WIDTH+11, CAMPAIGN_STEPS=WIDTH+12,
            CAMPAIGN_NS=WIDTH+13, SCAR_VISITS=WIDTH+14, SCAR_NS=WIDTH+15, SCAR_NOT_READY=WIDTH+16,
            DETAIL_WIDTH=17;
    public static final String DETAIL_CSV="integrated_end_gap_max_ns,rack_spawn_accepted,rack_spawn_ns,direct_missile_spawn_accepted,direct_missile_spawn_ns,guidance_batches,guidance_ns,flight_steps,flight_physics_ns,flight_collision_ns"
            +",campaign_new,campaign_transfers,campaign_step_calls,campaign_update_ns,scar_visits,scar_ns,scar_deferred_batches";

    public static void admitted(boolean rack, long start, boolean accepted) {
        if(!accepted || start == 0 || !enabled) return;
        end(rack ? RACK_ADMIT_NS : DIRECT_ADMIT_NS, start);
        count(rack ? RACK_ADMITTED : DIRECT_ADMITTED);
    }
    public static void simulated(int steps,long physics,long collision) {
        if(!enabled) return;
        add(FLIGHT_STEPS,steps);
        add(PHYSICS_NS,physics);
        add(COLLISION_NS,collision);
    }
    public static void guided(long elapsed) {
        if(!enabled) return;
        add(GUIDANCE_NS,elapsed);
        count(GUIDANCE_BATCHES);
    }
    // Only render thread calls trackHull and drain. Do not retain world or ship objects.
    private static final long[] seen = new long[256];
    private static int hulls;
    public static void trackHull(long id) {
        if (!enabled || id <= 0 || hulls == seen.length) return;
        for (int i=0; i<hulls; i++) if (seen[i]==id) return;
        seen[hulls++]=id;
        count(TRACK_HULLS);
    }
    private static final AtomicLongArray VALUES=new AtomicLongArray(WIDTH+DETAIL_WIDTH);
    private static volatile boolean enabled;
    private CombatPerfProbe() {}
    public static void enable(boolean value) {
        enabled=false;
        hulls=0;
        for(int i=0;i<VALUES.length();i++) VALUES.set(i,0L);
        enabled=value;
    }
    public static long start() { return enabled ? System.nanoTime() : 0L; }
    public static void end(int metric,long start) {
        if(start!=0L && enabled) VALUES.addAndGet(metric,System.nanoTime()-start);
    }
    public static void max(int metric,long elapsed) {
        if(!enabled) return;
        long old=VALUES.get(metric);
        while(elapsed>old && !VALUES.compareAndSet(metric,old,elapsed)) old=VALUES.get(metric);
    }
    public static void add(int metric,long amount) { if(enabled) VALUES.addAndGet(metric,amount); }
    public static void upload(boolean named,int bytes,long ns) {
        count(named ? NAMED_CALLS : DYNAMIC_CALLS);
        add(named ? NAMED_BYTES : DYNAMIC_BYTES,bytes);
        add(named ? NAMED_NS : DYNAMIC_NS,ns);
    }
    public static void count(int metric) { if(enabled) VALUES.incrementAndGet(metric); }
    public static void drainDetails(long[] row,int offset) {
        for(int i=0;i<DETAIL_WIDTH;i++) {
            long value=VALUES.getAndSet(WIDTH+i,0L);
            if(row!=null) row[offset+i]=value;
        }
    }
    public static void drain(long[] row,int offset) {
        hulls=0;
        for(int i=0;i<WIDTH;i++) row[offset+i]=VALUES.getAndSet(i,0L);
    }
}
