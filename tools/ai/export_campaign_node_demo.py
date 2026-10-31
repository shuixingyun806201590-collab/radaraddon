#!/usr/bin/env python3
"""Export actual Java cluster placement journals and R3 battery/road fixture for the 3D preview.
Runs CampaignVillages.tick against the existing loaded-world API boundary. This is a
reproducible production-code fixture, not a Minecraft client/server execution.
"""
import argparse
import ast
import hashlib
import json
import math
import os
from pathlib import Path
import shutil
import struct
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / 'art/campaign_nodes/preview'
PKG = 'com.yourname.radaraddon.campaign'
NAMES = {'PAC': ('防空保障建筑群', '指挥与防空勤务'), 'DEPOT': ('装备保障建筑群', '修理、补给与生活勤务'),
         'STRIKE': ('战区指挥建筑群', '指挥值勤与驻地保障'), 'RADAR': ('雷达勤务建筑群', '通信机房与值班保障'),
         'COASTAL': ('海防警戒建筑群', '沿岸警戒与后勤')}


def road_columns(roads):
    """Same RoadCenterline +/-2 tangent and RoadSection shoulder closure as R3 viewer."""
    scenario = next(s for s in roads['scenarios'] if s['name'] == 'gentle')
    cols = {}
    def put(x, z, lateral, y, kind):
        old = cols.get((x, z))
        if old is None or lateral < old[2] or lateral == old[2] and y > old[1]:
            cols[x, z] = [x, y, lateral, z, kind]
    f32 = lambda n: struct.unpack('f', struct.pack('f', n))[0]
    rnd = lambda n: math.floor(n + .5)
    for edge in scenario['edges']:
        pts = edge['points']
        for i, (x, y, z, kind) in enumerate(pts):
            if kind in (6, 7):
                continue
            a, b = pts[max(0, i - 2)], pts[min(len(pts) - 1, i + 2)]
            dx, dz = b[0] - a[0], b[2] - a[2]
            length = math.hypot(dx, dz)
            if length < 1e-9:
                dx, dz, length = 1, 0, 1
            nx, nz = -f32(dz / length), f32(dx / length)
            hard = roads['half_width'] + roads['shoulders']
            for lat in range(-hard, hard + 1):
                put(rnd(x + nx * lat), rnd(z + nz * lat), abs(lat), y - 1, kind)
    for x, y, lat, z, kind in list(cols.values()):
        if lat <= roads['half_width']:
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                put(x + dx, z + dz, lat + 1, y, kind)
    return scenario, cols


def test_stubs():
    tree = ast.parse((ROOT / 'tools/ai/test_campaign_villages.py').read_text())
    return dict(next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'STUB' for t in n.targets)))


def java_paths(classpath=None):
    jdk = Path(os.environ['JAVA_HOME']) if os.environ.get('JAVA_HOME') else Path(shutil.which('javac') or '').resolve().parents[1]
    cp = classpath or os.environ.get('VILLAGE_TEST_CLASSPATH')
    if not cp:
        cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches/modules-2/files-2.1'
        jars = []
        for group, name in [('com.google.code.gson', 'gson'), ('com.mojang', 'brigadier')]:
            candidates = sorted(p for p in (cache / group / name).glob('**/*.jar') if not p.name.endswith(('-sources.jar', '-javadoc.jar')))
            if not candidates:
                raise SystemExit('Missing dependency ' + name + '; set VILLAGE_TEST_CLASSPATH or --classpath.')
            jars.append(str(candidates[-1]))
        cp = os.pathsep.join(jars)
    return jdk, cp


