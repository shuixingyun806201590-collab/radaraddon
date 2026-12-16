package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityTemplates;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;
import java.util.function.BiPredicate;

public final class HouseStairsChecks extends HouseRooms {
    private final HouseGrid grid;
    private static int trips;
    private static final String[] DIR={"south","east","north","west"};
    HouseStairsChecks(HouseGrid g,BiPredicate<Integer,Integer> lot){
        super(g,g.x,g.y,g.z,g.y-1,g.y+g.h,lot);
        grid=g;
        assert advance(0)==0 && !ready();
        int batches=0;
        while(!ready()){
            int used=advance(13);
            if(used<=0 || used>13 || ++batches>320)throw new AssertionError("budget");
        }
    }
    @Override protected int surface(int x,int y,int z){
        String floor=grid.at(x,y-1,z);
        if(floor.contains("_stairs[") && floor.contains("half=bottom") && grid.clear(x,y,z) && grid.clear(x,y+1,z)){
            for(int i=0;i<4;i++)if(floor.contains("facing="+DIR[i]))return STAIR+i;
        }
        return grid.standable(x,y,z)?grid.at(x,y,z).contains("_door[")?DOOR:FLAT:0;
    }
    @Override protected boolean headroom(int x,int y,int z){return grid.clear(x,y,z);}
    @Override protected int outlook(int x,int y,int z){
        for(int i=0;i<4;i++){
            int a=x+D[i],b=z+D[i+1];
            if(grid.at(a,y+1,b).contains("glass") && grid.solid(a,y,b) && grid.clear(a+D[i],y+1,b+D[i+1]))return i;
        }
        return -1;
    }
    private void trip(RoomStep first,RoomStep last){
        int count=0;
        for(RoomStep a=first;a!=last;){
            RoomStep b=next(a,last);
            if(b==null || ++count>4096 || Math.abs(a.x()-b.x())+Math.abs(a.z()-b.z())!=1 ||
                    Math.abs(a.y()-b.y())>1 || next(b,a)!=a)throw new AssertionError("non-reversible step");
            a=b;
        }
        trips++;
    }
    private static HouseGrid stack(){
        HouseGrid g=new HouseGrid(-11,64,-10,14);
        for(int x=-11;x<=-3;x++)for(int z=-10;z<=-6;z++)
            for(int y:new int[]{63,68,72,76})g.put(x,y,z,"floor");
        for(int base:new int[]{64,69}){
            int rise=base==64?5:4;
            for(int i=0;i<rise;i++){
                g.put(-9+i,base+i,-8,"minecraft:oak_stairs[facing=east,half=bottom]");
                if(i<rise-1)g.put(-9+i,base+rise-1,-8,"minecraft:air");
            }
        }
        for(int y:new int[]{64,69,73}){
            g.put(-8,y,-6,"wall");g.put(-8,y+1,-6,"minecraft:glass");
        }
        return g;
    }
    private static HouseStairsChecks survey(HouseGrid g){
        return new HouseStairsChecks(g,(x,z)->x>=-11 && x<=-3 && z>=-10 && z<=-6 && x+z<-9);
    }
    public static void main(String[] args){
        HouseStairsChecks map=survey(stack());
        assert map.get(-8,64,-7)!=null && map.get(-8,69,-7)!=null && map.get(-8,73,-7)!=null;
        assert map.get(map.posts().get(0)).y()==73 && map.get(map.posts().get(1)).y()==69;
        assert map.get(-3,64,-6)==null;
        RoomQueue q=new RoomQueue();
        for(int i=0;i<10;i++){
            int[] cell=q.reserve(new UUID(1,i),map.posts(),10);
            RoomStep p=map.get(cell);
            assert !p.stair() && p!=map.entrance();
            map.trip(map.entrance(),p);map.trip(p,map.entrance());
            q.refresh(survey(stack()).posts());
            assert q.cell(new UUID(1,i))==cell;
        }
        RoomQueue upgrades=new RoomQueue();
        UUID first=new UUID(2,1);
        upgrades.reserve(first,List.of(map.posts().get(5)),5);
        assert upgrades.offerWindow(first,map)==map.posts().get(0);
        assert map.rejoin(-9,69,-5)!=null && map.rejoin(-8,72,-3)==null;
        HouseGrid blocked=stack();
        blocked.put(-8,68,-8,"stone");
        assert survey(blocked).get(-8,69,-7)==null:"low headroom";
        HouseGrid bad=stack();
        bad.put(-8,65,-8,"minecraft:oak_stairs[facing=west,half=bottom]");
        assert survey(bad).get(-8,69,-7)==null:"reversed stair";
        HouseGrid missing=stack();missing.unloaded=-8;
        HouseStairsChecks partial=survey(missing);
        assert partial.incomplete() && partial.get(-8,73,-7)==null;
        int towers=0;
        for(var t:CityTemplates.kind("tower")){
            HouseStairsChecks test=new HouseStairsChecks(new HouseGrid(t),(x,z)->x>=0 && x<t.w && z>=0 && z<t.d);
            int floors=Integer.parseInt(t.name.replaceAll(".*[.]([0-9]+)f$","$1"));
            RoomStep high=test.get(test.posts().get(0));
            if(high.window()<0 || high.y()<(floors-2)*4 || high.y()>floors*4 || test.grid.open(high.x(),high.y(),high.z()))
                throw new AssertionError(t.name+" top "+high.y()+" window "+high.window());
            // A covered rooftop stair house has one real window. Also require an ordinary upper floor.
            assert test.posts().stream().map(test::get).anyMatch(p->p.y()<floors*4 &&
                p.y()>=(floors-2)*4 && p.window()>=0):t.name;
            for(int[] p:test.posts()){
                RoomStep to=test.get(p);
                test.trip(test.entrance(),to);test.trip(to,test.entrance());
                test.trip(high,to);
            }
            towers++;
            System.out.println(t.name+" highest window y="+high.y());
        }
        assert towers>=8;
        System.out.println("PASS "+towers+" towers, "+trips+" paths, stacked flights, doors, partial chunks and blocked stairs");
    }
}
