import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;

public final class RadioMovesChecks {
    static int count;
    static void test(boolean v){if(!v)throw new AssertionError("case "+(count+1));count++;}
    public static void main(String[] args){
        for(int n=1;n<=8;n++)for(int members=n;members<=5*n;members++){
            for(String action:List.of("split","merge","balance")){
                int[] slots=SquadLayout.sizes(action,n,members,5);
                boolean possible=action.equals("split")?n==1 && members>=2:n>1 && (action.equals("balance") || members<=5);
                test(possible==(slots.length!=0));
                if(!possible)continue;
                Set<Integer> seen=new HashSet<>();
                for(int i=0;i<slots.length;i++){
                    test(slots[i]>=1 && slots[i]<=5);
                    for(int j=0;j<slots[i];j++)test(seen.add(i+j*slots.length) && i+j*slots.length<members);
                }
                test(seen.size()==members);
            }
        }
        for(int angle=0;angle<360;angle+=5){
            int dx=(int)Math.round(22*Math.cos(Math.toRadians(angle))),dz=(int)Math.round(22*Math.sin(Math.toRadians(angle)));
            var line=RadioMoves.line(-30,9,dx,dz,List.of(5,3,4));
            test(line.size()==3);
            for(int k=0;k<3;k++){
                var g=line.get(k);
                test(g.line() && g.stepX()*dx+g.stepZ()*dz>0);
                test(!RadioMoves.pending(g,2,5,g.x()+.5,g.z()+.5));
                test(RadioMoves.pending(g,0,5,g.x()+.5,g.z()+.5));
            }
        }
        var goals=RadioMoves.line(10,12,16,0,List.of(5,4));
        test(goals.get(0).slotX(0,5)==10.5 && goals.get(1).slotX(3,4)==26.5);
        test(RadioMoves.line(0,0,0,0,List.of(1)).isEmpty());
        test(RadioMoves.line(0,0,Integer.MIN_VALUE,1,List.of(5)).isEmpty());
        var start=new RegionGoal(0,0,-1,-1);
        var t=new RegionTask(UUID.randomUUID(),UUID.randomUUID(),"a",start,0);
        t.direct("F1",start,0,false,t.id);t.direct("F2",start,0,false,t.id);
        var route=t.route("F1");
        t.direct("F1",goals.get(0),1,true,t.id);
        t.direct("F1",goals.get(1),2,true,t.id);
        String id=route.id.toString();long version=route.version;
        test(RadioMoves.matches(route,id,version));
        test(!RadioMoves.matches(t.route("F2"),id,version));
        test(RadioMoves.edit(route,"earlier",2,0,0));
        test(!RadioMoves.matches(route,id,version));
        test(route.queue.peekFirst().equals(goals.get(1)) && route.modes.peekFirst()==2);
        test(RadioMoves.edit(route,"place",1,-50,8) && route.queue.peekFirst().line());
        test(!RadioMoves.edit(route,"omit",3,0,0));
        test(RadioMoves.pending(start,0,2,35,0));
        test(!route.complete(!RadioMoves.pending(start,0,2,35,0),false,()->null));
        test(route.complete(true,false,()->null) && route.goal.x()==-50 && route.order==2);
        test(RadioMoves.edit(route,"omit",0,0,0) && route.queue.isEmpty() && route.order==1);
        test(t.route("F2").goal.equals(start) && t.route("F2").queue.isEmpty());
        SoldierGround floor=new SoldierGround(){
            public boolean solid(int x,int y,int z){return false;}
            public boolean loaded(int x,int z){return x<15;}
            public boolean standable(int x,int y,int z){
                if(!loaded(x,z))throw new AssertionError("unloaded access");
                return y==0 && (x!=3 || z==4);
            }
        };
        int[] path=WalkPreview.find(floor,0,0,0,10,0,420);
        test(path.length==38);
        for(int i=0;i<path.length;i+=2)test(floor.standable(path[i],0,path[i+1]));
        test(WalkPreview.find(floor,0,0,0,16,0,420).length==0);
        test(WalkPreview.find(floor,0,0,0,10,0,3).length==0);
        var roads=new GroundRoadGraph();
        roads.addVertex(0,0);roads.addVertex(500,0);
        roads.addEdge(0,1,new double[]{0,0,10,15,200,15,500,0});
        var march=new MarchPath(roads,0,0,new RegionGoal(500,0,-1,-1),1);
        int[] before=march.preview();test(before.length>3);
        march.leg(6,0,2);test(Arrays.equals(before,march.preview()));
        System.out.println("PASS "+count+" checks for layouts, slots, pending, queue isolation, stale edits, roads and blocked cells");
    }
}
