package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityTemplates;
import java.util.*;

public final class RoomWindowChecks {
    private static final UUID a=new UUID(1,1),b=new UUID(1,2),npc=new UUID(2,1);
    private static final RoomWindow south=new RoomWindow(0,74,0,0,1,true);
    private static RoomView offer(RoomQueue q,RoomWindow w,boolean edge,double x,double y,double z){
        return RoomView.offer(null,q,w,edge,a,.5,74,.5,1.62,72,x,y,z);
    }
    private static void opening(){
        for(int dir=0;dir<4;dir++){
            var w=new RoomWindow(-50,74,-8,dir,1,true);
            double x=w.x()+.5,z=w.z()+.5;
            double f=w.fraction(false,1.62,x+18*w.dx(),75.5,z+18*w.dz());
            assert f>0 && f<1 && Math.abs(f*18-1.501)<.0001;
            assert w.fraction(false,1.62,x-18*w.dx(),75.5,z-18*w.dz())<0;
            assert w.fraction(false,1.62,x+9,75.5,z+9)<0;
            assert w.fraction(false,1.62,x+8*w.dx(),65.1,z+8*w.dz())<0;
            assert w.fraction(true,1.62,x+8*w.dx(),65.1,z+8*w.dz())>0;
            assert w.fraction(true,1.62,x+2*w.dx(),65.1,z+2*w.dz())<0;
            assert w.fraction(false,1.62,x+8*w.dx(),82,z+8*w.dz())<0;
            assert w.view(true).y()==75 && w.view(true).x()==w.columnX() && w.view(true).z()==w.columnZ();
            assert w.view(false).y()==74 && w.view(false).spot()[3]==w.dx();
        }
        assert new RoomWindow(0,74,0,0,1,false).fraction(true,1.62,.5,65,8.5)<0;
        var shop=new RoomWindow(0,74,0,0,0,true);
        assert shop.view(true).y()==74 && shop.fraction(true,1.62,.5,65,8.5)>0;
    }
    private static void choose(){
        RoomQueue q=new RoomQueue();
        RoomWindow low=new RoomWindow(0,64,0,0,1,true);
        RoomWindow north=new RoomWindow(0,74,-8,2,1,true);
        assert offer(q,south,false,.5,75.5,80)==null;
        assert offer(q,south,false,.5,75.5,-16)==null && offer(q,north,false,.5,75.5,-16)!=null;
        Map<UUID,Integer> offsets=new HashMap<>();
        List<RoomView> choices=new ArrayList<>();
        for(RoomWindow w:List.of(low,south,north))for(boolean edge:List.of(false,true)){
            var option=offer(q,w,edge,.5,65,8.5);
            if(option!=null)choices.add(option);
        }
        assert choices.size()==3;
        var ledge=RoomView.choose(choices,offsets,npc,v->true,()->true);
        assert ledge.window()==south && ledge.edge();
        var downstairs=RoomView.choose(choices,offsets,npc,v->v.window()!=south,()->true);
        assert downstairs.window()==low && !downstairs.edge();
        assert RoomView.choose(choices,offsets,npc,v->false,()->true)==null;
        choices.clear();
        // 72 rejected alternatives cannot starve the next opening, even with a per-pass budget.
        for(int i=0;i<=72;i++)choices.add(new RoomView(new RoomWindow(i,64,0,0,1,true),false,a,.5,i,1.62));
        int[] checks={0};
        RoomView found=null;
        for(int i=0;i<10;i++){
            int limit=checks[0]+8;
            found=RoomView.choose(choices,offsets,npc,v->{checks[0]++;return v.window().x()==72;},()->checks[0]<limit);
            assert (i==9)==(found!=null);
        }
        assert checks[0]==73 && offsets.isEmpty();
    }
    private static void reservations(){
        RoomQueue q=new RoomQueue();
        List<int[]> homes=List.of(new int[]{4,74,0},new int[]{6,74,0});
        q.reserve(a,homes,0);q.reserve(b,homes,0);
        assert offer(q,new RoomWindow(6,74,0,0,1,true),false,6.5,75.5,20)==null;
        RoomVisit t=new RoomVisit(npc,south,true,5);
        assert q.visit(a,t,5) && !q.available(a,5) && q.watching(npc);
        assert !q.visit(b,new RoomVisit(npc,new RoomWindow(8,64,2,2,1,false),false,5),5);
        assert !q.visit(b,new RoomVisit(new UUID(2,2),south,false,5),5);
        assert !q.free(b,new RoomWindow(0,74,2,2,1,true));
        q.refresh(homes);
        assert q.cell(a)==homes.get(0) && q.trip(a)==t;
        assert !t.current(6);
        t.update(10,true,1);
        assert t.current(10) && !t.active();
        t.step(10);t.arrived(20,255);
        t.update(25,true,0);t.update(30,true,0);
        assert t.active();
        t.update(35,true,0);
        assert t.returning && !t.active() && !q.watching(npc);
        q.endVisit(a,55);
        assert !q.available(a,60) && q.available(a,85) && q.cell(a)==homes.get(0);
        RoomVisit lost=new RoomVisit(npc,south,false,90);
        lost.update(100,false,1);assert !lost.returning;
        lost.update(105,false,1);assert lost.returning;
        RoomVisit idle=new RoomVisit(npc,south,true,90);
        idle.step(90);assert idle.stalled(131,false);
        idle.arrived(95,1);idle.update(195,true,1);
        assert idle.returning;
        assert q.visit(a,new RoomVisit(npc,south,true,200),200);
        q.vacate(a);assert q.trip(a)==null && q.free(b,south);
        q.reserve(a,homes,210);
        assert q.visit(a,new RoomVisit(npc,south,false,210),210);
        assert q.trim(223) && q.trip(a)==null;
        q.retryLater(south,225);
        q.trim(300);assert !q.free(a,south);
        q.trim(345);assert q.free(a,south);
    }
    private static void towers(){
        int count=0,high=0,panes=0,extra=0;
        for(var t:CityTemplates.kind("tower")){
            var grid=new HouseGrid(t);
            var map=new HouseStairsChecks(grid,(x,z)->x>=0 && x<t.w && z>=0 && z<t.d);
            int seen=0;
            for(var p:map.floorCells())for(int dir=0;dir<4;dir++){
                RoomWindow w=new RoomWindow(p.x(),p.y(),p.z(),dir,1,true);
                int x=w.columnX(),z=w.columnZ(),y=w.y();
                if(!grid.at(x,y+1,z).contains("glass") || !grid.clear(x+w.dx(),y+1,z+w.dz()))continue;
                seen++;
                if(!grid.solid(x,y,z) || !grid.at(x,y+2,z).contains("glass") || !grid.clear(w.x(),y+2,w.z()))continue;
                panes++;
                if(y<8)continue;
                double tx=w.x()+.5+8*w.dx(),tz=w.z()+.5+8*w.dz();
                if(w.fraction(true,1.62,tx,y-7,tz)>0 && w.fraction(false,1.62,tx,y-7,tz)<0)high++;
            }
            if(seen>map.posts().size())extra++;
            count+=seen;
        }
        System.out.println("tower geometry: "+count+" openings, "+panes+" tall, "+high+" elevated, "+extra+" towers beyond post cap");
        assert high>0 && extra>0;
    }
    public static void main(String[] args){
        opening();choose();reservations();towers();
        System.out.println("PASS window directions, occlusion fallback, vertical limits, duty cycle, reassignment and cancellation");
    }
}
