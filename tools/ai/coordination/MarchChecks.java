import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import java.util.*;

public class MarchChecks {
    static int checks;
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);checks++;}
    static RegionGoal goal(int x,int z){return new RegionGoal(x,z,-1,-1);}
    static void travel(GroundRoadGraph g,double x,double z,RegionGoal target,boolean road,boolean bend){
        MarchPath p=new MarchPath(g,x,z,target,0);
        check(p.road==road,"route selection");
        boolean fast=false,curve=false;
        for(int tick=0;tick<20000 && target.distance(x,z)>2;tick+=5){
            RegionGoal leg=p.leg(x,z,tick);
            double dx=leg.x()+.5-x,dz=leg.z()+.5-z,d=Math.hypot(dx,dz);
            check(d<=29 && d>.01 && !p.stalled(tick),"bad step "+x+","+z+" to "+leg);
            x+=dx*Math.min(1,2/d);z+=dz*Math.min(1,2/d);
            curve|=z>90;fast|=p.onRoad(x,z);
        }
        check(target.distance(x,z)<=2,"arrival");
        check(fast==road && curve==bend,"road speed and corner");
    }
    public static void main(String[] args){
        GroundRoadGraph g=new GroundRoadGraph();
        g.addVertex(-1500,0);g.addVertex(0,0);g.addVertex(800,0);
        g.addEdge(0,1,new double[]{-1500,0,0,0});
        g.addEdge(1,2,new double[]{0,0,0,120,175,120,390,120,800,0});
        travel(g,-1380,15,goal(-245,7),true,false);
        travel(g,-223,5,goal(-1254,8),true,false);
        travel(g,-800,-25,goal(815,5),true,true);
        travel(g,800,0,goal(-875,0),true,true);
        travel(g,0,0,goal(30,0),false,false);
        travel(null,-550,0,goal(780,0),false,false);
        check(g.vertices.size()==3 && g.edgeEnds.size()==2 && g.edgeEnds.get(0)[1]==1,"immutable source");
        MarchPath p=new MarchPath(g,-800,0,goal(800,0),0);
        p.leg(-800,0,0);check(p.stalled(401),"stuck");p.reset(402);check(!p.stalled(402),"recovery");
        check(!MarchPath.pickup(320,0) && MarchPath.pickup(321,239) && !MarchPath.pickup(800,240),"boarding bounds");
        check(!MarchPath.drop(200.1) && MarchPath.drop(200) && MarchPath.drop(0),"drop boundary");
        check(MarchPath.capacity(6,4)==4 && MarchPath.capacity(6,0)==0 && MarchPath.capacity(1,6)==1,"overflow");
        GroundRoadGraph dense=new GroundRoadGraph();
        dense.addVertex(0,0);dense.addVertex(1000,0);
        double[] cells=new double[202];
        for(int i=0;i<=100;i++)cells[2*i]=i*10;
        dense.addEdge(0,1,cells);
        travel(dense,0,0,goal(1000,0),true,false);
        check(DeckMotion.cross(.45f)==0 && DeckMotion.lift(.60f)==1 && DeckMotion.sit(.75f)==0,"clear ledge");
        float[] f=new float[72];int[] limbs={2,3,4,5,6,7};
        for(int i=0;i<=MarchPath.CLIMB;i++){
            DeckMotion.pose(f,0,1,limbs,i/(float)MarchPath.CLIMB);
            check(f[1]<=0 && f[1]>=-.70f && f[39]<=0 && f[48]<=0,"joint range");
        }
        check(f[1]<-.6 && f[21]>=90 && f[39]<-85,"seated");
        DeckMotion.pose(f,0,1,limbs,0);check(f[1]==0 && f[21]==0 && f[39]==0,"standing");
        System.out.println("MarchChecks "+checks+" passed");
    }
}
