import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.vehicle.wheel.*;
import java.util.*;

public final class ZoneChecks {
    private static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+checks);checks++;}
    public static void main(String[] args)throws Exception{
        var march=new FrontApproach(3);
        check(march.distance(0,12,false)==250);
        check(march.distance(0,512,false)==150);
        check(march.distance(1,512,true)==250);
        check(march.distance(1,912,true)==150);
        check(march.distance(0,5000,false)==28 && march.distance(1,5000,true)==32);
        march.reset(0);
        check(march.distance(0,5001,false)==250);
        var roster=new FrontRoster();
        check(roster.sortie(18,18,true,0,-1,0)>0 && roster.sortie(18,18,true,0,1,0)==0);
        check(roster.sortie(18,18,true,1200,1,0)>0 && roster.sortie(18,18,false,1200,1,0)==0);
        for(int i=-537;i<600;i++){
            var e=new FrontEdge(0,1,i,-10,i+1250,-10,1,234L);
            var w=FrontSector.window(e);
            check(w.from()>=e.lo() && w.to()<=e.hi() && w.to()-w.from()==384);
            var a=FrontSector.at(e,w.from());var b=FrontSector.at(e,w.to()-1);
            check(a.to()==b.from() && b.to()-b.from()==192 && a.to()-a.from()==192);
            var diagonal=FrontSector.window(new FrontEdge(1,2,i,0,i+1200,1200,1,0));
            check(diagonal.to()-diagonal.from()==256);
        }
        long active=SiegeHeliClock.observe(0,true,4);
        long end=SiegeHeliClock.observe(active,false,800);
        check(active==-1 && end==6800 && SiegeHeliClock.observe(end,false,6799)==end);
        check(SiegeHeliClock.observe(end,false,6800)==0 && SiegeHeliClock.observe(0,false,1)==0);
        var grid=new HashSet<Long>();
        for(int x=-12;x<=12;x++)for(int z=-8;z<=8;z++)
            grid.add(com.yourname.radaraddon.campaign.city.CityPlan.cell(x,z));
        var sectors=SiegeSectors.cut(List.of(new SiegeZone(0,"A",-6,0,1),new SiegeZone(0,"B",6,0,1)),grid);
        var town=new SiegeTankTown(0,sectors);
        var pad=new SiegeRoadPad(5,5,4,2,2);
        check(pad.defended(town,-1,0) && !pad.defended(town,-11,0));
        town.holder[1]=SiegeCapture.FOE+1;
        check(pad.defended(town,-6,0) && !pad.defended(town,-1,0) && !pad.defended(town,6,0));
        var input=new SiegeDirectorInput();
        input.airborne=true;input.playersFlying=true;input.helicopterOnCooldown=true;
        var buy=SiegeDirector.class.getDeclaredMethod("buy",SiegeDirectorInput.class,boolean.class);
        buy.setAccessible(true);
        Random r=new Random(72);
        for(int i=0;i<1000;i++){
            var director=new SiegeDirector(i);
            director.budget=i%80;
            double old=director.budget;
            var action=(SiegeOrder)buy.invoke(director,input,i%2==0);
            check(action==null ? old==director.budget : action.kind==SiegeDirector.JET);
            int[] h=new int[6];
            double[] sx={0,50,100,150,200,250},sz=new double[6],px={r.nextInt(260)},pz={0};
            boolean legal=false;
            for(int k=0;k<h.length;k++){
                h[k]=r.nextBoolean()?SiegeCapture.FOE:SiegeCapture.FOE+1;
                if(h[k]==SiegeCapture.FOE && Math.abs(sx[k]-px[0])>=75)legal=true;
            }
            int choice=SiegeTankPlan.spawnSector(i%6,h,null,sx,sz,px,pz,1,75);
            check(!legal ? choice==-1 : choice>=0 && h[choice]==SiegeCapture.FOE && Math.abs(sx[choice]-px[0])>=75);
        }
        check(CombatPerfProbe.CSV.split(",").length==CombatPerfProbe.WIDTH);
        CombatPerfProbe.enable(true);
        long[] row=new long[CombatPerfProbe.WIDTH];
        for(long id:new long[]{0,11,11,15})CombatPerfProbe.trackHull(id);
        CombatPerfProbe.drain(row,0);check(row[CombatPerfProbe.TRACK_HULLS]==2);
        CombatPerfProbe.drain(row,0);check(row[CombatPerfProbe.TRACK_HULLS]==0);
        var scratch=TrackBones.scratch();
        double[] pos=scratch.posX;
        for(int i=0;i<5000;i++){
            var kind=i%2==0?WheelKind.TRACK_LIGHT:WheelKind.TRACK_HEAVY;
            boolean right=r.nextBoolean(),dead=r.nextBoolean(),gone=r.nextBoolean();
            var pose=TrackPose.of(kind,r.nextDouble()*.3,r.nextDouble()*100,right,i%3==1,i%3==2);
            var a=TrackBones.of(kind,pose,right,false,null,dead,Double.NaN,dead,gone,.3,false,null,false,false,false,null,false,0,null,null);
            var b=scratch.update(kind,pose,right,false,null,dead,Double.NaN,dead,gone,.3,false,null,false,false,false,null,false,0,null,null);
            check(pos==b.posX && a.stub==b.stub && Arrays.equals(a.hidden,b.hidden)
                && Arrays.equals(a.posX,b.posX) && Arrays.equals(a.posY,b.posY) && Arrays.equals(a.posZ,b.posZ)
                && Arrays.equals(a.rotX,b.rotX) && Arrays.equals(a.rotY,b.rotY) && Arrays.equals(a.rotZ,b.rotZ)
                && Arrays.equals(a.scaleZ,b.scaleZ));
        }
        System.out.println("ZoneChecks PASS "+checks);
    }
}
