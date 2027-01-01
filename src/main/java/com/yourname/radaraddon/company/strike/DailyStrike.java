package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignStrikeDensity;
import com.yourname.radaraddon.campaign.CampaignStrikeSite;
import com.yourname.radaraddon.campaign.CampaignStrikeSites;
import com.yourname.radaraddon.company.CompanySavedData;
import com.yourname.radaraddon.company.DailyBoard;
import com.yourname.radaraddon.company.DailyMission;
import com.yourname.radaraddon.company.DailyMissionKind;
import java.util.Collections;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class DailyStrike {
    private DailyStrike() {}

    public static StrikeTarget offer(ServerLevel level, UUID owner) {
        if (level == null || owner == null || level.dimension() != Level.OVERWORLD) return null;
        Random rng = new Random(owner.getMostSignificantBits() ^ owner.getLeastSignificantBits()
                ^ level.getGameTime() / DailyBoard.DAY);
        var sites = CampaignStrikeSites.builtSites(level);
        Collections.shuffle(sites, rng);
        for (var site : sites) {
            StrikeTarget target = pick(level, site, rng);
            if (target != null) return target;
        }
        return null;
    }

    static StrikeTarget pick(ServerLevel level, CampaignStrikeSite site, Random rng) {
        // 据点可能是广场或港池。复核不通过时换街区，不把空目标作为保底发出去。
        for (int i = 0; i < 10; i++) {
            boolean zone = i < 3 && site.zoneX.length > 0;
            double angle = i * 2.4 + rng.nextDouble();
            double r = i == 3 ? 0 : site.radius * (.2 + rng.nextDouble() * .43);
            StrikeTarget t = StrikeTargetPicker.pick(site.slot, site.name, site.x, site.z, site.radius,
                    zone ? site.zoneX : new int[]{site.x + (int)(r * Math.cos(angle))},
                    zone ? site.zoneZ : new int[]{site.z + (int)(r * Math.sin(angle))},
                    zone ? site.zoneNames : new String[]{"建筑群"}, zone ? site.zoneTags : null, rng.nextLong());
            if (valid(level, t)) return t;
        }
        return null;
    }

    public static boolean valid(ServerLevel level, StrikeTarget t) {
        return level != null && level.dimension() == Level.OVERWORLD && CampaignStrikeDensity.valid(level, t);
    }

    static boolean eligible(DailyMission m, long now) {
        return m != null && m.kind == DailyMissionKind.CITY_BOMBING && !m.closed && !m.complete
                && m.acceptedBy != null && m.strike != null && m.acceptedBy.equals(m.strike.acceptedBy)
                && now < m.deadline && m.strike.open(now);
    }

    static boolean record(DailyMission m, long now, UUID player, double x, double z, double power) {
        if (!eligible(m, now) || !m.acceptedBy.equals(player) || !m.strike.record(x, z, power, now)) return false;
        var d = m.strike;
        double ratio = d.credited / d.delivered;
        m.complete = StrikeScoring.yieldReached(d.delivered) && ratio >= StrikeConfig.FAIL_HIT_RATIO;
        m.progress = "投量 " + Math.round(d.delivered) + "/" + Math.round(StrikeConfig.REQUIRED_YIELD)
                + " · 命中 " + Math.round(ratio * 100) + "%";
        return true;
    }

    /** 明确的投弹者只查自己的任务。无归属时仅给最近且满足记录半径的接单人计一次。 */
    static void blast(ServerLevel level, Vec3 at, double power, UUID owner) {
        var data = CompanySavedData.get(level);
        long now = level.getGameTime();
        DailyMission target = null;
        if (owner != null) {
            var profile = data.byPlayer(owner);
            if (profile != null) target = DailyBoard.active(profile);
        } else {
            double nearest = Double.POSITIVE_INFINITY;
            for (var p : data.companies.values()) {
                var m = DailyBoard.active(p);
                if (!eligible(m, now) || !StrikeScoring.inRecordRange(m.strike.target, at.x, at.z)) continue;
                var player = level.getServer().getPlayerList().getPlayer(m.acceptedBy);
                if (player == null || player.serverLevel() != level || player.isSpectator() || !player.isAlive()) continue;
                Vec3 pos = CampaignIntel.playerPos(player);
                double distance = Math.hypot(pos.x - at.x, pos.z - at.z);
                if (distance >= nearest || distance > StrikeConfig.FALLBACK_REACH) continue;
                nearest = distance;
                target = m;
            }
            if (target != null) owner = target.acceptedBy;
        }
        if (record(target, now, owner, at.x, at.z, power)) {
            data.setDirty();
            StrikeOps.changed(owner);
        }
    }
}
