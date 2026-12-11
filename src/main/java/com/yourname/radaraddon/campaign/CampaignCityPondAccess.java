package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPondDependencyAccess;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Uses the same global FULL/non-ticking queue as remote city construction, under an independent pond owner. */
final class CampaignCityPondAccess implements CityPondDependencyAccess<ServerLevel> {
    private CampaignFarLease lease;
    private UUID leaseOwner;
    private boolean nativeDh;
    private UUID family;
    void family(UUID value) { family = value; }
    boolean route(boolean next) {
        if (nativeDh == next) return false;
        if (lease != null) lease.release();
        lease = null; leaseOwner = null; nativeDh = next;
        return true;
    }
    @Override public boolean prepare(ServerLevel level, long chunk, UUID owner) {
        if (lease == null || !owner.equals(leaseOwner)) {
            if (lease != null) lease.release();
            lease = new CampaignFarLease(owner, nativeDh); leaseOwner = owner;
        }
        CampaignConstruction.family(owner, family);
        return lease.prepare(level, chunk);
    }
    @Override public void release(ServerLevel level, long chunk, UUID owner) {
        if (lease != null && owner.equals(leaseOwner)) lease.release(chunk);
    }
}
