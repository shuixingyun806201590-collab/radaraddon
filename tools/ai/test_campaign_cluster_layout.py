#!/usr/bin/env python3
"""Exercise the real R4 pure Java grammar against actual module JSON metadata.

No Minecraft doubles, copied planner, or other test imports. The route oracle is
the documented three-leg, three-wide access contract, not the terrain/path
builder: Forge placement, journal ownership, and late roads are runtime tests.
"""
from pathlib import Path
import argparse
import json
import os
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.yourname.radaraddon.campaign"
JAVA_BASE = Path("src/main/java/com/yourname/radaraddon/campaign")
SOURCES = ("CampaignVillageClusters.java", "CampaignClusterPlan.java",
           "CampaignClusterPiece.java", "CampaignVillageLayout.java")
# Real CampaignVillageLayout from feat/campaign-node-villages@863a5c08,
# compiled with LEGACY_HARNESS below, rather than a Python copy of its grammar.
LEGACY_SHA256 = "5c44d4d631f1226809662e087b85339b4613ce62cb57a884a302c975e38e3734"


LEGACY_HARNESS = r'''package com.yourname.radaraddon.campaign;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
public class LegacyLayoutCheck {
 public static void main(String[] args) throws Exception {
  StringBuilder s=new StringBuilder();
  for(String type:new String[]{"PAC","RADAR","STRIKE","COASTAL","DEPOT","UNKNOWN"})
   for(int v=-5;v<=7;v++) {
    s.append(type).append(':').append(v).append(':').append(Arrays.toString(CampaignVillageLayout.buildings(type,v))).append('\n');
    s.append(Arrays.toString(CampaignVillageLayout.legacyBuildings(type,v))).append('\n');
    for(int revision:new int[]{-1,0,1,2}) {
     s.append(revision).append(':').append(Arrays.toString(CampaignVillageLayout.buildings(type,v,revision))).append('\n');
     for(int slot=0;slot<5;slot++)for(int attempt=0;attempt<9;attempt++)
      s.append(Arrays.toString(CampaignVillageLayout.offset(slot,v,attempt,revision))).append('\n');
    }
    for(int slot=0;slot<5;slot++)for(int attempt=0;attempt<9;attempt++) {
     s.append(Arrays.toString(CampaignVillageLayout.offset(slot,v,attempt))).append('\n');
     s.append(Arrays.toString(CampaignVillageLayout.legacyOffset(slot,v,attempt))).append('\n');
    }
   }
  for(long world:new long[]{0,1,-1,Long.MIN_VALUE,Long.MAX_VALUE,0x123456789abcdefL})
   for(int id:new int[]{-1,0,1,32,Integer.MAX_VALUE})for(int x:new int[]{-100003,0,97531}) {
    long seed=CampaignVillageLayout.seed(world,id,x,-x);
    s.append(seed).append(':').append(CampaignVillageLayout.variant(seed)).append('\n');
   }
  System.out.println(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.toString().getBytes(StandardCharsets.UTF_8))));
 }
}'''