HARNESS = r'''package com.yourname.radaraddon.campaign;
import java.util.*;import java.nio.file.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.block.state.*;import com.google.gson.*;
public class ClusterPreview {
 static final Gson JSON=new Gson();
 static final long BATTERY_SEED=CampaignVillageLayout.seed(12L,0,0,0);
 static int surface(int x,int z){return 65+Math.floorDiv(x+z,28);}
 static java.util.List<Object> units(String type,CampaignSavedData campaign){
  String[] roles=switch(type){case "PAC"->new String[]{"RADAR","PAC2","PAC3","COMMAND","SUPPLY","CIWS"};case "COASTAL"->new String[]{"RADAR","ASM","ASM","COMMAND","SUPPLY","CIWS"};case "DEPOT"->new String[]{"SUPPLY","COMMAND","ENGINEER","ENGINEER","CIWS"};case "STRIKE"->new String[]{};default->new String[]{"RADAR","COMMAND","SUPPLY","CIWS"};};
  Map<String,Integer>seen=new HashMap<>();List<Object>out=new ArrayList<>();
  for(String role:roles){int i=seen.getOrDefault(role,0);seen.put(role,i+1);int[] p=CampaignBatteryLayout.offset(BATTERY_SEED,role,i);int y=surface(p[0],p[1]),preferred=CampaignBatteryLayout.preferredQuarter(BATTERY_SEED,role,i);double[] rise=new double[4];boolean[]known={true,true,true,true};int[][]dirs={{0,-1},{1,0},{0,1},{-1,0}};for(int q=0;q<4;q++)for(int k=8;k<=48;k+=8)rise[q]=Math.max(rise[q],(surface(p[0]+dirs[q][0]*k,p[1]+dirs[q][1]*k)-y)/(double)k);
   boolean launcher=role.equals("PAC2")||role.equals("PAC3")||role.equals("ASM")||role.equals("CIWS");int q=launcher?CampaignBatteryLayout.facing(rise,known,preferred):preferred;
   CampaignUnit u=new CampaignUnit();u.pos=new Vec3(p[0],y,p[1]);u.extent=role.equals("PAC2")||role.equals("PAC3")?7:role.equals("RADAR")?4:3;campaign.units.put(campaign.units.size(),u);
   Map<String,Object>m=new LinkedHashMap<>();m.put("role",role);m.put("index",i);m.put("root",new int[]{p[0],y,p[1]});m.put("quarter",q);m.put("preferredQuarter",preferred);m.put("extent",u.extent);m.put("padRadius",role.equals("RADAR")?8:6);m.put("sensor",role.equals("RADAR")||role.equals("CIWS"));m.put("modelYawDegrees",role.equals("PAC2")||role.equals("PAC3")?180-90*q:null);m.put("fortification",switch(role){case "PAC2","PAC3"->"fort_launcher";case "ASM"->"fort_coastal";case "RADAR"->"fort_sensor";case "CIWS"->"fort_ciws";default->null;});out.add(m);
  }return out;
 }
 static Map<String,Object> run(String type,int variant,long worldSeed)throws Exception{
  ServerLevel l=new ServerLevel();l.seed=worldSeed;CampaignSavedData campaign=new CampaignSavedData();CampaignNode node=new CampaignNode();node.type=type;campaign.nodes.put(0,node);List<Object>unitRows=units(type,campaign);
  List<Object>pieces=new ArrayList<>(),foundations=new ArrayList<>();CampaignVillageSite site=null;
  for(int tick=0;tick<20000;tick++){
   int oldSlot=site==null?0:site.slot,oldWrites=site==null?0:site.writes.size();campaign.clock++;CampaignVillages.tick(l,campaign);if(CampaignVillageData.get(l).sites.isEmpty())continue;site=CampaignVillageData.get(l).sites.values().iterator().next();
   if(site.slot==oldSlot+1&&site.writes.size()>oldWrites){
    CampaignClusterPlan plan=CampaignVillageClusters.plan(type,site.layoutSeed);var piece=plan.pieces().get(oldSlot);CampaignVillageTemplate t=new CampaignVillageTemplate(l,piece.id());int[] r=CampaignVillageLayout.rotate(piece.x(),piece.z(),site.clusterQuarter);int cx=site.clusterX+r[0],cz=site.clusterZ+r[1],q=(site.clusterQuarter+piece.quarter())&3;
    int roof=t.blocks.stream().mapToInt(b->b[1]).max().orElse(0),max=Integer.MIN_VALUE;for(int i=oldWrites;i<site.writes.size();i++){var w=site.writes.get(i);if(!w.path()&&!w.placed().isAir())max=Math.max(max,w.pos().getY());}int floor=max-roof;
    pieces.add(new Object[]{piece.id(),cx,cz,q,floor,piece.group()});for(int i=oldWrites;i<site.writes.size();i++){var w=site.writes.get(i);if(!w.path()&&w.pos().getY()<floor)foundations.add(new Object[]{w.pos().getX(),w.pos().getY(),w.pos().getZ(),w.placed().id()});}
   }
   if(site.compacted&&site.links.isEmpty()&&site.cursor==site.writes.size())break;
  }
  if(site==null||!site.compacted||pieces.isEmpty())throw new IllegalStateException("cluster incomplete "+type+" seed "+worldSeed+" site="+(site==null?"null":"slot="+site.slot+" chosen="+site.clusterChosen+" anchor="+site.clusterX+","+site.clusterZ+" q="+site.clusterQuarter+" compacted="+site.compacted+" pieces="+pieces.size()+" pending="+site.links.size()));
  int verified=0;for(Object raw:pieces){Object[] p=(Object[])raw;CampaignVillageTemplate t=new CampaignVillageTemplate(l,(String)p[0]);for(int[] cell:t.blocks){int[] r=CampaignVillageLayout.rotate(cell[0]-t.width/2,cell[2]-t.depth/2,(int)p[3]);BlockPos at=new BlockPos((int)p[1]+r[0],(int)p[4]+cell[1],(int)p[2]+r[1]);if(!l.state(at).equals(t.palette.get(cell[3])))throw new IllegalStateException("actual template write mismatch "+p[0]+" at "+at);verified++;}}
  var grammar=CampaignVillageClusters.plan(type,site.layoutSeed);if(pieces.size()!=grammar.pieces().size())throw new IllegalStateException("some cluster modules skipped "+type+" seed "+worldSeed+" accepted="+pieces.size()+" expected="+grammar.pieces().size());
  List<Object>paths=new ArrayList<>();CampaignVillageData data=CampaignVillageData.get(l);data.paths.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e->{BlockPos p=BlockPos.of(e.getKey());if(e.getValue().equals(l.state(p)))paths.add(new Object[]{p.getX(),p.getY(),p.getZ(),e.getValue().id()});});
  Map<String,Object>out=new LinkedHashMap<>(),cluster=new LinkedHashMap<>(),battery=new LinkedHashMap<>();cluster.put("key",grammar.key());cluster.put("groups",grammar.groups());cluster.put("layoutSeed",Long.toString(site.layoutSeed));cluster.put("worldSeed",worldSeed);cluster.put("anchor",new int[]{site.clusterX,site.clusterZ});cluster.put("quarter",site.clusterQuarter);cluster.put("plannedBuildings",grammar.pieces().size());cluster.put("verifiedTemplateCells",verified);cluster.put("pendingLinks",site.links.size());cluster.put("label",worldSeed+" / "+grammar.groups()+"组");out.put("cluster",cluster);out.put("type",type);out.put("variant",variant);out.put("pieces",pieces);out.put("foundationBlocks",foundations);out.put("pathBlocks",paths);out.put("roads",Map.of("file","roads.json","scenario","gentle","heightBase",64));battery.put("worldSeed",12);battery.put("seed",Long.toString(BATTERY_SEED));battery.put("units",unitRows);battery.put("surface","65+floor((x+z)/28)");battery.put("fixture","R3 fixed persisted unit roots; unchanged between building grammar samples");out.put("battery",battery);return out;
 }
 public static void main(String[]args)throws Exception{
  for(String type:new String[]{"PAC","DEPOT","STRIKE","RADAR","COASTAL"})for(int v=0;v<3;v++){long seed=type.equals("DEPOT")?new long[]{21,13,18}[v]:12L+v;System.out.println(JSON.toJson(run(type,v,seed)));}
 }
}'''


