package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontSector;
import com.yourname.radaraddon.campaign.front.FrontApproach;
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
    static int column(FrontSector area,int slot,int attempt){
        int span=area.to()-area.from();
        // Scan adjacent columns first so an asynchronous request stays useful.
        return area.from()+Math.floorMod(attempt+span*(slot==2?3:2)/4,span);
    }
    static BlockPos locate(ServerLevel l,CampaignSavedData d,CampaignCityData cd,
                           FrontParty party,int which,int slot,int attempt,int r,int w,int h){
        var area=party.area;
        var e=area.edge();
        int sign=which==0?e.home():-e.home();
        int k=column(area,slot,attempt);
        // A straight deployment column need not end on the exact plank
        // damaged by a shell. Still require an intact nearby firing line.
        if(!party.trenchAt(l,k) && !party.trenchAt(l,area.clamp(k-7))
                && !party.trenchAt(l,area.clamp(k+7)))return null;
        int m=FrontApproach.rearMinor(area,k,sign);
        k=FrontApproach.rearMajor(e,k,sign);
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
