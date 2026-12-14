package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityStation;
import com.yourname.radaraddon.campaign.rail.RailRepairPlan;
import com.yourname.radaraddon.campaign.rail.RailRepairPatch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Server-thread repair queue. Only immutable route copies and a directory go to the worker. */
final class CampaignRailRepair {
    private CampaignRailRepair() {}
    private static CompletableFuture<RailRepairPlan> pending;
    private static RailRepairPlan plan;
    private static final List<CampaignRailData.Line> sources = new ArrayList<>();
    private static boolean started;
    private static int fixed, joined;

    static void clear() {
        if (pending!=null) pending.cancel(false);
        pending=null;
        plan=null;
        sources.clear();
        started=false;
        fixed=joined=0;
    }

    static void tick(ServerLevel l, CampaignCityData cd, CampaignRailData rd) {
        if (rd.repairBefore==0 || l.players().isEmpty() || (l.getGameTime() & 3)!=0) return;
        if (!started) {
            started=true;
            Map<Integer,List<int[]>> routes=new TreeMap<>();
            for (var line : rd.lines) {
                if (line.id>=rd.repairBefore || line.state!=CampaignRailData.BUILT || line.nodes.length<10
                        || !CampaignRailLines.current(cd,rd,line)) continue;
                sources.add(line);
                routes.put(line.id,line.route());
            }
            if (routes.size()<2) return;
            var dir=CampaignRoadJournal.dir(l.getServer());
            pending=CompletableFuture.supplyAsync(() -> {
                try { return RailRepairPlan.read(dir,routes); }
                catch (IOException e) { throw new CompletionException(e); }
            },net.minecraft.Util.backgroundExecutor());
            return;
        }
        if (pending!=null && pending.isDone()) {
            try {
                plan=pending.join();
                plan.patches.removeIf(p -> rd.restored.contains(p.key()));
                plan.curves.removeIf(c -> rd.linked.contains(pair(end(c,0),end(c,3))));
                RadarAddonMod.LOGGER.info("Campaign rail repair: {} positions, {} curves pending",plan.patches.size(),plan.curves.size());
            } catch (CompletionException e) {
                RadarAddonMod.LOGGER.warn("Campaign rail repair: skipping unreadable journals",e);
            } finally { pending=null; }
        }
        if (plan==null) return;
        for (var line : sources) {
            if (line.state!=CampaignRailData.BUILT || !CampaignRailLines.current(cd,rd,line)) {
                clear(); // an undo or relocated station invalidates the frozen snapshot
                return;
            }
        }
        long until=System.nanoTime()+400000;
        int previous=fixed+joined;
        for (int i=Math.min(24,plan.patches.size()); i>0 && fixed+joined-previous<4 && System.nanoTime()<until; i--) {
            var patch=plan.patches.remove();
            BlockPos pos=BlockPos.of(patch.key());
            if (!loaded(l,pos)) { plan.patches.add(patch); continue; }
            if (restore(l,pos,patch)) {
                rd.restored.add(patch.key());
                rd.setDirty();
                fixed++;
            }
        }
        for (int i=Math.min(12,plan.curves.size()); i>0 && System.nanoTime()<until; i--) {
            var c=plan.curves.remove();
            BlockPos a=end(c,0), b=end(c,3);
            if (!loaded(l,a) || !loaded(l,b)) { plan.curves.add(c); continue; }
            if (CampaignProtection.locked(l,a) || CampaignProtection.locked(l,b)) continue;
            if (!compatible(l,a,c[12],c[13]) || !compatible(l,b,c[14],c[15])) {
                if (!plan.patches.isEmpty()) plan.curves.add(c);
                continue;
            }
            if (CampaignRailBlocks.curve(l,c)) {
                changed(l,a); changed(l,b);
                rd.linked.add(pair(a,b));
                rd.setDirty();
                joined++;
            }
            break;
        }
        if (fixed+joined!=previous && (previous==0 || previous/16!=(fixed+joined)/16 || plan.patches.isEmpty() && plan.curves.isEmpty()))
            RadarAddonMod.LOGGER.info("Campaign rail repair: restored {} blocks, verified {} curves",fixed,joined);
        if (plan.patches.isEmpty() && plan.curves.isEmpty()) plan=null;
    }

    private static BlockPos end(double[] c,int i) { return BlockPos.containing(c[i],c[i+1],c[i+2]); }
    private static long pair(BlockPos a,BlockPos b) {
        long x=a.asLong(), y=b.asLong();
        return Long.rotateLeft(Math.min(x,y)*0x9e3779b97f4a7c15L,23) ^ Math.max(x,y);
    }
    private static boolean loaded(ServerLevel l,BlockPos p) {
        return l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;
    }
    private static void changed(ServerLevel l,BlockPos p) {
        CampaignFarPreparation.changed(l,p.getX()>>4,p.getZ()>>4);
    }
    private static boolean compatible(ServerLevel l,BlockPos pos,double x,double z) {
        BlockState state=l.getBlockState(pos);
        int axis= Math.abs(x)<1e-6 ? 2 : Math.abs(z)<1e-6 ? 1 : x*z>0 ? 4 : 8;
        return CampaignRailBlocks.track(state) && (CampaignRailBlocks.axes(state) & axis)!=0
                && state.getBlock()==CampaignCityBuild.state(
                CityStation.TRACK_BLOCK+"[shape=xo,turn=true,waterlogged=false]").getBlock();
    }
    private static boolean restore(ServerLevel l,BlockPos pos,RailRepairPatch patch) {
        BlockState old=l.getBlockState(pos);
        if (CampaignProtection.locked(l,pos) || !CampaignStateNames.name(Block.getId(old)).equals(patch.after())) return false;
        BlockState rail=CampaignCityBuild.state(CityStation.TRACK_BLOCK+"[shape="+patch.shape()+",turn="+patch.turn()+",waterlogged=false]");
        if (!CampaignRailBlocks.track(rail)) return false;
        if (CampaignRailBlocks.track(old)) rail=CampaignRailBlocks.merge(old,rail);
        else if (old.hasBlockEntity() || !old.getFluidState().isEmpty()) return false;
        if (old==rail || !l.setBlock(pos,rail,CampaignCityWork.FLAGS)) return false;
        l.scheduleTick(pos,rail.getBlock(),1);
        changed(l,pos);
        return true;
    }
}
