import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;

public final class RadioFastChecks {
    private static int checks;
    private static void test(boolean pass){if(!pass)throw new AssertionError("case "+(checks+1));checks++;}
    public static void main(String[] args){
        int[] left=HouseLot.encode(-8,0,new int[]{-12,-5,-5,0},null);
        int[] right=HouseLot.encode(-3,0,new int[]{-4,-5,4,0},(x,z)->x-z<4 && (x!=0 || z!=-2));
        for(int x=-14;x<=6;x++)for(int z=-8;z<=2;z++){
            test(HouseLot.contains(left,x,z)==(x>=-12 && x<=-5 && z>=-5 && z<=0));
            test(HouseLot.contains(right,x,z)==(x>=-4 && x<=4 && z>=-5 && z<=0 && x-z<4 && (x!=0 || z!=-2)));
        }
        SoldierGround grid=new SoldierGround(){
            public boolean solid(int x,int y,int z){return false;}
            public boolean standable(int x,int y,int z){return y==65 && x!=-10 && z!=-4;}
            public boolean open(int x,int y,int z){return x==-6;}
        };
        var room=HouseRooms.find(grid,-8,64,0,(x,z)->HouseLot.contains(left,x,z));
        test(!room.isEmpty());
        for(var pos:room)test(pos[1]==65 && pos[0]>-10 && pos[0]<-6 && pos[2]>-4 && (pos[0]!=-8 || pos[2]!=0));
        test(HouseRooms.find(grid,-10,65,0,(x,z)->true).isEmpty());
        UUID batch=UUID.randomUUID();
        RegionGoal target=new RegionGoal(85,0,-1,-1).rapid(batch);
        test(MarchPath.pickup(target,85,0) && !MarchPath.pickup(85,0) && !MarchPath.pickup(target,85,240));
        test(MarchPath.dropRange(target,85)==17 && MarchPath.dropRange(target,500)==200);
        GroundRoadGraph g=new GroundRoadGraph();
        g.addEdge(g.addVertex(-30,0),g.addVertex(5,0),null);
        g.addEdge(g.addVertex(-100,6),g.addVertex(180,6),null);
        MarchPath quick=new MarchPath(g,0,0,target,0);
        test(quick.road && quick.preview()[1]==6 && quick.preview()[2]==85);
        test(!new MarchPath(g,0,0,new RegionGoal(85,0,-1,-1),0).road);
        test(g.edgeEnds.size()==2 && g.vertices.size()==4);
        test(!new MarchPath(g,0,-40,new RegionGoal(50,-40,-1,-1).rapid(batch),0).road);
        test(new MarchPath(g,170,1,new RegionGoal(-55,0,-1,-1).rapid(batch),0).road);
        int[] before=quick.preview();quick.driveLeg(28,6,4);test(quick.preview().length<before.length);
        RegionGoal house=new RegionGoal(-8,0,-1,-1).enter();
        RegionTask parent=new RegionTask(UUID.randomUUID(),UUID.randomUUID(),"team",target,0);
        for(String key:List.of("F1","T2")){
            parent.direct(key,house,0,false,UUID.randomUUID());
            parent.direct(key,target,0,true,batch);
            RegionTask child=parent.route(key);
            test(child.goal.building() && !child.goal.shift(1,1).building());
            test(child.complete(true,false,()->null) && child.cohort.equals(batch) && child.goal.fast());
        }
        System.out.println("PASS "+checks+" individual outlines, doors, short trips, alternate roads and queued cohorts");
    }
}
