package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.List;

/** Transient, read-only, sliced survey. Only a complete lane with viable plots is published. */
final class RoadsideSurvey {
    final int x,z,dx,dz,roadY;
    final RoadsidePlan plan;
    final long anchor;
    private final int[] lane;
    private final List<CampaignVillageWrite> writes=new ArrayList<>();
    private int plot=-1, col, checkpoint, floor, accepted;
    private boolean failed, hasBuilding, hasOrchard, hasMarket, hasWell;

    RoadsideSurvey(int x,int y,int z,int dx,int dz,long seed) {
        this.x=x;this.z=z;this.dx=dx;this.dz=dz;roadY=y;
        this.anchor=BlockPos.asLong(x,y,z);
        plan=new RoadsidePlan(seed);
        lane=new int[plan.length+1];
    }
    private BlockPos pos(int u,int y,int v) {
        return new BlockPos(x+v*dx-u*dz,y,z+v*dz+u*dx);
    }
    boolean done(){return failed || plot==plan.plots.size();}

    void step(ServerLevel l,CampaignSavedData d,long until) {
        for(int k=0;k<24 && !done() && System.nanoTime()<until;k++) {
            if(plot<0){
                int v=6+col/3, u=(col%3==0?0:col%3==1?-1:1);
                BlockPos at=pos(u,0,v);
                int ground=ground(l,at);
                if(ground==Integer.MIN_VALUE){failed=true;return;}
                if(u==0)lane[v]=ground;
                int y=lane[v];
                if(Math.abs(y-(v==6?roadY:lane[v-1]))>1 || !column(l,d,at,ground,y,
                        u==1 && v%14==8 ? new String[]{"stone_bricks","dark_oak_fence","dark_oak_fence","ochre_froglight","deepslate_tile_slab"} :
                        new String[]{Math.abs(u)==1?"cobblestone":"andesite",null,null,null})) {
                    failed=true;return;
                }
                if(++col==(plan.length-5)*3){plot=0; col=0;checkpoint=writes.size();}
                continue;
            }
            RoadsidePlot p=plan.plots.get(plot);
            int width=2*p.width()+1;
            // Entrance walk from the lane edge, then local frontage from left to right.
            int v=col<2 ? 0 : (col-2)%width-p.width();
            int u=col<2 ? col+2 : 4+(col-2)/width;
            BlockPos at=pos(p.side()*u,0,p.along()+v);
            int ground=ground(l,at);
            if(col==0)floor=lane[p.along()];
            if(col==1 && ground!=Integer.MIN_VALUE)floor+=Integer.compare(ground,floor);
            String[] states=col<2 ? new String[]{"andesite",null,null,null} :
                    RoadsidePlan.column(p,v,u-4);
            if(ground==Integer.MIN_VALUE || !column(l,d,at,ground,floor,states)){
                writes.subList(checkpoint,writes.size()).clear();
                plot++;col=0;
            } else if(++col==width*p.depth()+2){
                hasMarket |= p.use()==RoadsidePlan.MARKET;
                hasWell |= p.use()==RoadsidePlan.WELL;
                hasBuilding |= p.use()!=RoadsidePlan.ORCHARD && p.use()!=RoadsidePlan.WELL && p.use()!=RoadsidePlan.MARKET;
                hasOrchard |= p.use()==RoadsidePlan.ORCHARD;
                accepted++;plot++;col=0;checkpoint=writes.size();
            }
        }
    }

    private int ground(ServerLevel l,BlockPos at) {
        int top=CampaignVillages.surface(l,at.getX(),at.getZ());
        if(top==Integer.MIN_VALUE || top<=l.getMinBuildHeight()+2 || top+20>=l.getMaxBuildHeight())
            return Integer.MIN_VALUE;
        BlockState state=CampaignVillages.state(l,at.atY(top-1));
        return state!=null && !state.hasBlockEntity() && state.getFluidState().isEmpty()
                && CampaignVillages.naturalGround(state) ? top-1 : Integer.MIN_VALUE;
    }

    private boolean column(ServerLevel l,CampaignSavedData d,BlockPos at,int ground,int level,String[] ids) {
        int a=at.getX(), b=at.getZ();
        if (Math.abs(ground-level)>2 || !d.regions.get(0).contains(a,b)
                || CampaignVillages.forbidden(l,d,a,b) || CampaignTerrain.protectedArea(l,a,b)) return false;
        // Keep the road shoulders free even where the centreline bends toward a plot.
        if(CampaignRoadQuery.isPlanned(l,a-1,b)||CampaignRoadQuery.isPlanned(l,a+1,b)
                || CampaignRoadQuery.isPlanned(l,a,b-1)||CampaignRoadQuery.isPlanned(l,a,b+1))return false;
        for(int y=Math.min(ground,level);y<=Math.max(ground+2,level+ids.length-1);y++){
            BlockPos p=at.atY(y);
            BlockState old=CampaignVillages.state(l,p);
            if(old==null || old.hasBlockEntity() || !old.getFluidState().isEmpty()
                    || (y>ground ? !CampaignVillages.soft(old) : !CampaignVillages.naturalGround(old)))return false;
            int h=y-level;
            String id=h<0?"cobblestone":h<ids.length?ids[h]:null;
            BlockState want=id==null?Blocks.AIR.defaultBlockState():CampaignCityBuild.state("minecraft:"+id);
            if(want.is(Blocks.LADDER)){
                int side=plan.plots.get(plot).side();
                want=want.setValue(LadderBlock.FACING,Direction.fromDelta(side*dz,0,-side*dx));
            }
            if(old==want)continue;
            if(CampaignVillages.owns(l,p) || CampaignProtection.locked(l,p) || CampaignRoads.placedByRoads(l,p,old))return false;
            writes.add(new CampaignVillageWrite(p,old,want,false));
        }
        return true;
    }

    CampaignVillageSite finish(){
        if(!done() || failed || !hasBuilding || plan.type==RoadsidePlan.FARM && !hasOrchard || accepted < switch(plan.type){
            case RoadsidePlan.TOWN -> 6; case RoadsidePlan.VILLAGE -> 4;
            case RoadsidePlan.FARM -> 3; default -> 1;
        })return null;
        CampaignVillageSite s=new CampaignVillageSite();
        s.anchor=anchor;s.node=RoadsideSettlements.NODE;s.layoutSeed=plan.seed;
        s.type=hasMarket?"赶集小镇":hasWell?"井亭驿站":RoadsidePlan.NAMES[plan.type];
        s.combinationKey="roadside-v1";
        s.clusterChosen=true;s.clusterX=x+dx*plan.length/2;s.clusterZ=z+dz*plan.length/2;
        s.slot=accepted;
        // Support before attachment. The existing village journal retains pending writes across restarts.
        for(var w:writes)if(!w.placed().is(Blocks.LADDER))s.writes.add(w);
        for(var w:writes)if(w.placed().is(Blocks.LADDER))s.writes.add(w);
        return s;
    }
}
