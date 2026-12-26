"""N1000 navigation and front-lip regression. No game, network or save access."""
import subprocess
import tempfile
from pathlib import Path

SRC=Path(__file__).resolve().parents[2]/"src/main/java/com/yourname/radaraddon"
G=SRC/"ai/ground"
PROBE="""
package com.yourname.radaraddon.ai.ground.nav;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.campaign.front.FrontPass;

public class Giant100 implements GroundTerrain {
    final int mode;
    Giant100(int m){mode=m;}
    public int version(int x,int z){return 0;}
    public int cellClass(int x,int z){
        if(z==18 && x==9)return switch(mode){
            case 4->GroundCell.SOLID; case 5->GroundCell.LAVA; case 6->GroundCell.WATER;
            case 7->GroundCell.UNKNOWN; case 8->GroundCell.CRUSH; case 9->GroundCell.TREE;
            default->GroundCell.OPEN;
        };
        return GroundCell.OPEN;
    }
    public double waterDepth(int x,int z){return mode==8?2:4;}
    public double height(int x,int z){
        return 70+switch(mode){
            case 1->z>=10?2:0;
            case 2->z>=10?-2:0;
            case 3->z>=10?-7:0;
            case 10->z>=10?z-10:0;
            case 11->z>=10?Math.min(3,(z-10)/2):0;
            case 12->z>=10 && x>=6?-5:0;
            case 13->z>=8 && z<=14?-2:0;
            default->0;
        };
    }
    static int checks;
    static void check(boolean pass,String label){
        if(!pass)throw new AssertionError(label);
        checks++;
    }
    static GroundNavBudget budget=new GroundNavBudget();
    static GroundNavPilot create(int mode, GroundModel model, double x,double z){
        var map=new GroundNavMap(new Giant100(mode),new GroundNavRules(model));
        var p=new GroundNavPilot(0,model,map,new GroundReservations(2));
        for(int i=0;i<12;i++){
            budget.beginTick();
            map.setTick(budget.tick);
            map.ensureDerivedAround(.5,.5,1,budget);
        }
        p.goTo(x,z);
        return p;
    }
    static GroundNavState state=new GroundNavState();
    static GroundContact[] none=new GroundContact[0];
    static GroundDriveIntent step(GroundNavPilot p){
        budget.beginTick();
        return p.tick(state,none,0,budget);
    }
    static boolean through(GroundNavPilot p){return "giant-through".equals(step(p).why);}
    public static void main(String[] args){
        state.set(.5,.5,70,0,0,0);
        for(int m:new int[]{0,1,2,8,11,13}){
            var p=create(m,GroundModel.N1000,.5,90);
            check(through(p),"straight "+m+" "+p.intent.why);
            check(p.intent.speed==5 && p.intent.curvature==0 && p.reservations.active(0),"drive and reserve "+m);
            if(m==0)check(p.map.clear8At(.5,.5)>=p.rules.clearNeed8,"wide clearance");
        }
        for(int m:new int[]{3,4,5,6,7,9,10,12})
            check(!through(create(m,GroundModel.N1000,.5,90)),"unsafe "+m);
        check(!through(create(0,GroundModel.T72,.5,90)),"small vehicle unchanged");
        check(!through(create(0,GroundModel.N1000,80,.5)),"no broadside lurch");
        var p=create(0,GroundModel.N1000,.5,90);
        p.trip=new GroundRoadTrip(.5,90);
        p.roadBase=3;
        check(through(p) && p.intent.speed==3,"radio move and travel cap");
        p=create(0,GroundModel.N1000,.5,90);
        p.map.penalize(.5,9,3,45,budget.tick+200);
        check(!through(p),"previously stuck");
        p=create(0,GroundModel.N1000,.5,90);
        check(through(p),"enter");
        for(int i=0;i<64;i++)step(p);
        check(!"giant-through".equals(p.intent.why),"bounded no progress");
        p=create(0,GroundModel.N1000,.5,90);
        check(through(p),"enter before traffic");
        state.waitingForTraffic=true;
        for(int i=0;i<70;i++)check(through(p),"traffic not stuck");
        state.waitingForTraffic=false;
        check(through(p),"resume after queue");
        p.goTo(.5,1);
        step(p);
        check(p.arrived() && p.intent.mode==GroundDriveIntent.STOP,"stop");
        state.set(0,0,70,Math.PI/4,0,0);
        p=create(0,GroundModel.N1000,70,70);
        check(through(p),"diagonal");
        state.set(.5,.5,70,.25,0,0);
        p=create(1,GroundModel.N1000,.5,90);
        check(through(p) && p.intent.curvature<0,"turn rolling");
        int pivots=0;
        for(int t=1;t<=200;t++){
            state.set(.5,.5+t*.25,70,Math.max(0,.25-t*.01),5,0);
            if(step(p).mode==GroundDriveIntent.PIVOT)pivots++;
            check(p.intent.mode==GroundDriveIntent.DRIVE,"lost momentum "+t+" "+p.intent.why);
        }
        check(pivots==0,"pivot hunting");
        FrontPass.Floor slope=(k,m)->70+(m>4?2:0)+Math.floorDiv(k,8);
        check(FrontPass.clearGiant(0,0,60,12,slope),"uneven trench");
        check(FrontPass.clearGiant(0,60,0,12,slope),"reverse direction");
        check(!FrontPass.clear(0,0,60,12,slope),"ordinary rule");
        check(!FrontPass.clearGiant(0,0,60,12,(k,m)->m==9?FrontPass.UNKNOWN:70),"unknown");
        check(!FrontPass.clearGiant(0,0,60,12,(k,m)->m>=10?74:70),"cliff");
        check(!FrontPass.clearGiant(0,0,60,12,(k,m)->m+70),"staircase");
        System.out.println("Giant checks "+checks+" rolling leg 50 m pivots "+pivots);
    }
}
"""
if __name__=="__main__":
    with tempfile.TemporaryDirectory() as tmp:
        test=Path(tmp)/"Giant100.java"
        test.write_text(PROBE,encoding="utf8")
        files=[G/"GroundModel.java",*sorted((G/"nav").glob("*.java")),SRC/"campaign/front/FrontPass.java"]
        subprocess.run(["javac","-J-Xmx96m","-J-XX:+UseSerialGC","-J-XX:ActiveProcessorCount=2","-J-XX:TieredStopAtLevel=1","-proc:none","-encoding","UTF-8","-d",tmp,*files,test],check=True)
        subprocess.run(["java","-Xmx48m","-XX:+UseSerialGC","-XX:ActiveProcessorCount=2","-cp",tmp,"com.yourname.radaraddon.ai.ground.nav.Giant100"],check=True)
