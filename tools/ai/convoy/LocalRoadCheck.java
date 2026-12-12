import com.yourname.radaraddon.campaign.road.*;
import java.util.*;
public class LocalRoadCheck implements RoadGroundProbe {
 boolean protect;
 public int floor(int x,int z){return 64;}
 public int classify(int x,int y,int z){return protect && x==488 && z==0 ? KEEP : y<64?NATURAL:AIR;}
 public int minY(){return -64;}
 public int maxY(){return 320;}
 public static void main(String[] args){
  RoadParams p=new RoadParams();RoadGraph g=new RoadGraph();RoadEdge e=new RoadEdge();
  e.id=6;e.px=new int[]{0,1024};e.pz=new int[2];e.py=new int[]{64,64};e.kind=new byte[2];g.edges.add(e);
  RoadLine line=RoadCenterline.build(e,p);LocalRoadCheck ground=new LocalRoadCheck();
  RoadGroundProbe probe=RoadGroundProbe.forEdge(ground,g,6,p);
  Set<Integer> pavement=new HashSet<>();
  int[] n={0};
  for(int i=27;i<=44;i++){
   boolean ok=RoadSection.ops(line,i,p,probe,5862,(x,y,z,k,a)->{n[0]++;if(z==0 && RoadKind.pavement(k))pavement.add(x);});
   if(!ok)throw new AssertionError(i);
  }
  for(int x=440;x<=572;x++)if(!pavement.contains(x))throw new AssertionError(x);
  ground.protect=true;
  if(RoadSection.ops(line,30,p,probe,5862,(x,y,z,k,a)->{throw new AssertionError("partial write");}))throw new AssertionError("protected column accepted");
  System.out.println("PASS e6 synthetic flat road 27-44, continuous center 440-572, ops="+n[0]+", protected column 488 rejected atomically");
 }
}
