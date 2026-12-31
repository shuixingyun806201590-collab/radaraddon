package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import com.yourname.radaraddon.company.strike.StrikePhotoInput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * STRIKE-1 战役包桥：给公司轰炸合同列出已建成、未被玩家攻占的城市，提供城区地面快照与重规划。
 * 只读存档字段，不改城市状态；不加载区块。
 */
public final class CampaignStrikeSites {

    private CampaignStrikeSites() {}

    /** 服务端线程。只看主世界。 */
    public static List<CampaignStrikeSite> builtSites(ServerLevel l) {
        List<CampaignStrikeSite> out = new ArrayList<>();
        if (l == null || l.dimension() != Level.OVERWORLD) return out;
        CampaignCityData cd = CampaignCityData.get(l);
        CampaignSiegeData sd = CampaignSiegeData.get(l);
        for (int slot = 0; slot < CampaignCityData.SLOTS; slot++) {
            if (cd.state[slot] != CampaignCityData.BUILT) continue;
            if (sd.taken.contains(slot)) continue;
            // user 11-09 photo of "城市#2" showed untouched mountains: a town marked built with no snapshot or no chunk written
            // (RD-5's empty-plan case, an older build) is not a town on the ground - never a target
            if (cd.heights[slot] == null || cd.doneChunks[slot].isEmpty()) continue;
            int r = cd.radius[slot];
            if (r <= 0) continue;
            String[] who = CampaignCityBuild.who(cd, slot);
            String name = who != null && who.length > 0 && who[0] != null && !who[0].isEmpty() ? who[0] : "城市#" + (slot + 1);
            List<SiegeZone> zones = null;
            int[] packed = sd.seeds.get(slot);
            if (packed != null && packed.length > 0) zones = SiegeSeeds.unpack(packed);
            if (zones == null || zones.isEmpty()) {
                var layout=SiegeSeeds.layout(new SiegeGround(null,cd,slot,CampaignCityBuild.planOf(slot)),cd.x[slot],cd.z[slot],r,0);
                zones=layout==null?List.of():layout.zones;
            }
            int n = zones.size();
            int[] zx = new int[n], zz = new int[n];
            String[] names = new String[n], tags = new String[n];
            for (int i = 0; i < n; i++) {
                SiegeZone zn = zones.get(i);
                zx[i] = zn.x;
                zz[i] = zn.z;
                names[i] = zn.name();
                tags[i] = zn.letter;
            }
            out.add(new CampaignStrikeSite(slot, name, cd.x[slot], cd.z[slot], r, cd.ey[slot], zx, zz, names, tags));
        }
        return out;
    }

    /** 能当轰炸目标：已建成、有快照、确实写过区块、没被攻占。 */
    public static boolean validTarget(ServerLevel l, int slot) {
        if (l == null || slot < 0 || slot >= CampaignCityData.SLOTS) return false;
        CampaignCityData cd = CampaignCityData.get(l);
        return cd.state[slot] == CampaignCityData.BUILT && cd.heights[slot] != null && !cd.doneChunks[slot].isEmpty()
                && !CampaignSiegeData.get(l).taken.contains(slot);
    }

    /** 该城仍是已建成、未攻占（结算前复核用）。 */
    public static boolean stillBuilt(ServerLevel l, int slot) {
        if (l == null || slot < 0 || slot >= CampaignCityData.SLOTS) return false;
        return CampaignCityData.get(l).state[slot] == CampaignCityData.BUILT;
    }

    /**
     * 服务端线程：城镇建造日志（每个实际写下的方块，与规划器版本无关）在照片取景框里每一列最高的非空气方块 y；
     * 没写过的列为 Integer.MIN_VALUE。日志首次用时从磁盘读入（只读一次）；只读内存表，不碰区块。
     */
    public static int[] journalTops(ServerLevel l, int slot, int x0, int z0, int size) {
        int[] top = new int[size * size];
        java.util.Arrays.fill(top, Integer.MIN_VALUE);
        if (l == null || slot < 0 || slot >= CampaignCityData.SLOTS) return top;
        CampaignRoadJournal j = CampaignCityBuild.journal(l, slot);
        it.unimi.dsi.fastutil.ints.Int2BooleanOpenHashMap air = new it.unimi.dsi.fastutil.ints.Int2BooleanOpenHashMap();
        for (var it = j.placed.long2IntEntrySet().fastIterator(); it.hasNext(); ) {
            var e = it.next();
            long k = e.getLongKey();
            int x = net.minecraft.core.BlockPos.getX(k) - x0, z = net.minecraft.core.BlockPos.getZ(k) - z0;
            if (x < 0 || z < 0 || x >= size || z >= size) continue;
            int id = e.getIntValue();
            boolean isAir;
            if (air.containsKey(id)) isAir = air.get(id);
            else {
                isAir = net.minecraft.world.level.block.Block.stateById(id).isAir();
                air.put(id, isAir);
            }
            if (isAir) continue;
            int y = net.minecraft.core.BlockPos.getY(k), i = z * size + x;
            if (y > top[i]) top[i] = y;
        }
        return top;
    }

    /** 诊断：为什么拿不到这座城的规划（状态、快照、规划器版本）。 */
    public static String planStatus(ServerLevel l, int slot) {
        if (l == null || slot < 0 || slot >= CampaignCityData.SLOTS) return "bad slot " + slot;
        CampaignCityData cd = CampaignCityData.get(l);
        return "slot " + slot + " state " + cd.state[slot] + " centre " + cd.x[slot] + "," + cd.z[slot] + " r " + cd.radius[slot]
                + " snapshot " + (cd.heights[slot] != null) + " chunks done " + cd.doneChunks[slot].size() + " planner v" + cd.planner[slot]
                + " compatible " + com.yourname.radaraddon.campaign.city.CityPlanner.compatible(cd.planner[slot]);
    }

    /** 城区建城前地面快照（种子地形），没有则 null。只读，可交给工作线程。 */
    public static CityHeights heights(ServerLevel l, int slot) {
        if (l == null || slot < 0 || slot >= CampaignCityData.SLOTS) return null;
        CampaignCityData cd = CampaignCityData.get(l);
        return cd.state[slot] == CampaignCityData.BUILT ? cd.heights[slot] : null;
    }

    /** 服务端线程发起，城市线程池跑；规划器版本不符或无快照返回 null。 */
    public static CompletableFuture<CityPlan> replan(ServerLevel l, int slot) {
        if (l == null || slot < 0 || slot >= CampaignCityData.SLOTS) return null;
        CampaignCityData cd = CampaignCityData.get(l);
        if (cd.state[slot] != CampaignCityData.BUILT) return null;
        CityPlan mem = CampaignCityBuild.planOf(slot);
        if (mem != null) return CompletableFuture.completedFuture(mem);
        return CampaignCityBuild.replan(cd, slot);
    }

    /** 工作线程：把规划的房屋、街道、码头、跑道、铁路画进照片输入（纯 Java 实现见 CampaignStrikeRaster，离线可测）。 */
    public static void rasterizePlan(CityPlan plan, StrikePhotoInput in) {
        CampaignStrikeRaster.rasterizePlan(plan, in);
    }
}
