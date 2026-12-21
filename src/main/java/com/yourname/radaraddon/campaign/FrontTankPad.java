package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontSector;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** On an existing trench approach, inside its own district. Never prepare terrain or load a chunk. */
final class FrontTankPad {
    private FrontTankPad(){}
    // The columns start on opposite sides and close under normal navigation.
    static boolean paired(BlockPos a,BlockPos b){
        if(a==null || b==null)return true;
        double distance=a.distSqr(b);
        return distance>=36*36;
    }
    // Search the actual corridor between the two winding trenches. A fixed
    // offset series can miss a strip of legal origins indefinitely, especially
    // with five simulated chunks. Change depth every sweep of the same column.
    static int depth(FrontSector area,int sign,int k,int r,int attempt,int distance){
        if(distance>0)return distance;
        var edge=area.edge();
        int line=area.line(k,sign);
        int back=(FrontPlan.center(edge,k,sign,1)-line)*sign;
        int border=(line-edge.at(k))*sign;
        int lane=Math.floorMod(attempt+attempt/(area.to()-area.from())*3,13);
        if(distance<0){
            int margin=r+1+Math.floorMod(attempt/3,4);
            int room=border-margin;
            if(room>=r+2)return Math.max(distance,-room);
        }
        // Keep a rear preference; the full swept envelope is checked below.
        return switch(lane){
            case 0,1 -> Math.max(r+2,back/2);
            case 2,9,10 -> {
                double scale=Math.hypot(edge.bx()-edge.ax(),edge.bz()-edge.az())/(edge.hi()-edge.lo());
                int middle=(int)Math.round(scale*(edge.close()?60:88));
                yield Math.max(r+2,middle-border+Math.floorMod(attempt,5)-2);
            }
            case 3,4 -> r+3;
            case 5,6 -> Math.max(r+2,back/2-4);
            case 7,8 -> Math.max(r+2,back/2+3);
            default -> Math.max(r+2,16+Math.floorMod(attempt*7,23));
        };
    }
    static BlockPos locate(ServerLevel l,CampaignSavedData d,CampaignCityData cd,
                           FrontParty party,int which,int slot,int attempt,int r,int w,int h,int distance){
        var area=party.area;
        var e=area.edge();
        int sign=which==0?e.home():-e.home();
        int span=area.to()-area.from();
        int k=area.from()+Math.floorMod(attempt*17+span*(slot==2?3:2)/4,span);
        // A straight deployment column need not end on the exact plank
        // damaged by a shell. Still require an intact nearby firing line.
        if(!party.trenchAt(l,k) && !party.trenchAt(l,area.clamp(k-7))
                && !party.trenchAt(l,area.clamp(k+7)))return null;
        int m=area.line(k,sign)+sign*depth(area,sign,k,r,attempt,distance);
        int x=e.x(k,m),z=e.z(k,m);
        int top=CampaignVillages.surface(l,x,z);
        if(top<=l.getMinBuildHeight()+1 || top+h>=l.getMaxBuildHeight())return null;
        return check(l,d,cd,area,sign,new BlockPos(x,top-1,z),r,w,h);
    }
    // The trench builder deliberately interleaves these two surfaces with
    // dirt. Do not broaden natural soil tests elsewhere or allow slabs, boards,
    // occupied cells, water or a hole underneath the swept hull.
    static boolean support(BlockState b){
        return FrontSurvey.soil(b) || ((b.is(Blocks.PACKED_MUD) || b.is(Blocks.MUD))
                && b.getFluidState().isEmpty() && !b.hasBlockEntity());
    }
    static BlockPos check(ServerLevel l,CampaignSavedData d,CampaignCityData cd,FrontSector area,
                          int sign,BlockPos p,int r,int w,int h){
        if(r>16 || h>20 || !l.isPositionEntityTicking(p))return null;
        var e=area.edge();
        var q=new BlockPos.MutableBlockPos();
        int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
        // Native schematic and final heading are cardinal. Test both orientations before TAOV turns the hull.
        for(int x=p.getX()-r;x<=p.getX()+r;x++)for(int z=p.getZ()-r;z<=p.getZ()+r;z++){
            // Include the swept corners during assembly and heading correction.
            if(!l.isPositionEntityTicking(q.set(x,p.getY(),z)))return null;
            var chunk=CampaignVillages.chunk(l,x,z);
            if(chunk==null || !l.getWorldBorder().isWithinBounds(q.set(x,p.getY(),z)))return null;
            int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
            low=Math.min(low,y);high=Math.max(high,y);
            if(high-low>1 || Math.abs(y-p.getY())>1 || !support(chunk.getBlockState(q.set(x,y,z))))return null;
            if(!FrontSurvey.inDistrict(d,cd,e,sign,x,z) || (e.drill()?CampaignTerrain.drillProtected(l,x,z):CampaignTerrain.protectedArea(l,x,z))
                    || CampaignVillages.forbidden(l,d,x,z))return null;
            for(int dy=y+1;dy<=p.getY()+h+1;dy++)
                if(!FrontSurvey.grass(chunk.getBlockState(q.set(x,dy,z))))return null;
        }
        return new BlockPos(p.getX(),high,p.getZ());
    }
}