HARNESS = r'''package com.yourname.radaraddon.campaign;
import java.util.*;
public class ClusterLayoutCheck {
 record Asset(int width,int depth,int doorX,int doorZ,String role) {}
 record Cell(int x,int z) {}
 static final Map<String,Asset> ASSETS=Map.ofEntries(__ASSETS__);
 static final String[] TYPES={"PAC","RADAR","STRIKE","COASTAL","DEPOT"};
 static final Set<String> gates=new TreeSet<>(),catalog=new TreeSet<>();
 static long routeCells,rotatedRoutes;
 static String context="";
 static void check(boolean ok,String gate,String detail) {
  gates.add(gate);if(!ok)throw new AssertionError(gate+": "+context+" "+detail);
 }
 static Cell turn(int x,int z,int q) {
  // Independent mathematical oracle also catches a broken production rotate().
  return switch(q&3){case 1->new Cell(-z,x);case 2->new Cell(-x,-z);case 3->new Cell(z,-x);default->new Cell(x,z);};
 }
 static Cell actualTurn(int x,int z,int q) {
  int[] r=CampaignVillageLayout.rotate(x,z,q);
  Cell actual=new Cell(r[0],r[1]);
  check(actual.equals(turn(x,z,q)),"rotation","quarter="+q+" input="+x+","+z);
  return actual;
 }
 static boolean contains(CampaignClusterPiece p,int x,int z) {
  Asset a=ASSETS.get(p.id());
  return x>=p.x()-a.width()/2&&x<=p.x()+a.width()/2&&z>=p.z()-a.depth()/2&&z<=p.z()+a.depth()/2;
 }
 static boolean overlaps(CampaignClusterPiece a,CampaignClusterPiece b) {
  return a.minX()<=b.maxX()&&a.maxX()>=b.minX()&&a.minZ()<=b.maxZ()&&a.maxZ()>=b.minZ();
 }
 static String ids(CampaignClusterPlan p) {
  return p.pieces().stream().map(CampaignClusterPiece::id).sorted().toList().toString();
 }
 static String shape(CampaignClusterPlan plan) {
  // Strip translation, IDs, ordering and all four overall rotations. Recoloring
  // or rotating one prefab cannot manufacture independent silhouette samples.
  String best=null;
  for(int q=0;q<4;q++) {
   List<int[]> rects=new ArrayList<>();int minX=Integer.MAX_VALUE,minZ=Integer.MAX_VALUE;
   for(CampaignClusterPiece p:plan.pieces()) {
    Cell a=turn(p.minX(),p.minZ(),q),b=turn(p.maxX(),p.maxZ(),q);
    int x=Math.min(a.x(),b.x()),z=Math.min(a.z(),b.z());
    minX=Math.min(minX,x);minZ=Math.min(minZ,z);
    rects.add(new int[]{x,z,Math.abs(a.x()-b.x())+1,Math.abs(a.z()-b.z())+1});
   }
   List<String> normalized=new ArrayList<>();
   for(int[] r:rects)normalized.add((r[0]-minX)+","+(r[1]-minZ)+","+r[2]+","+r[3]);
   Collections.sort(normalized);String s=normalized.toString();if(best==null||s.compareTo(best)<0)best=s;
  }
  return best;
 }
 static void segment(CampaignClusterPlan plan,Set<Cell> blocked,Set<Cell> access,int x,int z,int tx,int tz,int q,boolean includeStart) {
  check(x==tx||z==tz,"three-wide-access","contract segment must be axis aligned");
  int dx=Integer.compare(tx,x),dz=Integer.compare(tz,z),steps=Math.abs(tx-x)+Math.abs(tz-z);
  for(int i=includeStart?0:1;i<=steps;i++)for(int w=-1;w<=1;w++) {
   int px=x+dx*i-dz*w,pz=z+dz*i+dx*w;
   Cell c=turn(px,pz,q);
   check(!blocked.contains(c),"three-wide-access","route crosses future footprint at "+c+" q="+q);
   check(!plan.reserved(px,pz),"three-wide-access","reserved route cell "+px+","+pz);
   access.add(c);routeCells++;
  }
 }
 static void access(CampaignClusterPlan plan,int q) {
  check(plan.gateX()+1<plan.minX()&&plan.gateZ()+1<plan.minZ(),"gate-exit","gateway clearance outside all buildings");
  Set<Cell> blocked=new HashSet<>(),access=new HashSet<>();
  // Reserve *every* JSON-sized module before tracing even the first entrance.
  for(CampaignClusterPiece p:plan.pieces())for(int x=p.minX();x<=p.maxX();x++)for(int z=p.minZ();z<=p.maxZ();z++)blocked.add(turn(x,z,q));
  List<Cell> entries=new ArrayList<>();
  for(CampaignClusterPiece p:plan.pieces()) {
   Asset a=ASSETS.get(p.id());Cell door=turn(a.doorX()-a.width()/2,a.doorZ()-a.depth()/2,p.quarter());
   int x=p.x()+door.x(),z=p.z()+door.z();
   check(p.entranceX()==x&&p.entranceZ()==z,"entrances",p.id()+" entrance must match rotated JSON threshold");
   Cell center=actualTurn(p.x(),p.z(),q),doorOffset=actualTurn(a.doorX()-a.width()/2,a.doorZ()-a.depth()/2,(p.quarter()+q)&3);
   Cell worldDoor=new Cell(center.x()+doorOffset.x(),center.z()+doorOffset.z());
   check(worldDoor.equals(turn(x,z,q)),"entrances","composed module/cluster rotation");
   int front=p.quarter()==0?-1:1;
   check(Integer.signum(z)==-front,"entrances","door must face central lane");
   entries.add(turn(x,z+front,q));
   segment(plan,blocked,access,x,z,x,0,q,false);
   segment(plan,blocked,access,x,0,plan.gateX(),0,q,true);
   segment(plan,blocked,access,plan.gateX(),0,plan.gateX(),plan.gateZ(),q,true);
   rotatedRoutes++;
  }
  Cell gate=actualTurn(plan.gateX(),plan.gateZ(),q);
  // The external link begins past the complete envelope; an outward three-wide
  // road stub must remain clear, for every orientation of the complete cluster.
  segment(plan,blocked,access,plan.gateX(),plan.gateZ(),plan.gateX(),plan.gateZ()-12,q,true);
  Set<Cell> reached=new HashSet<>();ArrayDeque<Cell> todo=new ArrayDeque<>();todo.add(gate);
  while(!todo.isEmpty()) {
   Cell p=todo.remove();if(!reached.add(p))continue;
   for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
    Cell next=new Cell(p.x()+d[0],p.z()+d[1]);if(access.contains(next)&&!reached.contains(next))todo.add(next);
   }
  }
  check(reached.containsAll(entries),"three-wide-access","all doors connect to gateway after rotation "+q);
 }
 static void geometry(CampaignClusterPlan plan) {
  List<CampaignClusterPiece> pieces=plan.pieces();
  check(pieces.size()>=5&&pieces.size()<=8,"building-count","5-8 separate modules");
  check(plan.groups()>=2&&plan.groups()<=3,"groups","2-3 functional groups");
  int minX=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,minZ=Integer.MAX_VALUE,maxZ=Integer.MIN_VALUE;
  List<List<CampaignClusterPiece>> groups=new ArrayList<>();for(int i=0;i<plan.groups();i++)groups.add(new ArrayList<>());
  Set<String> roles=new HashSet<>();
  for(CampaignClusterPiece p:pieces) {
   Asset a=ASSETS.get(p.id());check(a!=null,"module-metadata","unknown actual resource "+p.id());catalog.add(p.id());roles.add(a.role());
   check(p.width()==a.width()&&p.depth()==a.depth()&&p.doorX()==a.doorX(),"module-metadata",p.id()+" Java dimensions/door differ from JSON");
   check(p.quarter()==0||p.quarter()==2,"entrances","module must face common lane");
   check(p.minX()==p.x()-a.width()/2&&p.maxX()==p.x()+a.width()/2&&p.minZ()==p.z()-a.depth()/2&&p.maxZ()==p.z()+a.depth()/2,"bounds","JSON footprint "+p.id());
   check(p.group()>=0&&p.group()<plan.groups(),"groups","group ID");groups.get(p.group()).add(p);
   minX=Math.min(minX,p.minX());maxX=Math.max(maxX,p.maxX());minZ=Math.min(minZ,p.minZ());maxZ=Math.max(maxZ,p.maxZ());
   // Every future footprint cell, including interiors and later list entries,
   // is protected by the actual Plan.reserved() API before any building exists.
   boolean reserved=true;for(int x=p.minX();x<=p.maxX();x++)for(int z=p.minZ();z<=p.maxZ();z++)reserved&=plan.reserved(x,z);
   check(reserved,"future-reservations","entire future footprint "+p.id());
  }
  check(plan.minX()==minX&&plan.maxX()==maxX&&plan.minZ()==minZ&&plan.maxZ()==maxZ,"bounds","envelope must describe all actual pieces");
  check(maxX-minX+1<=65&&maxZ-minZ+1<=65,"bounds","compact envelope "+(maxX-minX+1)+"x"+(maxZ-minZ+1));
  for(int i=0;i<pieces.size();i++)for(int j=i+1;j<pieces.size();j++)check(!overlaps(pieces.get(i),pieces.get(j)),"no-overlap",pieces.get(i).id()+" / "+pieces.get(j).id());
  for(List<CampaignClusterPiece> group:groups) {
   check(group.size()>=2&&group.size()<=4,"groups","each group has 2-4 neighboring modules");group.sort(Comparator.comparingInt(CampaignClusterPiece::x));
   int q=group.get(0).quarter();
   for(int i=0;i<group.size();i++) {
    check(group.get(i).quarter()==q,"groups","group shares one access frontage");
    if(i>0) {
     CampaignClusterPiece before=group.get(i-1),after=group.get(i);int gap=after.minX()-before.maxX()-1;
     check(gap>=2&&gap<=6,"spacing","within-group gap="+gap);
     check(before.minZ()<=after.maxZ()&&after.minZ()<=before.maxZ(),"groups","neighboring buildings must share frontage, not scatter along Z");
    }
   }
  }
  boolean[][] neighbors=new boolean[groups.size()][groups.size()];
  for(int i=0;i<groups.size();i++)for(int j=i+1;j<groups.size();j++) {
   List<CampaignClusterPiece> a=groups.get(i),b=groups.get(j);int gap;boolean adjacent;
   if(a.get(0).quarter()==b.get(0).quarter()) {
    List<CampaignClusterPiece> left=a.get(0).x()<b.get(0).x()?a:b,right=left==a?b:a;
    gap=right.get(0).minX()-left.get(left.size()-1).maxX()-1;
    adjacent=a.stream().mapToInt(CampaignClusterPiece::minZ).min().orElseThrow()<=b.stream().mapToInt(CampaignClusterPiece::maxZ).max().orElseThrow()
     &&b.stream().mapToInt(CampaignClusterPiece::minZ).min().orElseThrow()<=a.stream().mapToInt(CampaignClusterPiece::maxZ).max().orElseThrow();
   } else {
    List<CampaignClusterPiece> north=a.get(0).quarter()==2?a:b,south=north==a?b:a;
    gap=south.stream().mapToInt(CampaignClusterPiece::minZ).min().orElseThrow()-north.stream().mapToInt(CampaignClusterPiece::maxZ).max().orElseThrow()-1;
    adjacent=a.get(0).minX()<=b.get(b.size()-1).maxX()&&b.get(0).minX()<=a.get(a.size()-1).maxX();
   }
   check(gap>=8&&gap<=14,"spacing","between-group lane gap="+gap);neighbors[i][j]=neighbors[j][i]=adjacent;
  }
  Set<Integer> connected=new HashSet<>();ArrayDeque<Integer> queue=new ArrayDeque<>();queue.add(0);
  while(!queue.isEmpty()){int i=queue.remove();if(!connected.add(i))continue;for(int j=0;j<neighbors.length;j++)if(neighbors[i][j]&&!connected.contains(j))queue.add(j);}
  check(connected.size()==groups.size(),"groups","group rectangles form one actual neighborhood through their 8-14-cell lanes");
  boolean exact=true;for(int x=minX-2;x<=maxX+2;x++)for(int z=minZ-2;z<=maxZ+2;z++) {
   boolean expected=false;for(CampaignClusterPiece p:pieces)expected|=contains(p,x,z);
   exact&=plan.reserved(x,z)==expected;
  }
  check(exact,"future-reservations","reservation must equal every footprint, while leaving lanes open");
  check(roles.contains("command")&&roles.contains("supply"),"type-functions","command and logistics required");
  String type=context.substring(0,context.indexOf(' '));
  if(type.equals("PAC")||type.equals("RADAR")||type.equals("COASTAL"))check(roles.contains("signals"),"type-functions",type+" signals required");
  if(type.equals("DEPOT"))check(roles.contains("workshop"),"type-functions","depot workshop required");
  if(type.equals("STRIKE"))check(roles.contains("barracks"),"type-functions","strike barracks required");
  for(int q=0;q<4;q++)access(plan,q);
 }
 public static void main(String[] args) {
  List<Long> seeds=new ArrayList<>();for(long seed=0;seed<256;seed++)seeds.add(seed);
  // Consecutive Java Random seeds have correlated early group/count choices;
  // include dispersed 64-bit inputs as well as the useful small-seed boundary.
  SplittableRandom samples=new SplittableRandom(0x4c41594f555433L);for(int i=0;i<256;i++)seeds.add(samples.nextLong());
  seeds.addAll(List.of(Long.MIN_VALUE,Long.MAX_VALUE,-1L,-2L,0x123456789abcdefL,0x7fffffffffff0000L,-0x123456789abcdefL));
  int plans=0;
  for(String type:TYPES) {
   Set<Integer> counts=new TreeSet<>(),groupCounts=new TreeSet<>();Set<String> keys=new HashSet<>(),combinations=new HashSet<>(),shapes=new HashSet<>();
   for(long seed:seeds) {
    context=type+" seed="+seed;CampaignClusterPlan p=CampaignVillageClusters.plan(type,seed);
    check(p.equals(CampaignVillageClusters.plan(type,seed)),"determinism","repeated call must reproduce all metadata, not just key");
    geometry(p);plans++;counts.add(p.pieces().size());groupCounts.add(p.groups());keys.add(p.key());combinations.add(ids(p));shapes.add(shape(p));
    CampaignVillageClusters.plan("DEPOT",~seed);
    check(p.equals(CampaignVillageClusters.plan(type,seed)),"determinism","other calls must not change this plan");
   }
   check(counts.equals(Set.of(5,6,7,8)),"seed-diversity","all four building counts required: "+counts);
   check(groupCounts.equals(Set.of(2,3)),"seed-diversity","both group counts required: "+groupCounts);
   check(combinations.size()>=24,"seed-diversity","at least 24 real ID multisets, got "+combinations.size());
   check(shapes.size()>=48,"seed-diversity","at least 48 shapes after removing translation/rotation, got "+shapes.size());
   check(keys.size()>=128,"seed-diversity","key must identify meaningful seed-selected plans");
   System.out.println(type+" plans="+seeds.size()+" counts="+counts+" groups="+groupCounts+" ID-multisets="+combinations.size()+" normalized-shapes="+shapes.size()+" keys="+keys.size());
  }
  check(catalog.equals(ASSETS.keySet()),"catalog-coverage","all 12 real modules must be exercised: "+catalog);
  System.out.println("real-layout contract checks="+gates.size()+" "+gates+"; plans="+plans+" rotated-door-routes="+rotatedRoutes+" three-wide-cells="+routeCells+" PASS");
 }
}'''


