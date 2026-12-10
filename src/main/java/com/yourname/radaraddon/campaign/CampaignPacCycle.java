package com.yourname.radaraddon.campaign;

/** PAC readiness is independent of the node's local Tor/Gepard defences. Campaign-clock deadlines survive reload. */
public final class CampaignPacCycle {
    public static final long RADAR_DELAY = 30 * 20L, RELOAD = 30 * 60 * 20L, REPAIR = 3 * 60 * 60 * 20L;
    public static final int READY = 0, RELOADING = 1, DESTROYED = 2;
    private CampaignPacCycle() {}
    public static boolean manages(CampaignNode n) { return n != null && n.type.equals("PAC"); }
    public static boolean launcher(CampaignKind k) { return k == CampaignKind.PAC2 || k == CampaignKind.PAC3; }
    public static int capacity(CampaignKind k) { return k == CampaignKind.PAC3 ? 16 : 4; }
    public static int state(CampaignNode n) { return n.pacRepairAt >= 0 ? DESTROYED : n.pacEmptyAt >= 0 ? RELOADING : READY; }
    public static boolean radarOn(CampaignNode n, long now) {
        return n.pacRepairAt < 0 && (n.pacEmptyAt < 0 || now - n.pacEmptyAt < RADAR_DELAY);
    }
    /** Shared by the real repair path and boundary tests. Wreck ownership/nuclear locks always take precedence. */
    public static boolean repairReady(CampaignNode n, CampaignUnit u, long now, long normalWait,
                                      boolean playerNear, boolean wreckPresent, boolean nuclearLock) {
        if (u.alive() || u.retired || wreckPresent || nuclearLock) return false;
        boolean heavy = launcher(u.kind) || u.kind == CampaignKind.RADAR;
        if (heavy && n.pacRepairAt >= 0) return now >= n.pacRepairAt;
        if (playerNear || n.battleStart >= 0 && !CampaignVehicles.vehicle(u.kind)) return false;
        return now - u.lastHit >= (launcher(u.kind) ? REPAIR : normalWait);
    }
    public static void tick(CampaignSavedData d, CampaignNode n) {
        if (!manages(n) || n.disabled) return;
        CampaignUnit p2 = CampaignRuntime.component(d, n, CampaignKind.PAC2);
        CampaignUnit p3 = CampaignRuntime.component(d, n, CampaignKind.PAC3);
        // No launchers ever created is a siting problem, not a player kill.
        if (p2 == null && p3 == null) return;
        boolean alive2 = p2 != null && p2.alive(), alive3 = p3 != null && p3.alive();
        if (!alive2 && !alive3) {
            if (n.pacRepairAt < 0) { n.pacRepairAt = d.clock + REPAIR; n.pacEmptyAt = -1; d.setDirty(); }
            return;
        }
        if (n.pacRepairAt >= 0) {
            // A partial physical rebuild must not end the node's repair window.
            CampaignUnit radar = CampaignRuntime.component(d,n,CampaignKind.RADAR);
            if (d.clock < n.pacRepairAt || !alive2 || !alive3 || radar == null || !radar.alive()) return;
            n.pacRepairAt = -1; n.pacEmptyAt = -1; d.setDirty();
        }
        int rounds = (alive2 ? p2.ammo : 0) + (alive3 ? p3.ammo : 0);
        if (n.pacEmptyAt < 0 && rounds == 0) { n.pacEmptyAt = d.clock; d.setDirty(); }
        if (n.pacEmptyAt >= 0 && d.clock - n.pacEmptyAt >= RELOAD) {
            if (alive2) p2.ammo = capacity(p2.kind);
            if (alive3) p3.ammo = capacity(p3.kind);
            n.pacEmptyAt = -1; d.setDirty();
        }
    }
}
