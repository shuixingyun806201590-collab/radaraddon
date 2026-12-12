import com.yourname.radaraddon.campaign.road.*;
import java.util.*;

public class RoadFirstCheck {
    static final List<RoadVertex> vertices = List.of(
        new RoadVertex(1, 0, 0, 0), new RoadVertex(2, 950, 650, 0),
        new RoadVertex(3, 5700, 2200, 0), new RoadVertex(4, 3400, 5100, 0),
        new RoadVertex(5, 8600, 6700, 0));
    static class Ground implements RoadTerrain {
        int probes;
        int type;
        Ground(int t) { type=t; }
        public int floor(int x,int z) {
            probes++;
            return 86 + (int)(type*(6*Math.sin(x*.021)+10*Math.sin(z*.013)+7*Math.cos((x+z)*.015)));
        }
        public int surface(int x,int z) { return floor(x,z); }
        public int[] column(int x,int z) { int y=floor(x,z); return new int[]{y,y}; }
        public boolean blocked(int x,int z) { return x< -1500||z< -1500||x>10000||z>8000; }
    }
    public static void main(String[] args) throws Exception {
        for (int type=0;type<3;type++) {
            Ground terrain=new Ground(type);
            RoadParams params=new RoadParams();
            if (args.length>0) params.continental();
            RoadPlanner plan=new RoadPlanner(vertices,null,terrain,params);
            plan.requestFirstRoad();
            if (args.length>0) plan.shortBatches();
            while(!plan.done() && plan.firstRoad()==null) plan.step(100000L);
            RoadGraph early=plan.firstRoad();
            assert early!=null && !plan.done();
            assert early.signature!=RoadGraph.signature(vertices);
            int first=terrain.probes;
            RoadEdge road=early.edges.stream().filter(e->e.state==RoadEdge.PLANNED && e.length>=256).findFirst().orElseThrow();
            RoadGraph saved=RoadSerial.fromBytes(RoadSerial.toBytes(early));
            assert saved.signature==early.signature;
            road.done=new long[]{1L};
            while(!plan.step(1000000L)) {}
            RoadGraph result=plan.result();
            RoadEdge finalEdge=result.edge(road.id);
            assert finalEdge!=road && finalEdge.px!=road.px && finalEdge.done.length==0;
            assert RoadVerifier.sameRoute(road,finalEdge);
            assert result.signature==RoadGraph.signature(vertices);
            int total=terrain.probes;
            RoadPlanner resume=new RoadPlanner(vertices,saved,terrain,params);
            while(!resume.step(1000000L)) {}
            assert resume.result().signature==result.signature;
            assert RoadVerifier.sameRoute(road,resume.result().edge(road.id));
            System.out.println("terrain="+type+" first="+first+" total="+total+" usable="+result.usableEdges()+" length="+(int)result.edges.stream().mapToDouble(e->e.length).sum());
        }
    }
}