def resource_metadata():
    assets = sorted((ROOT / "src/main/resources/data/radaraddon/campaign_structures/clusters").glob("*.json"))
    assert len(assets) == 12, f"expected 12 actual cluster JSON resources, got {len(assets)}"
    entries = []
    for path in assets:
        data = json.loads(path.read_text(encoding="utf-8"))
        width, height, depth = data["size"]
        door_x, door_y, door_z = data["entrance"]
        assert width % 2 == depth % 2 == 1, f"{path.name}: center-based footprints require odd dimensions"
        assert door_y == door_z == 0 and 1 <= door_x < width - 1, f"{path.name}: external entrance convention"
        blocks = {(x, y, z): data["palette"][state] for x, y, z, state in data["blocks"]}
        assert all(0 <= x < width and 0 <= y < height and 0 <= z < depth for x, y, z in blocks), f"{path.name}: actual block exceeds size"
        assert blocks.get((door_x, 0, 0), "minecraft:air") != "minecraft:air", f"{path.name}: entrance lacks floor"
        doorways = [d for d in data["doorways"] if d[0] == door_x]
        assert doorways, f"{path.name}: entrance is not aligned with actual doorway"
        for z in range(min(d[2] for d in doorways) + 1):
            for y in (1, 2):
                state = blocks.get((door_x, y, z), "minecraft:air")
                assert state == "minecraft:air" or ("_door[" in state and "facing=north" in state), f"{path.name}: blocked or wrong-facing entry at {door_x},{y},{z}: {state}"
        entries.append(f'Map.entry({json.dumps("clusters/" + path.stem)},new Asset({width},{depth},{door_x},{door_z},{json.dumps(data["role"])}))')
    return HARNESS.replace("__ASSETS__", ",\n".join(entries))


