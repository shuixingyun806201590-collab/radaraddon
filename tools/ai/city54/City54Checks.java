package com.yourname.radaraddon.campaign.city;

import java.util.*;
import com.yourname.radaraddon.campaign.city.CityDistricts.District;
import com.yourname.radaraddon.campaign.road.*;

public class City54Checks {
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    static void identities(){
        for(int v=38;v<=54;v++)check(CityPlanner.compatible(v),"replay "+v);
        Set<Integer> provinces=new HashSet<>();
        for(int x=-16000;x<=16000;x+=400) for(int z=-16000;z<=16000;z+=400)
            provinces.add(CityIdentity.mainlandProvince(348,x,z));
        check(provinces.size()==4,"single continent");
        for(int p:provinces){
            Set<Integer> roles=new HashSet<>();
            for(int i=0;i<100;i++) for(boolean river:List.of(false,true))for(int r:List.of(2,23))
                roles.add(CityIdentity.role(river,false,r,p,i));
            check(roles.containsAll(List.of(1,2,3,4)),"roles "+p);
        }
        for(String prefix:List.of("kiefhoek","flats","warehouse","merchant","hotel")){
            var kinds=CityTemplates.kind(prefix.equals("kiefhoek")||prefix.equals("flats")?"branch":"harbour");
            int n=(int)kinds.stream().filter(t->t.name.startsWith(prefix)).count();
            Set<Integer> ids=new HashSet<>();
            for(int draw=0;draw<n;draw++){
                final int rank=draw;
                ids.add(CityDistricts.model(kinds,prefix,new Random(){
                    public int nextInt(int bound){ check(bound==n,"wrong pool");return rank; }
                }).index);
            }
            check(n>1 && ids.size()==n,prefix);
            System.out.println(prefix+" uniform ranks="+n);
        }
    }
    static void blocks(){
        CityPlan t=new CityPlan(0,0,380);
        t.station=new CityStation(274,0,1,0,0,1,68);
        for(int z=-130;z<=-100;z++) t.rail.add(CityPlan.cell(172,z));
        for(int i=80;i<=132;i++){
            t.street.put(CityPlan.cell(i,80),70);t.street.put(CityPlan.cell(i,132),70);
            t.street.put(CityPlan.cell(80,i),70);t.street.put(CityPlan.cell(132,i),70);
        }
        var a=new CityDistricts(t,1,CityIdentity.INDUSTRY,(x,z)->Math.abs(z-200));
        check(a.at(84,84,false)==a.at(128,128,false),"one real block");
        check(a.at(310,37,false)==District.STATION,"forecourt");
        check(a.at(310,-37,false)==District.WORKS,"station back");
        check(a.at(172,-132,false)==District.WORKS,"rail");
        check(a.at(181,-202,false)==District.WORKERS,"workers");
        check(a.at(12,174,false)==District.BANK,"bank");
        check(a.at(12,174,true)==District.QUAY,"port");
        t.seaPort=true;
        check(new CityDistricts(t,1,1,(x,z)->Math.abs(z-200)).at(12,174,false)==District.QUAY,"coast");
    }
    static void mask(){
        RoadGraph g=new RoadGraph();
        RoadParams p=new RoadParams();
        RoadEdge e=new RoadEdge();e.px=new int[]{-408,-400,-392,-384,-376};e.pz=new int[]{56,56,56,56,56};
        e.py=new int[]{70,70,70,70,70};e.kind=new byte[5];g.edges.add(e);
        RoadLine l=RoadCenterline.build(e,p);
        check(!g.warmBlockMask(p,k->null,10),"missing line");
        check(!g.warmBlockMask(p,k->l,2)&& !g.blockMaskReady(p),"partial mask");
        g.invalidate();
        for(int turn=0;turn<100 && !g.blockMaskReady(p);turn++)g.warmBlockMask(p,k->l,3);
        check(g.blockMaskReady(p),"completed");
        RoadMask first=g.blockMask(p);g.invalidate();RoadMask other=g.blockMask(p);
        check(first.count()>0 && first.count()==other.count(),"columns");
        first.raw().forEach((k,v)->check(Arrays.equals(v,other.raw().get(k)),"mask mismatch"));
    }
    static void sample(String mode){
        int r=mode.equals("industry") ? 300:220;
        var p=new CityParams();p.radius=r;p.province=0;
        CityTerrain t=new CityTerrain(){
            boolean waterAt(int x,int z){return mode.equals("coast")?z>73:mode.equals("river")&&Math.abs(z-67)<13;}
            public int ground(int x,int z){return waterAt(x,z)?54:66;}
            public int water(int x,int z){return waterAt(x,z)?63:Integer.MIN_VALUE;}
            public int seaLevel(){return 63;}
        };
        long seed=21;
        if(mode.equals("industry"))while(CityIdentity.role(false,false,0,0,seed)!=CityIdentity.INDUSTRY)seed++;
        var plan=CityPlanner.plan(t,p,0,0,-r-12,0,66,seed);
        var who=CityPlanner.who(t,p,0,0,seed);
        check(Arrays.equals(who,new String[]{plan.name,plan.kind,plan.province}),"identity replay");
        check(plan.station!=null && !plan.houses.isEmpty(),"no station/houses");
        check(mode.equals("industry") ? plan.kind.equals("industry"): plan.style.equals(mode),mode+" "+plan.style);
        var dist=new CityDistricts(plan,seed,Arrays.asList(CityIdentity.TYPES).indexOf(plan.kind),
                (x,z)->mode.equals("industry")?1000:Math.abs(z-67));
        var tally=new TreeMap<District,Integer>();
        for(var house:plan.houses){
            var rect=house.rect;
            tally.merge(dist.at((rect[0]+rect[2])/2,(rect[1]+rect[3])/2,false),1,Integer::sum);
        }
        System.out.println(mode+" "+plan.kind+" "+plan.houses.size()+" "+tally+" quay="+plan.quay.size()+" rail="+plan.rail.size());
        check(tally.containsKey(mode.equals("industry")?District.WORKS:mode.equals("river")?District.BANK:District.QUAY),"missing "+mode);
    }
    public static void main(String[] args) {
        identities();blocks();mask();
        for(String arg:args)sample(arg);
        System.out.println("PASS city54");
    }
}
