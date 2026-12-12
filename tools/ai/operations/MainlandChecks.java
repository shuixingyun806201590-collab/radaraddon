package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.city.*;
import java.util.*;
import net.minecraft.nbt.CompoundTag;

public final class MainlandChecks {
    static int checks;
    static void ok(boolean v){ checks++; if(!v) throw new AssertionError("check "+checks); }
    static int reads;
    static final CityTerrain field=new CityTerrain(){
        public int seaLevel(){return 63;}
        public int ground(int x,int z){reads++;return (int)(Math.hypot(x,z)>9600 ? 53 : 78+9*Math.sin(x*.001)*Math.cos(z*.002));}
        public int water(int x,int z){reads++;return Math.hypot(x,z)>9600?63:Integer.MIN_VALUE;}
    };
    public static void main(String[] args){
        double[] xs={-11000,11000,11000,-11000},zs={-11000,-11000,11000,11000};
        var avoid=List.of(new double[]{0,0,1200},new double[]{2000,-500,800});
        int oldReads=0,newReads=0;
        for(int seed=0;seed<12;seed++){
            var data=new CampaignCityData();List<int[]> towns=new ArrayList<>();
            for(int i=0;i<6;i++){
                int x=2600+i*1100,z=1100+i%2*1600;
                data.resite(i*4,x,z,120,i+1,x,70,z);
                towns.add(new int[]{x,z,120,2,0,0});
            }
            reads=0;
            CitySiting.townSite(field,new CityParams(),-4100,-3500,new double[][]{xs},new double[][]{zs},List.of(avoid),towns,120);
            oldReads+=reads;
            int mask=0;reads=0;
            for(int n=6;n<16;n++){
                int[] site=MainlandTowns.pick(field,xs,zs,avoid,towns,120,seed*200+n,(x,z)->9600-Math.hypot(x,z));
                ok(site!=null&&site[4]==-1);
                for(var a:avoid)ok(Math.hypot(site[0]-a[0],site[1]-a[1])>=a[2]+site[3]);
                for(var a:towns)ok(Math.hypot(site[0]-a[0],site[1]-a[1])>=a[2]+site[3]+600);
                int k=data.freeSlot(0,16);ok(k==n*4);
                data.resite(k,site[0],site[1],site[3],k,site[0],65,site[1]);
                mask|=1<<((site[0]<0?1:0)+(site[1]<0?2:0));
                towns.add(new int[]{site[0],site[1],site[3],1,0,0});
            }
            newReads+=reads;
            ok(mask==15);
            var loaded=CampaignCityData.load(data.save(new CompoundTag()));
            ok(loaded.freeSlot(0,16)==-1);
            for(int i=0;i<16;i++)ok(loaded.x[i*4]==towns.get(i)[0]&&loaded.z[i*4]==towns.get(i)[1]);
        }
        ok(newReads<oldReads*10);
        var cfg=new CampaignConfig();var t=cfg.save();t.putInt("cfg_ver",4);t.putDouble("towns_per_zone",6);
        cfg.load(t);cfg.mainlandDefaults(t);ok(cfg.get("towns_per_zone")==16);
        t.putDouble("towns_per_zone",4);cfg.load(t);cfg.mainlandDefaults(t);ok(cfg.get("towns_per_zone")==4);
        ok(cfg.set("towns_per_zone",6));t=cfg.save();cfg.load(t);cfg.mainlandDefaults(t);ok(cfg.get("towns_per_zone")==6);
        ok(!cfg.set("towns_per_zone",17));ok(!cfg.set("towns_per_zone",1.5));
        ok(MainlandBudget.spare(19,false,false)&&!MainlandBudget.spare(20,false,false));
        ok(!MainlandBudget.spare(10,true,false)&&!MainlandBudget.spare(10,false,true));
        ok(MainlandBudget.blocks(128,true)==40000&&MainlandBudget.blocks(128,false)==128&&MainlandBudget.blocks(96,true)==96);
        ok(!MainlandBudget.canSearch(36)&&!MainlandBudget.canSearch(Double.NaN));
        int available=0;
        for(int tick=0;tick<120;tick++){
            if(MainlandBudget.recovery(tick,30,false))available++;
            ok(!MainlandBudget.recovery(tick,30,true)&&!MainlandBudget.recovery(tick,33,false));
        }
        ok(available==20);
        System.out.println("PASS "+checks+" checks, 12 seeds, 120 new towns, calls/town old="+oldReads/12+" new="+newReads/120);
    }
}
