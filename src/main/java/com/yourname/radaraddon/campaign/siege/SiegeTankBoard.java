package com.yourname.radaraddon.campaign.siege;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S3 ↔ S5: the board between the siege glue (S3, CampaignCitySiege) and the defending tanks (S5, CampaignSiegeTanks). One
 * instance ({@code CampaignSiegeTanks.BOARD}), main server thread only, cleared when the overworld unloads.
 * <ul>
 * <li>S3 posts each town under siege every second ({@link #town}: sectors once, then holders and centre), queues the director's tank
 * orders ({@link #order}), drops the stale ones ({@link #expire}, logs them) and reads the live count for the director's input
 * ({@link #liveTanks}); it calls {@link #end} when the town is won or the siege state is cleared.</li>
 * <li>S5 takes the orders it can fill ({@link #take}), posts the live count ({@link #live}) and sends a town's tanks home (retires
 * them) once it is ended or no longer posted ({@link #stale}).</li>
 * </ul>
 * Pure Java, top-level.
 */
public final class SiegeTankBoard {
    /** An order nobody took is dropped this many ticks after it was queued (PL-016 S3: 30 s). */
    public static final long ORDER_TTL = 600;
    /** A town not posted for this long is over for its tanks (a restart gives the glue this long to post it again). */
    public static final long TOWN_STALE = 1200;
    /** Town slots (CampaignCitySiege.MAX_SLOTS: the 24 town sites and room to spare). */
    public static final int ZONES = 64;

    private final List<SiegeTankOrder> orders = new ArrayList<>();
    private final SiegeTankTown[] towns = new SiegeTankTown[ZONES];
    private final int[] live = new int[ZONES];
    private int liveTotal;
    /** Campaign clock when the board was (re)started: a town is stale only {@link #TOWN_STALE} after this, or after its last post. */
    private long since = Long.MIN_VALUE;

    /** S3: queue one order (count ≥ 1, zone in range); others are ignored. */
    public void order(SiegeTankOrder o) {
        if (o == null || o.count < 1 || o.zone < 0 || o.zone >= ZONES) return;
        orders.add(o);
    }

    /** S3: drop the orders older than {@link #ORDER_TTL}; returns them (to log). */
    public List<SiegeTankOrder> expire(long now) {
        List<SiegeTankOrder> out = new ArrayList<>();
        for (int i = orders.size() - 1; i >= 0; i--) {
            if (now - orders.get(i).queuedAt < ORDER_TTL) continue;
            out.add(0, orders.remove(i));
        }
        return out;
    }

    /** Orders waiting, oldest first (read-only view for the tanks and the tests). */
    public List<SiegeTankOrder> pending() {
        return java.util.Collections.unmodifiableList(orders);
    }

    /** S5: the order is filled (or cannot be for good): off the queue. */
    public void take(SiegeTankOrder o) {
        orders.remove(o);
    }

    /**
     * S3, every second while the town is under siege: its sectors (the same object each time; a new one restarts the town's view),
     * each sector's holder ({@link SiegeCapture#holder}), the town centre and radius.
     */
    public SiegeTankTown town(int zone, SiegeSectors sectors, int[] holder, double cx, double cz, double radius, long now) {
        if (zone < 0 || zone >= ZONES || sectors == null) return null;
        SiegeTankTown t = towns[zone];
        if (t == null || t.sectors != sectors) towns[zone] = t = new SiegeTankTown(zone, sectors);
        if (holder != null) System.arraycopy(holder, 0, t.holder, 0, Math.min(holder.length, t.holder.length));
        t.centre(cx, cz, radius);
        t.seen = now;
        return t;
    }

    /** S3: the town is won or its siege cleared: its tanks go. */
    public void end(int zone) {
        if (zone >= 0 && zone < ZONES) towns[zone] = null;
        for (int i = orders.size() - 1; i >= 0; i--) if (orders.get(i).zone == zone) orders.remove(i);
    }

    /** The town as last posted, or null. */
    public SiegeTankTown town(int zone) {
        return zone >= 0 && zone < ZONES ? towns[zone] : null;
    }

    /** S5: whether a zone's tanks should go home — no siege there (ended, never posted, or not posted for {@link #TOWN_STALE}). */
    public boolean stale(int zone, long now) {
        if (since == Long.MIN_VALUE) since = now;
        SiegeTankTown t = town(zone);
        long last = t == null ? since : Math.max(t.seen, since);
        return t == null ? now - since >= TOWN_STALE : now - last >= TOWN_STALE;
    }

    /** S5, every second: the defending tanks alive per zone (virtual, building or real). */
    public void live(int[] perZone) {
        liveTotal = 0;
        for (int z = 0; z < ZONES; z++) {
            live[z] = perZone == null || z >= perZone.length ? 0 : perZone[z];
            liveTotal += live[z];
        }
    }

    /** S3: the defending tanks alive in this town (the director's {@code liveTanks}). */
    public int liveTanks(int zone) {
        return zone >= 0 && zone < ZONES ? live[zone] : 0;
    }

    /** All defending tanks alive (the {@link SiegeTankPlan#CAP} is over every town). */
    public int liveTotal() {
        return liveTotal;
    }

    /** Level unload / server stop. */
    public void clear() {
        orders.clear();
        java.util.Arrays.fill(towns, null);
        java.util.Arrays.fill(live, 0);
        liveTotal = 0;
        since = Long.MIN_VALUE;
    }
}
