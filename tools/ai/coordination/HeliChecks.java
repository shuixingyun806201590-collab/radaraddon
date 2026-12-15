import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.ai.coordination.*;
import java.util.*;

public class HeliChecks {
    static int checks;
    static void check(boolean pass,String why){checks++;if(!pass)throw new AssertionError(why);}
    static HeliOrder order(long id,double x,double z,double pad){
        return new HeliOrder(id,new TacV(x,0,z),"集结",0,1,0,pad,32,10000);
    }
    static void simulate(String name,HeliTerrain ground,double distance,boolean heavy,boolean amend){
        HeliBody b=new HeliBody(new TacV(0,80,0),TacV.ZERO,0,0);
        HeliFlight flight=new HeliFlight();
        HeliOrder order=order(1,0,distance,heavy?3:Double.NaN);
        int settled=-1;double min=999;
        for(int tick=0;tick<4000;tick++){
            if(amend && tick==300)order=order(2,180,-250,Double.NaN);
            HeliPicture p=new HeliPicture();p.pos=b.pos;p.vel=b.vel;p.yaw=b.yaw;p.t=tick*.05;
            p.agl=b.pos.y-ground.height(b.pos.x,b.pos.z);
            HeliCommand c=new HeliCommand(HeliMode.PATROL,TacV.ZERO,0,"");
            flight.update(order,p,ground,tick,heavy,true,TacV.ZERO,c);
            b.step(c.vel,c.yaw,c.pitch,heavy);
            check(b.pos.finite() && b.vel.finite() && flight.route.expanded<=108,name+" invalid");
            min=Math.min(min,p.agl);
            check(p.agl>1,name+" collision "+b.pos);
            if(flight.arrived && settled<0)settled=tick;
            if(settled>=0 && tick-settled>120)break;
        }
        System.out.println(name+" arrival="+settled*.05+" remaining="+flight.remaining+" minAGL="+min+" "+flight.phase+" "+b.pos);
        check(settled>0 && flight.remaining<2,name);
        if(heavy)check(Math.abs(b.pos.y-3)<.5,"touchdown");
    }
    static void radio(){
        UUID owner=new UUID(1,2);
        RegionTask t=new RegionTask(new UUID(1,3),owner,"A",new RegionGoal(2000,0,-1,-1),RegionTask.GATHER);
        List<Participant> group=new ArrayList<>();
        Map<String,Participant> units=new HashMap<>();
        for(String key:List.of("R1","R2")){
            Participant p=new Participant(key,owner,-1,Participant.HELI,5,0,1,true,true);
            group.add(p);units.put(key,p);t.flightState.put(key,"集结");
        }
        TeamPlanner.form(t,group,Set.of(),0);
        for(int i=0;i<=1600;i+=5){
            check(!TeamPlanner.update(t,units,i,i>700,true),"premature arrival");
            check(t.active.size()==2 && !t.active.get("R1").waiting(),"radio lease lost");
        }
        t.settled.add("R1");check(!TeamPlanner.update(t,units,1610,true),"wing still moving");
        t.settled.add("R2");check(TeamPlanner.update(t,units,1620,true),"formation should settle");
        t.move(new RegionGoal(0,2000,-1,-1),RegionTask.GATHER);
        check(t.settled.isEmpty() && t.flightState.isEmpty(),"old task state");
    }
    static void boundary(){
        HeliFlight nav=new HeliFlight();
        HeliBody b=new HeliBody(new TacV(0,3,0),TacV.ZERO,0,0);
        HeliOrder o=order(2,0,600,3);
        for(int tick=0;tick<2200;tick++){
            boolean live=tick>=400;
            HeliPicture p=new HeliPicture();p.pos=b.pos;p.vel=b.vel;p.agl=p.pos.y;p.t=tick*.05;
            HeliCommand c=new HeliCommand(HeliMode.PATROL,TacV.ZERO,0,"");
            nav.update(o,p,(x,z)->live || z<110?0:Double.NaN,tick,true,true,TacV.ZERO,c);
            b.step(c.vel,c.yaw,c.pitch,true);
            if(!live)check(b.pos.z<110,"entered unloaded terrain");
        }
        check(nav.arrived && Math.abs(b.pos.y-3)<.2,"reload and unload at destination "+b.pos);
    }
    static void approachStall(){
        HeliFlight nav=new HeliFlight();
        HeliBody b=new HeliBody(new TacV(0,21,0),TacV.ZERO,0,0);
        HeliOrder o=order(33,0,16,3);
        for(int tick=0;tick<1200 && !nav.arrived;tick++){
            HeliPicture p=new HeliPicture();p.pos=b.pos;p.vel=b.vel;p.agl=p.pos.y;p.t=tick*.05;
            HeliCommand c=new HeliCommand(HeliMode.PATROL,TacV.ZERO,0,"");
            // Traffic holds the final approach outside the 10m descent gate until we climb clear.
            TacV traffic=p.pos.y<31 && p.pos.z<6?new TacV(0,0,-8):TacV.ZERO;
            nav.update(o,p,(x,z)->0,tick,true,true,traffic,c);
            b.step(c.vel,c.yaw,c.pitch,true);
        }
        check(nav.arrived && nav.recoveries>0,"stalled outside pad: "+b.pos);
    }
    public static void main(String[] args){
        radio();boundary();approachStall();
        for(int d:new int[]{500,1000,2000})simulate("flat"+d,(x,z)->0,d,false,false);
        simulate("reroute",(x,z)->0,1000,false,true);
        simulate("pad",(x,z)->0,500,true,false);
        simulate("tower",(x,z)->Math.abs(x)<14 && z>=180 && z<201?143:0,500,false,false);
        simulate("ridge",(x,z)->z>=175 && z<=260?95:0,500,false,false);
        for(int n=2;n<=8;n++)for(boolean column:new boolean[]{true,false}){
            List<TacV> prior=new ArrayList<>();
            for(int i=0;i<n;i++){
                TacV p=new HeliOrder(1,TacV.ZERO,"",i,n,1,0./0.,32,0).destination(column);
                for(TacV v:prior)check(p.sub(v).len()>55,"spacing");
                prior.add(p);
            }
        }
        check(HeliFlight.yieldTo(1,2,TacV.ZERO,TacV.ZERO,20).dot(HeliFlight.yieldTo(2,1,TacV.ZERO,TacV.ZERO,20))<0,"opposite split");
        HeliRoute r=new HeliRoute();
        r.next((x,z)->z>20?Double.NaN:0,new TacV(0,75,0),new TacV(0,75,500),5,0,false);
        check(r.unknown,"unknown");
        HeliFlight[] flock=new HeliFlight[24];
        Arrays.setAll(flock,i->new HeliFlight());
        long[] timings=new long[800];
        for(int i=0;i<1000;i++){
            long begin=System.nanoTime();
            for(int j=0;j<flock.length;j++){
                HeliPicture p=new HeliPicture();p.pos=new TacV(j*10,80,i);p.agl=80;
                HeliCommand c=new HeliCommand(HeliMode.PATROL,TacV.ZERO,0,"");
                flock[j].update(order(j,j*10,5000,Double.NaN),p,(x,z)->0,i,false,true,TacV.ZERO,c);
                check(c.vel.finite(),"nonfinite");
            }
            if(i>=200)timings[i-200]=System.nanoTime()-begin;
        }
        Arrays.sort(timings);
        System.out.printf("24 flight planners (flat terrain), ms p50 %.3f p99 %.3f%n",timings[400]/1e6,timings[792]/1e6);
        System.out.println("PASS "+checks);
    }
}
