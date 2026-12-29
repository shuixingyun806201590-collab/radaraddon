package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontEdge;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.util.FakePlayer;

/** Server-thread state belonging to one campaign save. No chunk tickets, entities or global timers. */
final class FrontSites {
    private final Long2ObjectOpenHashMap<FrontSite> all = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<FrontSite> sampled = new Long2ObjectOpenHashMap<>();
    private final Set<FrontSite> changed = new LinkedHashSet<>();
    private final List<FrontSite> nearby = new ArrayList<>();
    private final List<FrontEdge> borders = new ArrayList<>();
    private int cursor;
    private long scanAt;

    void add(FrontSite site) {
        if (site == null || all.putIfAbsent(site.id, site) != null) return;
        if (!site.destroyed()) for (BlockPos p : site.points) sampled.put(p.asLong(), site);
        scanAt = 0;
    }

    void save(CompoundTag tag) {
        if (all.isEmpty()) return;
        ListTag sites = new ListTag();
        for (FrontSite site : all.values()) sites.add(site.save());
        tag.put("sites", sites);
    }

    void load(CompoundTag tag, Map<Long, Long> done) {
        for (Tag raw : tag.getList("sites", Tag.TAG_COMPOUND)) {
            FrontSite site = FrontSite.load((CompoundTag) raw);
            if (site != null && (done.getOrDefault(site.id, 0L) & (1 << 16)) != 0) add(site);
        }
    }

    // Detonate supplies candidates before the world change. Keep these as hints
    // only. Cancelled damage, protected blocks and multiple callbacks cannot add wear.
    void blast(List<BlockPos> blocks) {
        if (sampled.isEmpty()) return;
        for (BlockPos pos : blocks) {
            FrontSite site = sampled.get(pos.asLong());
            if (site != null) changed.add(site);
        }
    }

    boolean inspect(FrontSite site, java.util.function.Function<BlockPos, net.minecraft.world.level.block.state.BlockState> read,
                    CampaignSiegeData sd) {
        long before = site.damage();
        boolean intact = site.inspect(read);
        if (before != site.damage()) {
            sd.setDirty();
            if (site.destroyed()) for (BlockPos p : site.points) sampled.remove(p.asLong(), site);
        }
        return intact;
    }

    void invalidate() {
        nearby.clear();
        borders.clear();
        scanAt = 0;
    }

    private void scan(ServerLevel l, CampaignFronts fronts, List<FrontEdge> edges, long now) {
        invalidate();
        scanAt = now + 20;
        // Reuse the district index instead of walking every historical structure.
        Set<FrontSite> seen = new HashSet<>();
        for (var player : l.players()) {
            if (!player.isAlive() || player.isSpectator() || player instanceof FakePlayer) continue;
            var at = CampaignIntel.playerPos(player);
            int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
            for (var edge : edges) {
                int age = fronts.stage(edge.held());
                if (age < 3) continue;
                int k = edge.major(x, z);
                if (k < edge.lo() - FrontLayer.FLAK || k > edge.hi() + FrontLayer.FLAK) continue;
                int mid = Math.floorDiv(k, 32);
                int strips=(FrontLayer.FLAK+31)/32;
                for (int i = mid - strips; i <= mid + strips; i++) {
                    for(int sign=-1;sign<=1;sign+=2){
                    FrontSite site = all.get(edge.key(i, sign, 0));
                    if (site == null || !site.active(edge, age) || seen.contains(site)) continue;
                    BlockPos p = site.top();
                    if (Math.abs(p.getX() - x) > FrontLayer.FLAK || Math.abs(p.getZ() - z) > FrontLayer.FLAK) continue;
                    seen.add(site);
                    nearby.add(site);
                    borders.add(edge);
                    }
                }
            }
        }
    }

    void tick(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignSiegeData sd,
              List<FrontEdge> edges, long now) {
        if (all.isEmpty() || CampaignBudget.remaining() <= 0) return;
        if (!changed.isEmpty()) {
            var it = changed.iterator();
            FrontSite site = it.next();
            it.remove();
            inspect(site, p -> CampaignVillages.state(l, p), sd);
        }
        if (edges.isEmpty() || CampaignPacTest.active(d)) return;
        if (now >= scanAt) scan(l, sd.fronts, edges, now);
        // At most one AI evaluation per server tick. The cursor also advances on
        // unloaded positions, so a faraway town cannot hold up another player.
        int tries = Math.min(nearby.size(), 8);
        for (int i = 0; i < tries && CampaignBudget.remaining() > 0; i++) {
            if (cursor >= nearby.size()) cursor = 0;
            FrontEdge edge = borders.get(cursor);
            FrontSite site = nearby.get(cursor++);
            if (site.next > now || !site.active(edge, sd.fronts.stage(edge.held()))
                    || !sd.taken.contains(edge.held()) || sd.taken.contains(edge.other())
                    || !CampaignCityBuild.operational(cd,edge.held()) || !CampaignCityBuild.operational(cd,edge.other())) continue;
            BlockPos p = site.top();
            site.next = now + CampaignCityFlak.STEP;
            if (!l.isPositionEntityTicking(p) || !FrontSurvey.inDistrict(d, cd, edge, site.side, p.getX(), p.getZ())) continue;
            if (!inspect(site, pos -> CampaignVillages.state(l, pos), sd)) continue;
            if (CampaignBudget.remaining() > 0) site.next = now + FrontActions.act(l, d, site, now);
            return;
        }
    }

    String status() {
        int ruins = 0;
        for (var site : all.values()) if (site.destroyed()) ruins++;
        return " · 两侧工事 " + all.size() + "（已毁 " + ruins + "）";
    }
}
