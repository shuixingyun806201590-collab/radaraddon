package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.para.ParatrooperEntity;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import com.yourname.radaraddon.radionet.AirdropOps;
import com.yourname.radaraddon.radionet.AirdropSortie;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PA-4: once a second, a contested stronghold may spend one reinforcement dispatch on an enemy
 * transport. When the stick has gathered, they are replaced by the same number of siege infantry
 * going for the stronghold. Not saved. Top-level.
 */
public final class CampaignAirdrop {
    /** Site id to the wave that already dropped. */
    private static final Map<Integer, Integer> DROPPED_WAVE = new HashMap<>();

    private CampaignAirdrop() {}

    public static void consider(ServerLevel l, CampaignSavedData d, CampaignSite s) {
        if (l == null || d == null || s == null) return;
        if (d.config.get("airdrop_enabled") <= 0) return;
        settle(l, d, s);
        CampaignNode n = d.nodes.get(s.node);
        boolean near = playersNear(l, d, s);
        boolean ready = n != null && CampaignReinforcements.ready(n, d.clock, d.config);
        boolean dropped = DROPPED_WAVE.getOrDefault(s.id, -1) == s.wave;
        boolean contested = s.state == CampaignSite.CONTESTED;
        if (!CampaignAirdropRules.wants(contested, s.wave, dropped, ready, near)) return;
        double[] at = CampaignAirdropRules.point(s.pos.x, s.pos.z, n.pos.x, n.pos.z);
        double heading = Math.toDegrees(CampaignAirdropRules.heading(s.pos.x, s.pos.z, n.pos.x, n.pos.z));
        int size = (int) Math.round(d.config.get("airdrop_size"));
        if (size < 1) size = 1;
        if (size > AirdropCatalog.SEATS) size = AirdropCatalog.SEATS;
        n.dispatched++;
        String err = AirdropOps.launchCampaign(l, s.id, "campaign-faction-" + n.faction, new Vec3(at[0], s.pos.y, at[1]), size, heading);
        if (err != null) {
            n.dispatched--;
            RadarAddonMod.LOGGER.info("[PA4] campaign site {}: transport refused ({})", s.id, err);
            return;
        }
        DROPPED_WAVE.put(s.id, s.wave);
        RadarAddonMod.LOGGER.info("[PA4] campaign site {}: dispatched {} (node {} budget used {})", s.id, size, n.id, n.dispatched);
    }

    private static void settle(ServerLevel l, CampaignSavedData d, CampaignSite s) {
        long now = l.getGameTime();
        for (AirdropSortie sortie : AirdropOps.sorties()) {
            if (sortie.campaignSite != s.id || !AirdropOps.campaignReady(l, sortie, now)) continue;
            List<ParatrooperEntity> live = AirdropOps.living(l, sortie);
            int n = live.size();
            int[] xs = new int[n], ys = new int[n], zs = new int[n];
            for (int i = 0; i < n; i++) {
                ParatrooperEntity t = live.get(i);
                xs[i] = t.blockPosition().getX();
                ys[i] = t.blockPosition().getY();
                zs[i] = t.blockPosition().getZ();
                t.discard();
            }
            int before = SiegeInfantry.alive(ContestGroundPlan.soldierKey(s.id));
            int[] why = new int[SiegeInfantry.WHY.length];
            if (n > 0) SiegeInfantry.spawnContest(l, ContestGroundPlan.soldierKey(s.id), xs, ys, zs, n, s.pos.x, s.pos.z, n, why);
            int made = Math.max(0, SiegeInfantry.alive(ContestGroundPlan.soldierKey(s.id)) - before);
            RadarAddonMod.LOGGER.info("[PA4] campaign site {}: dropped {}, infantry {}", s.id, n, made);
            AirdropOps.close(l.getServer(), sortie, "campaign convert");
        }
    }

    private static boolean playersNear(ServerLevel l, CampaignSavedData d, CampaignSite s) {
        for (ServerPlayer p : l.players()) {
            if (CampaignIntel.exempt(d, p) || !p.isAlive()) continue;
            Vec3 at = CampaignIntel.playerPos(p);
            if (at != null && at.distanceToSqr(s.pos.x, at.y, s.pos.z) <= CampaignAirdropRules.PLAYER_R * CampaignAirdropRules.PLAYER_R) return true;
        }
        return false;
    }

    public static void clear() {
        DROPPED_WAVE.clear();
    }
}
