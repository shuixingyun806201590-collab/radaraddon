package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** PAC readiness is independent of the node's local Tor/Gepard defences. Campaign-clock deadlines survive reload. */
public final class CampaignPacCycle {
    public static final long RADAR_DELAY = 30 * 20L, RELOAD = 30 * 60 * 20L, REPAIR = 30 * 60 * 20L;
    public static final int READY = 0, RELOADING = 1, DESTROYED = 2;
    public static final long LAUNCH_COOLDOWN = 4 * 20L;
    /** Start only after a missile really leaves; pending/cancelled requests do not consume cooldown. */
    public static void launched(CampaignSavedData d, CampaignNode n) {
        if (!manages(n)) return;
        n.pacNextLaunch = d.clock + LAUNCH_COOLDOWN;
        d.setDirty();
    }
    /** A PAC node holds a single missile until detonation or 10 seconds of uninterrupted guidance loss. */
    public static final int UNGUIDED_RELEASE_TICKS = 10 * 20;
    /** Consecutive campaign ticks: a reacquired aim restarts the full ten seconds. */
    public static int nextUnguidedTicks(int previous, boolean guiding) {
        return guiding ? 0 : Math.min(UNGUIDED_RELEASE_TICKS, Math.max(0, previous) + 1);
    }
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
        return repairReady(n,u,now,normalWait,REPAIR,playerNear,wreckPresent,nuclearLock);
    }
    static boolean repairReady(CampaignNode n, CampaignUnit u, long now, long normalWait, long recovery,
                               boolean playerNear, boolean wreckPresent, boolean nuclearLock) {
        if (u.alive() || u.retired || wreckPresent || nuclearLock) return false;
        boolean heavy = launcher(u.kind) || u.kind == CampaignKind.RADAR;
        if (heavy && n.pacRepairAt >= 0) return now >= n.pacRepairAt;
        if (playerNear || n.battleStart >= 0 && !CampaignVehicles.vehicle(u.kind)) return false;
        return now - u.lastHit >= (launcher(u.kind) ? recovery : normalWait);
    }
    /** Resolves an older in-flight round without the new pacNode field via its original launcher. */
    private static boolean belongsTo(CampaignSavedData d, CampaignNode n, int pacNode, long source) {
        if (pacNode >= 0) return pacNode == n.id;
        if (source == 0) return false;
        for (CampaignUnit u : d.units.values())
            if (u.node == n.id && launcher(u.kind) && u.contact == source) return true;
        return false;
    }

    /** One shared launch slot for both PAC-2 and PAC-3, including missile interceptions and lid-opening pending rounds.
     *  The saved-shot fallback protects the first launcher tick after a server restart, before live shots hydrate. */
    public static boolean holdsFire(CampaignSavedData d, CampaignNode n, Collection<CampaignShot> live, UUID candidate) {
        if (!manages(n)) return false;
        if (d.clock < n.pacNextLaunch) return true;
        for (CampaignUnit u : d.units.values()) {
            if (u.node != n.id || !launcher(u.kind) || !u.alive() || u.pending.isEmpty()) continue;
            if (!u.pending.hasUUID("UUID") || !u.pending.getUUID("UUID").equals(candidate)) return true;
        }
        Set<UUID> liveIds = new HashSet<>();
        for (CampaignShot s : live) {
            liveIds.add(s.id);
            if (!s.ended && !s.id.equals(candidate) && !s.pacReleased
                && belongsTo(d, n, s.pacNode, s.source)) return true;
        }
        for (var entry : d.shots.entrySet()) {
            if (liveIds.contains(entry.getKey()) || entry.getKey().equals(candidate)) continue;
            CompoundTag shot = entry.getValue();
            int pacNode = shot.contains("pacNode") ? shot.getInt("pacNode") : -1;
            if (!shot.getBoolean("pacReleased") && belongsTo(d, n, pacNode, shot.getLong("source"))) return true;
        }
        return false;
    }

    public static void tick(CampaignSavedData d, CampaignNode n) {
        if (!manages(n) || n.disabled) return;
        CampaignUnit p2 = CampaignRuntime.component(d, n, CampaignKind.PAC2);
        CampaignUnit p3 = CampaignRuntime.component(d, n, CampaignKind.PAC3);
        // No launchers ever created is a siting problem, not a player kill.
        if (p2 == null && p3 == null) return;
        boolean alive2 = p2 != null && p2.alive(), alive3 = p3 != null && p3.alive();
        if (!alive2 && !alive3) {
            if (n.pacRepairAt < 0) { n.pacRepairAt = d.clock + d.config.ticks("recovery"); n.pacEmptyAt = -1; d.setDirty(); }
            return;
        }
        if (n.pacRepairAt >= 0) {
            // A partial physical rebuild must not end the node's repair window.
            CampaignUnit radar = CampaignRuntime.component(d,n,CampaignKind.RADAR);
            if (d.clock < n.pacRepairAt || !alive2 || !alive3 || radar == null || !radar.alive()) return;
            n.pacRepairAt = -1; n.pacEmptyAt = -1; n.radarOffline = false; d.setDirty();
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
