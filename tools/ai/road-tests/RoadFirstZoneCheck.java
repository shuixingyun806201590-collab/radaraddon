import com.yourname.radaraddon.campaign.road.*;

public class RoadFirstZoneCheck {
    public static void main(String[] args) {
        RoadParams p = new RoadParams();
        if (args.length != 0) p.continental();
        long sum=0, firstTotal=0;
        int missed=0, disconnected=0;
        for (int seed=1;seed<=3;seed++) for(int i=0;i<4;i++){
            RoadZoneScene z = new RoadZoneScene("z"+i+"s"+seed,1000+seed,i,1.0).nodes(3+seed%3,2200);
            RoadPlanner planner = new RoadPlanner(z.vertices,null,z,p);
            planner.requestFirstRoad();
            if (args.length>0) planner.shortBatches();
            while(!planner.done() && planner.firstRoad()==null) planner.step(100000L);
            long first=z.columns;
            while(!planner.step(50000000L)) {}
            RoadMetrics m=RoadMetrics.of(planner.result(),p);
            assert m.maxGrade<=p.maxGrade+1e-9 && m.maxBridgeSpan<=p.builtSpan();
            sum+=z.columns;firstTotal+=first;missed+=m.unroutable;
            if (m.components>1) disconnected++;
            System.out.println(z.name+" "+first+" "+z.columns+" "+m.unroutable+" "+m.components);
        }
        System.out.println("first="+firstTotal/12+" full="+sum/12+" unroutable="+missed+" disconnected="+disconnected);
    }
}
