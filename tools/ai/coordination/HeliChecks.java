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
    public static void main(String[] args){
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
        System.out.println("PASS "+checks);
    }
}