def java_tools():
    homes = [os.environ.get("JAVA_HOME", ""), "/workspace/java-tools/jdk-17.0.21+9"]
    for home in homes:
        if home and (Path(home) / "bin/javac").is_file():
            return str(Path(home) / "bin/javac"), str(Path(home) / "bin/java")
    javac, java = shutil.which("javac"), shutil.which("java")
    assert javac and java, "JDK 17 or newer is required (set JAVA_HOME)"
    return javac, java


def compile_run(sources, harness, name, javac, java):
    with tempfile.TemporaryDirectory(prefix="campaign-cluster-layout-") as temp:
        temp = Path(temp)
        files = []
        for filename, text in sources.items():
            path = temp / filename
            path.write_text(text, encoding="utf-8")
            files.append(str(path))
        path = temp / f"{name}.java"
        path.write_text(harness, encoding="utf-8")
        files.append(str(path))
        compiled = subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(temp / "classes"), *files], capture_output=True, text=True, timeout=90)
        assert compiled.returncode == 0, "real Java source compilation failed (not a caught mutation):\n" + compiled.stdout + compiled.stderr
        return subprocess.run([java, "-Xmx512m", "-cp", str(temp / "classes"), PACKAGE + "." + name], capture_output=True, text=True, timeout=90)


def mutations():
    # Exactly seven semantic regressions; a compile error never counts as caught.
    return [
        ("constant-seed", "CampaignVillageClusters.java", "new Random(seed^((long)type.hashCode()<<32)^0x7f4a7c159e3779b9L)", "new Random(((long)type.hashCode()<<32)^0x7f4a7c159e3779b9L)", "seed-diversity"),
        ("fixed-building-count", "CampaignVillageClusters.java", "count=groups==3?6+r.nextInt(2):5+r.nextInt(4)", "count=6", "seed-diversity"),
        ("fixed-role-models", "CampaignVillageClusters.java", "return MODULES[r.nextBoolean()?a:b];", "r.nextBoolean();return MODULES[b];", "seed-diversity"),
        ("lost-building-gap", "CampaignVillageClusters.java", "2+r.nextInt(5)", "0", "spacing"),
        ("future-footprint-unreserved", "CampaignClusterPlan.java", "for(CampaignClusterPiece p:pieces)", "for(CampaignClusterPiece p:pieces.subList(0,1))", "future-reservations"),
        ("wrong-door-offset", "CampaignClusterPiece.java", "quarter==0?doorX-width/2:width/2-doorX", "doorX-width/2", "entrances"),
        ("gateway-inside-envelope", "CampaignVillageClusters.java", "minX-4,minZ-4", "minX+4,minZ+4", "gate-exit"),
    ]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", type=Path, help="optional checkout of pre-R4 production code; compile and compare its v1/v2 behavior")
    args = parser.parse_args()
    javac, java = java_tools()
    harness = resource_metadata()
    sources = {name: (ROOT / JAVA_BASE / name).read_text(encoding="utf-8") for name in SOURCES}
    legacy = compile_run({"CampaignVillageLayout.java": sources["CampaignVillageLayout.java"]}, LEGACY_HARNESS, "LegacyLayoutCheck", javac, java)
    assert legacy.returncode == 0, legacy.stdout + legacy.stderr
    digest = legacy.stdout.strip()
    if args.baseline:
        baseline_source = (args.baseline / JAVA_BASE / "CampaignVillageLayout.java").read_text(encoding="utf-8")
        baseline = compile_run({"CampaignVillageLayout.java": baseline_source}, LEGACY_HARNESS, "LegacyLayoutCheck", javac, java)
        assert baseline.returncode == 0 and baseline.stdout.strip() == digest, "v1/v2 helper differs from actual baseline Java output: " + baseline.stdout + legacy.stdout + baseline.stderr
    assert digest == LEGACY_SHA256, f"v1/v2 behavior changed from frozen pre-R4 output: {digest}"
    print(f"v1/v2 production helper compatibility PASS sha256={digest}", flush=True)
    result = compile_run(sources, harness, "ClusterLayoutCheck", javac, java)
    print(result.stdout, end="", flush=True)
    assert result.returncode == 0, result.stderr
    print("actual JSON size, entrance floor, doorway alignment/headroom checks=12/12 PASS", flush=True)
    for name, filename, old, new, expected_gate in mutations():
        mutated = dict(sources)
        assert old in mutated[filename], f"mutation no longer applies: {name}"
        mutated[filename] = mutated[filename].replace(old, new)
        result = compile_run(mutated, harness, "ClusterLayoutCheck", javac, java)
        assert result.returncode != 0 and f"AssertionError: {expected_gate}:" in result.stderr, f"mutation {name} must fail its semantic gate {expected_gate}:\n{result.stdout}{result.stderr}"
        reason = next(line.strip() for line in result.stderr.splitlines() if "AssertionError:" in line)
        print(f"mutation caught: {name}: {reason}", flush=True)
    print("semantic mutations caught=7/7; only real pure production classes compiled; no runtime/Forge claim", flush=True)


if __name__ == "__main__":
    main()
