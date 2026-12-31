package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import net.minecraft.nbt.CompoundTag;

/** A city's approach keeps its coordinates and strip keys when the front changes sides. */
record CityFrontZone(int town, int direction, long site, int from, int cross, int stage, int opponent, boolean held) {
    static final int WIDTH=128;
    static int heading(int dx,int dz) {
        return Math.abs(dx)>=Math.abs(dz)?(dx>=0?0:2):(dz>=0?1:3);
    }
    static int aligned(int x){return Math.floorDiv(x+16,32)*32-WIDTH/2;}
    boolean active(){return opponent>=0;}
    FrontEdge edge(){
        boolean alongX=(direction&1)!=0;
        int home=direction<2?-1:1;
        int rival=active()?opponent:town;
        long seed=FrontEdge.mix(site^(0x3a2b7c120a9dL+direction)^((long)from<<32)^(cross&0xffffffffL));
        return new FrontEdge(held?town:rival,held?rival:town,
            alongX?from:cross,alongX?cross:from,alongX?from+WIDTH:cross,alongX?cross:from+WIDTH,
            held?home:-home,seed,true,town);
    }
    /** Read the live province cells along the approaches, once per map refresh. No chunk lookup. */
    int control(CampaignSiegeData sd){
        if(!sd.territory.ready(town))return -1;
        var e=edge();
        int mask=0;
        for(int k=from+16;k<from+WIDTH;k+=32)for(int r=-96;r<=96;r+=48){
            var point=new net.minecraft.world.phys.Vec3(e.x(k,cross+r),0,e.z(k,cross+r));
            mask|=sd.territory.controls(CampaignCityData.zoneOf(town),town,point)?1:2;
            if(mask==3)return mask;
        }
        return mask;
    }
    static boolean reached(boolean own,int control){
        return control<0 || (control & (own?2:1))!=0;
    }
    CityFrontZone update(CampaignCityData cd,CampaignSiegeData sd){
        int nearest=-1;
        double distance=Double.POSITIVE_INFINITY;
        for(int i=CampaignCityData.zoneOf(town);i<cd.state.length;i+=CampaignCityData.ZONES){
            if(i==town || !CampaignCityBuild.operational(cd,i))continue;
            int dx=cd.x[i]-cd.x[town],dz=cd.z[i]-cd.z[town];
            if(heading(dx,dz)!=direction)continue;
            double d=(double)dx*dx+(double)dz*dz;
            if(d<distance){distance=d;nearest=i;}
        }
        boolean own=sd.taken.contains(town);
        if(nearest>=0 && (sd.taken.contains(nearest)==own || !reached(own,control(sd))))nearest=-1;
        return new CityFrontZone(town,direction,site,from,cross,stage,nearest,own);
    }
    static CityFrontZone plan(CampaignCityData cd,CampaignSavedData d,int town,int direction,long site,ContinentGuide guide){
        boolean alongX=(direction&1)!=0;
        int major=alongX?cd.x[town]:cd.z[town], minor=alongX?cd.z[town]:cd.x[town];
        double[] water=new double[6];
        // Keep room behind both rows for the ordinary 250-block reinforcement route.
        for(int offset:new int[]{0,96,-96,192,-192}){
            int from=aligned(major)+offset;
            int cross=minor+(direction<2?1:-1)*(cd.radius[town]+384);
            var zone=new CityFrontZone(town,direction,site,from,cross,1,-1,false);
            var e=zone.edge();
            boolean dry=true;
            for(int k=from+8;k<from+WIDTH;k+=28)for(int side:new int[]{-1,1}){
                int m=cross+side*44, x=e.x(k,m),z=e.z(k,m);
                if(!FrontSurvey.inDistrict(d,cd,e,side,x,z) ||
                        guide!=null && (guide.coast(x,z)<12 || guide.water(x,z,water) && water[0]<8))dry=false;
            }
            if(dry)return zone;
        }
        return null;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("town",town);t.putInt("direction",direction);t.putLong("site",site);
        t.putInt("from",from);t.putInt("cross",cross);t.putInt("stage",stage);
        t.putBoolean("active",active());t.putInt("opponent",opponent);t.putBoolean("held",held);
        return t;
    }
    static CityFrontZone load(CompoundTag t){
        int town=t.getInt("town"),dir=t.getInt("direction"),from=t.getInt("from"),cross=t.getInt("cross");
        int other=t.getBoolean("active")?t.getInt("opponent"):-1;
        if(!t.contains("site") || !t.contains("from") || !t.contains("cross") || !t.contains("town")
                || !t.contains("direction") || town<0 || town>=CampaignCityData.SLOTS || dir<0 || dir>=4
                || other>=CampaignCityData.SLOTS || other==town || Math.abs((long)cross)>=30000000
                || Math.abs((long)from)>=30000000 || from%32!=0)return null;
        return new CityFrontZone(town,dir,t.getLong("site"),from,cross,Math.max(1,Math.min(4,t.getInt("stage"))),
                other,t.getBoolean("held"));
    }
}
