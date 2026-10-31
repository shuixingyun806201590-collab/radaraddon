#!/usr/bin/env python3
"""Export an occupied battery fixture through real RoadPlanner/RoadCenterline; standard library and JDK17.
The same production seed/offsets as export_campaign_node_demo.py are captured before roads, as in a late-road save.
"""
import argparse
import pathlib
import subprocess
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = r'''
import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.campaign.CampaignBatteryLayout;
import com.yourname.radaraddon.campaign.CampaignVillageLayout;
import java.nio.file.*;
import java.util.*;
public final class ExportNodeRoads {
 static final long SEED=CampaignVillageLayout.seed(12L,0,0,0);
 static final String[] ROLES={"RADAR","PAC2","PAC3","COMMAND","SUPPLY","CIWS"};
 static final List<RoadVertex> VS=List.of(new RoadVertex(0,0,0,0),new RoadVertex(1,80,-440,0),new RoadVertex(2,380,280,0),new RoadVertex(3,-430,120,0));
 static int[][] roots(){int[][] r=new int[ROLES.length][];for(int i=0;i<r.length;i++)r[i]=CampaignBatteryLayout.offset(SEED,ROLES[i],0);return r;}
 static int surface(int x,int z,boolean gentle){return 65+(gentle?Math.floorDiv(x+z,28):0);}
 static String scene(RoadParams p,boolean gentle){
  int[][] roots=roots();
  RoadTerrain terrain=new RoadTerrain(){
   public int floor(int x,int z){return ExportNodeRoads.surface(x,z,gentle);}
   public int surface(int x,int z){return floor(x,z);}
   public boolean blocked(int x,int z){return Math.abs(x)>700||Math.abs(z)>700;}
   public double[][] nodeObstacles(){double[][] d=new double[roots.length][];for(int i=0;i<d.length;i++)d[i]=new double[]{roots[i][0],roots[i][1],26};return d;}
  };
  RoadPlanner planner=new RoadPlanner(VS,null,terrain,p);while(!planner.step(1_000_000L)){}
  RoadGraph graph=planner.result();
  RoadGroundProbe ground=new RoadGroundProbe(){
   public int floor(int x,int z){return terrain.floor(x,z);}
   public int classify(int x,int y,int z){
    for(int i=0;i<roots.length;i++){int r=(i==3||i==4)?3:14;int h=terrain.floor(roots[i][0],roots[i][1]);
     if(Math.abs(x-roots[i][0])<=r&&Math.abs(z-roots[i][1])<=r&&y>=h-2&&y<h+10)return KEEP;}
    return y<floor(x,z)?NATURAL:AIR;
   }
   public int minY(){return 0;}public int maxY(){return 319;}
  };
  int blocked=0;int[] keepHits={0};double minRoot=Double.MAX_VALUE;
  StringBuilder out=new StringBuilder("{\"name\":\"").append(gentle?"gentle":"flat").append("\",\"surface\":\"")
    .append(gentle?"65+floor((x+z)/28)":"65").append("\",\"edges\":[");
  boolean first=true;
  for(RoadEdge e:graph.edges){if(!e.usable())continue;if(!first)out.append(',');first=false;
   out.append("{\"id\":").append(e.id).append(",\"a\":").append(e.a).append(",\"b\":").append(e.b).append(",\"connector\":").append(e.a==e.b).append(",\"points\":[");
   RoadLine line=RoadCenterline.build(e,p);
   for(int i=0;i<line.n;i++){if(i>0)out.append(',');out.append('[').append(line.x[i]).append(',').append(line.y[i]).append(',').append(line.z[i]).append(',').append(line.kind[i]).append(']');
    if(RoadKind.built(line.kind[i]))for(int[] root:roots)minRoot=Math.min(minRoot,Math.hypot(line.x[i]-root[0],line.z[i]-root[1]));}
   for(int sec=0;sec<line.sections(RoadSection.SECTION);sec++)
    if(!RoadSection.ops(line,sec,p,ground,1,(x,y,z,k,lateral)->{if(ground.classify(x,y,z)==RoadGroundProbe.KEEP)keepHits[0]++;}))blocked++;
   out.append("]}");
  }
  if(blocked!=0||keepHits[0]!=0)throw new IllegalStateException("Actual road construction conflicts with the occupied fixture: blocked="+blocked+" keepHits="+keepHits[0]);
  return out.append("],\"validation\":{\"blocked_sections\":").append(blocked).append(",\"keep_hits\":").append(keepHits[0]).append(",\"min_root_to_road\":").append(minRoot).append("}}").toString();
 }
 public static void main(String[] args)throws Exception{
  RoadParams p=new RoadParams();StringBuilder out=new StringBuilder("{\"schema\":1,\"planner_version\":").append(RoadGraph.PLAN_VERSION)
   .append(",\"fixture\":\"Occupied PAC battery before road planning; synthetic flat/gentle terrain, not an in-game save\",\"node\":[0,0],\"seed\":\"").append(SEED)
   .append("\",\"half_width\":").append(p.halfWidth).append(",\"shoulders\":").append(p.shoulders()).append(",\"vertices\":[");
  boolean first=true;for(RoadVertex v:VS){if(!first)out.append(',');first=false;out.append('[').append(v.id).append(',').append(v.x).append(',').append(v.z).append(']');}
  out.append("],\"weaponRoots\":[");int[][] roots=roots();for(int i=0;i<roots.length;i++){if(i>0)out.append(',');out.append("{\"role\":\"").append(ROLES[i]).append("\",\"x\":").append(roots[i][0]).append(",\"z\":").append(roots[i][1]).append(",\"clearance\":26}");}
  out.append("],\"scenarios\":[").append(scene(p,false)).append(',').append(scene(p,true)).append("]}\n");Files.writeString(Path.of(args[0]),out.toString());
 }
}
'''

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=pathlib.Path, default=ROOT / 'art/campaign_nodes/preview/roads.json')
    args = parser.parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    source = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
    with tempfile.TemporaryDirectory(prefix='campaign-node-roads-') as tmp:
        driver = pathlib.Path(tmp) / 'ExportNodeRoads.java'
        driver.write_text(JAVA)
        sources = sorted((source / 'road').glob('*.java'))
        sources += [source / 'CampaignBatteryLayout.java', source / 'CampaignVillageLayout.java', driver]
        subprocess.run(['javac', '-encoding', 'UTF-8', '-d', tmp, *map(str, sources)], check=True)
        subprocess.run(['java', '-Xss8m', '-cp', tmp, 'ExportNodeRoads', str(args.output.resolve())], check=True)
    print(args.output)

if __name__ == '__main__':
    main()