def build(roads_file, classpath=None):
    roads = json.loads(roads_file.read_text())
    scenario, columns = road_columns(roads)
    jdk, cp = java_paths(classpath)
    stubs = test_stubs()
    # The production class operates on the exact R3 exported pavement and gentle terrain.
    stubs['net.minecraft.server.level.ServerLevel'] = stubs['net.minecraft.server.level.ServerLevel'].replace('public int ground(int x,int z){return 64+(slope==0?0:Math.floorDiv(x,slope));}', 'public int ground(int x,int z){return 64+Math.floorDiv(x+z,28);}')
    stubs['net.minecraft.server.level.ServerLevel'] = stubs['net.minecraft.server.level.ServerLevel'].replace('for(var e:world.entrySet())if(e.getKey().x()==x&&e.getKey().z()==z&&!e.getValue().isAir())y=Math.max(y,e.getKey().y());', 'y=Math.max(y,tops.getOrDefault(x+","+z,Integer.MIN_VALUE));')
    stubs['net.minecraft.server.level.ServerLevel'] = stubs['net.minecraft.server.level.ServerLevel'].replace('public int height(int x,int z)', 'public final Map<String,Integer>tops=new HashMap<>();public int height(int x,int z)').replace('world.put(p,s);writes++;', 'world.put(p,s);if(!s.isAir())tops.merge(p.x()+","+p.z(),p.y(),Math::max);writes++;')
    stubs['net.minecraft.world.level.block.state.BlockState'] = stubs['net.minecraft.world.level.block.state.BlockState'].replace('public BlockState setValue(Object k,Object v){return this;}', 'public BlockState setValue(Object k,Object v){return new BlockState(id+"[facing="+v.toString().toLowerCase(java.util.Locale.ROOT)+",half=bottom,shape=straight]");}')
    stubs[PKG + '.CampaignUnit'] = stubs[PKG + '.CampaignUnit'].replace('public boolean retired;', 'public int extent;public boolean retired;')
    # CampaignBases.extent receives kind, so give fixture kinds their production radius.
    stubs[PKG + '.CampaignKind'] = 'public class CampaignKind{public int extent=7;public boolean mobile(){return false;}}'
    stubs[PKG + '.CampaignBases'] = stubs[PKG + '.CampaignBases'].replace('return 7;', 'return k.extent;')
    stubs[PKG + '.CampaignRoadQuery'] = '''import com.yourname.radaraddon.campaign.road.*;import net.minecraft.server.level.ServerLevel;public class CampaignRoadQuery{public static final int ROAD=1;public static java.util.Set<String> columns=new java.util.HashSet<>();public static RoadGraph graph(ServerLevel l,int zone){return CampaignRoads.graph;}public static RoadParams params(){return new RoadParams();}public static boolean isPlanned(ServerLevel l,int x,int z){return columns.contains(x+","+z);}public static boolean isRoad(ServerLevel l,int x,int z){return isPlanned(l,x,z);}public static int builtClass(ServerLevel l,int x,int z){return isRoad(l,x,z)?ROAD:0;}}'''
    stubs[PKG + '.road.RoadGraph'] = 'public class RoadGraph{public java.util.List<RoadEdge>edges=new java.util.ArrayList<>();}'
    stubs[PKG + '.road.RoadLine'] = 'public class RoadLine{public int n;public int[]x,y,z;public byte[]kind;public RoadLine(int[][]p){n=p.length;x=new int[n];y=new int[n];z=new int[n];kind=new byte[n];for(int i=0;i<n;i++){x[i]=p[i][0];y[i]=p[i][1];z[i]=p[i][2];kind[i]=(byte)p[i][3];}}}'
    stubs[PKG + '.road.RoadEdge'] = 'public class RoadEdge{public RoadLine line;public RoadEdge(RoadLine l){line=l;}public boolean usable(){return true;}}'
    stubs.pop(PKG + '.road.RoadParams')
    fixture = 'static void fixture()throws Exception{JsonObject d=JsonParser.parseString(Files.readString(Path.of(System.getProperty("fixture")))).getAsJsonObject();for(var e:d.getAsJsonArray("edges")){int[][]p=JSON.fromJson(e,int[][].class);CampaignRoads.graph.edges.add(new com.yourname.radaraddon.campaign.road.RoadEdge(new com.yourname.radaraddon.campaign.road.RoadLine(p)));}for(var p:d.getAsJsonArray("columns")){int[]c=JSON.fromJson(p,int[].class);CampaignRoadQuery.columns.add(c[0]+","+c[1]);}}'
    harness = HARNESS.replace('public static void main(String[]args)throws Exception{', fixture + '\n public static void main(String[]args)throws Exception{fixture();').replace('u.extent=role', 'u.extent=role').replace('campaign.units.put(campaign.units.size(),u);', 'u.kind.extent=u.extent;campaign.units.put(campaign.units.size(),u);')
    with tempfile.TemporaryDirectory(prefix='campaign-cluster-preview-') as folder:
        tmp = Path(folder);src=tmp/'src';out=tmp/'out'
        for name, body in stubs.items():
            p=src/(name.replace('.', '/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text('package '+name.rsplit('.',1)[0]+';\n'+body)
        production=['CampaignBatteryLayout','CampaignBatterySite','CampaignVillageLayout','CampaignVillageClusters','CampaignClusterPlan','CampaignClusterPiece','CampaignVillageLink','CampaignVillageSite','CampaignVillageWrite','CampaignVillageData','CampaignVillageTemplate','CampaignVillages','road/RoadParams']
        for name in production:
            rel=Path(PKG.replace('.','/'))/(name+'.java');p=src/rel;p.parent.mkdir(parents=True,exist_ok=True);source=(ROOT/'src/main/java'/rel).read_text()
            if name=='CampaignVillages' and os.environ.get('CAMPAIGN_PREVIEW_DEBUG'):
                start=source.index('private static int path(ServerLevel l,CampaignSavedData campaign,CampaignNode n,CampaignVillageData data,Map<BlockPos,BlockState> out,Set<BlockPos> paths,BlockPos door,int q,int tx,int roadY,int tz,boolean followOwned,int halfWidth,CampaignClusterPlan')
                end=source.index('private static void place(',start)
                before=source[:start];body=source[start:end];after=source[end:]
                body='\n'.join(line.replace('return 0;', '{System.err.println("PATH reject line '+str(before.count('\n')+i+1)+' at "+x+","+z+" from "+door+" to "+tx+","+tz);return 0;}') for i,line in enumerate(body.split('\n')))
                source=before+body+after
            p.write_text(source)
        (src/Path(PKG.replace('.','/'))/'ClusterPreview.java').write_text(harness)
        fixture_path=tmp/'fixture.json';fixture_path.write_text(json.dumps({'edges':[e['points'] for e in scenario['edges']],'columns':list(columns)}))
        subprocess.run([str(jdk/'bin/javac'),'-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(out),*map(str,src.rglob('*.java'))],check=True)
        result=subprocess.run([str(jdk/'bin/java'),'-Xmx2g','-Droot='+str(ROOT),'-Dfixture='+str(fixture_path),'-cp',str(out)+os.pathsep+cp,PKG+'.ClusterPreview'],capture_output=True,text=True)
        if result.returncode:
            raise SystemExit(result.stdout+result.stderr)
        plans={}
        for line in result.stdout.splitlines():
            p=json.loads(line);p['name'],p['subtitle']=NAMES[p['type']];plans[p['type']+'_'+str(p['variant'])]=p
    input_paths=[Path('src/main/java')/Path(PKG.replace('.','/'))/(name+'.java') for name in production]
    input_paths += [Path('tools/ai/test_campaign_villages.py'),Path('tools/ai/export_campaign_node_demo.py'),roads_file.resolve().relative_to(ROOT),*sorted(p.relative_to(ROOT) for p in (ROOT/'src/main/resources/data/radaraddon/campaign_structures/clusters').glob('*.json'))]
    production_inputs={str(p):hashlib.sha256((ROOT/p).read_bytes()).hexdigest() for p in input_paths}
    doc={'productionInputs':production_inputs,'source':'CampaignVillages.tick / CampaignVillageClusters / CampaignBatteryLayout (javac executed)',
         'fixture':'Production village journals against loaded-world API boundary and unchanged R3 RoadPlanner gentle sample; fixed R3 saved battery roots; not Minecraft execution.',
         'roadParams':{'halfWidth':roads['half_width'],'shoulders':roads['shoulders'],'sceneryClear':8},
         'coordinates':'World X/Z and Y. piece=[resource,centerX,centerZ,quarter,floorY,group]. Paths are actual successful Java path journal cells.', 'plans':plans}
    (ART/'layouts.json').write_text(json.dumps(doc,ensure_ascii=False,separators=(',',':'))+'\n')
    print('Actual production cluster placement and path journals exported:',len(plans),'plans')


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--roads',type=Path,default=ART/'roads.json');parser.add_argument('--classpath');args=parser.parse_args();build(args.roads,args.classpath)
