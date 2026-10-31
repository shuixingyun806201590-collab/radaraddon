#!/usr/bin/env python3
"""Execute real production placement/heading classes for the campaign resource preview.
The road scene is exported independently by the production RoadPlanner harness.
Coordinates are a reproducible terrain fixture, not a claim of a running save.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / 'art/campaign_nodes/preview'
NAMES = {'PAC': ('防空阵地', '分散火力阵位 / 集中保障院区'), 'DEPOT': ('装备保障基地', '维修车库与共享硬化场坪'),
         'STRIKE': ('战区指挥基地', '作战值勤与集中勤务院区'), 'RADAR': ('雷达勤务基地', '独立传感器阵位 / 集中保障院区'),
         'COASTAL': ('海防警戒基地', '分散发射阵位与沿岸保障')}
JAVA = '''import com.yourname.radaraddon.campaign.CampaignVillageLayout;
import com.yourname.radaraddon.campaign.CampaignBatteryLayout;
import com.yourname.radaraddon.campaign.road.RoadParams;
public class Demo {
 static int surface(int x,int z){return 65+Math.floorDiv(x+z,28);}
 public static void main(String[] args){
  RoadParams road=new RoadParams();System.out.println("R,"+road.halfWidth+","+road.shoulders()+","+(1+road.verge+Math.max(road.cutWiden+road.batter,road.treeReach)));
  long seed=CampaignVillageLayout.seed(12L,0,0,0);
  for(String type:new String[]{"PAC","DEPOT","STRIKE","RADAR","COASTAL"})for(int v=0;v<3;v++){
   String id=CampaignVillageLayout.buildings(type,v)[0];
   for(int attempt=0;attempt<9;attempt++){
    int[] p=CampaignVillageLayout.offset(0,v,attempt);
    System.out.println("P,"+type+","+v+","+id+","+attempt+","+p[0]+","+p[1]);
   }
   String[] roles=switch(type){
    case "PAC" -> new String[]{"RADAR","PAC2","PAC3","COMMAND","SUPPLY","CIWS"};
    case "COASTAL" -> new String[]{"RADAR","ASM","ASM","COMMAND","SUPPLY","CIWS"};
    case "DEPOT" -> new String[]{"SUPPLY","COMMAND","ENGINEER","ENGINEER","CIWS"};
    case "STRIKE" -> new String[]{};
    default -> new String[]{"RADAR","COMMAND","SUPPLY","CIWS"};
   };
   java.util.Map<String,Integer> seen=new java.util.HashMap<>();
   for(String role:roles){
    int i=seen.getOrDefault(role,0);seen.put(role,i+1);int[] p=CampaignBatteryLayout.offset(seed,role,i);
    int rootY=surface(p[0],p[1]);int preferred=CampaignBatteryLayout.preferredQuarter(seed,role,i);
    double[] rise=new double[4];boolean[] known={true,true,true,true};int[][] dirs={{0,-1},{1,0},{0,1},{-1,0}};
    for(int q=0;q<4;q++)for(int k=8;k<=48;k+=8)rise[q]=Math.max(rise[q],(surface(p[0]+dirs[q][0]*k,p[1]+dirs[q][1]*k)-rootY)/(double)k);
    boolean launcher=role.equals("PAC2")||role.equals("PAC3")||role.equals("ASM")||role.equals("CIWS");
    int q=launcher?CampaignBatteryLayout.facing(rise,known,preferred):preferred;
    System.out.println("U,"+type+","+v+","+role+","+i+","+p[0]+","+rootY+","+p[1]+","+preferred+","+q+","+seed);
   }
  }
 }
}'''


def rotate(x, z, q):
    return ((x, z), (-z, x), (-x, -z), (z, -x))[q]


def surface(x, z):
    return 65 + (x + z) // 28


def facing(dx, dz):
    return (1 if dx > 0 else 3) if abs(dx) > abs(dz) else (2 if dz > 0 else 0)


def road_cells(doc):
    scenario = next(s for s in doc['scenarios'] if s['name'] == 'gentle')
    return {(p[0], p[2]) for e in scenario['edges'] for p in e['points'] if p[3] not in (6, 7)}


def build(roads_file):
    javac = str(Path(os.environ['JAVA_HOME']) / 'bin/javac') if os.environ.get('JAVA_HOME') else shutil.which('javac')
    java = str(Path(os.environ['JAVA_HOME']) / 'bin/java') if os.environ.get('JAVA_HOME') else shutil.which('java')
    if not javac or not java:
        raise SystemExit('需要JDK17：设置JAVA_HOME或将javac/java加入PATH。')
    source = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
    with tempfile.TemporaryDirectory(prefix='campaign-preview-layout-') as folder:
        path = Path(folder)
        (path / 'Demo.java').write_text(JAVA)
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', folder,
                        str(source / 'CampaignVillageLayout.java'), str(source / 'CampaignBatteryLayout.java'), str(source / 'road/RoadParams.java'), str(path / 'Demo.java')], check=True)
        rows = subprocess.check_output([java, '-cp', folder, 'Demo'], text=True).splitlines()
    if roads_file is None or not roads_file.exists():
        raise SystemExit('先运行 export_campaign_node_roads.py 导出实际道路，再传入 --roads。')
    roads = json.loads(roads_file.read_text())
    centres = road_cells(roads) if roads else set()
    plans = {}
    road_params = {}
    for line in rows:
        a = line.split(',')
        if a[0] == 'R':
            road_params = {'halfWidth': int(a[1]), 'shoulders': int(a[2]), 'sceneryClear': int(a[3])}
            continue
        marker, kind, variant = a[:3]
        key = kind + '_' + variant
        p = plans.setdefault(key, {'type': kind, 'variant': int(variant), 'name': NAMES[kind][0], 'subtitle': NAMES[kind][1],
                                  'pieces': [], 'siteCandidates': [], 'roads': {'file': 'roads.json', 'scenario': 'gentle', 'heightBase': 64},
                                  'battery': {'worldSeed': 12, 'nodeId': 0, 'node': [0, 0], 'surface': '65+floor((x+z)/28)', 'rootY': 'first free block', 'units': []}})
        if marker == 'P':
            p['siteCandidates'].append({'id': a[3], 'attempt': int(a[4]), 'center': [int(a[5]), int(a[6])]})
        else:
            role, index = a[3], int(a[4]);x, y, z, preferred, q = map(int, a[5:10])
            extent = 7 if role in ('PAC2', 'PAC3') else 4 if role == 'RADAR' else 3
            pad = 8 if role == 'RADAR' else 6
            fort = {'PAC2': 'fort_launcher', 'PAC3': 'fort_launcher', 'ASM': 'fort_coastal', 'RADAR': 'fort_sensor', 'CIWS': 'fort_ciws'}.get(role)
            model = {'PAC2': 'patriot_launcher_pac2', 'PAC3': 'patriot_launcher_pac3_mse', 'RADAR': 'fixed_array/patriot',
                     'CIWS': 'CiwsTurretModel.java', 'ASM': 'ModelP800TwinLauncher.java', 'COMMAND': 'minecraft:lodestone',
                     'SUPPLY': 'minecraft:iron_block', 'ENGINEER': 'minecraft:smithing_table'}[role]
            p['battery']['seed'] = a[10]
            p['battery']['units'].append({'role': role, 'index': index, 'root': [x, y, z], 'quarter': q, 'preferredQuarter': preferred,
                                         'model': model, 'modelYawDegrees': 180 - 90 * q if role in ('PAC2', 'PAC3') else None,
                                         'extent': extent, 'padRadius': pad, 'fortification': fort, 'sensor': role in ('RADAR', 'CIWS')})
    # Select only actual production fallback candidates. This is fixture siting against exported roads,
    # not an invented displacement of any weapon; game terrain/player checks still run independently.
    road_radius = road_params['halfWidth'] + road_params['sceneryClear'] + 1
    for p in plans.values():
        for unit in p['battery']['units']:
            ux, _, uz = unit['root']
            radius = unit['padRadius'] + road_params['halfWidth'] + road_params['shoulders']
            if any(max(abs(x-ux), abs(z-uz)) <= radius for x, z in centres):
                raise RuntimeError('Exported road intersects production unit pad: ' + p['type'] + '/' + unit['role'])
        chosen = None
        for candidate in p['siteCandidates']:
            cx, cz = candidate['center']
            nearest = min(centres, key=lambda t: ((t[0] - cx) ** 2 + (t[1] - cz) ** 2, t)) if centres else (0, 0)
            q = facing(nearest[0] - cx, nearest[1] - cz)
            hx, hz = (19, 18) if q % 2 == 0 else (18, 19)
            if any(abs(x - cx) <= hx + road_radius and abs(z - cz) <= hz + road_radius for x, z in centres):
                continue
            if any(abs(u['root'][0] - cx) <= hx + u['extent'] + 4 and abs(u['root'][2] - cz) <= hz + u['extent'] + 4 for u in p['battery']['units']):
                continue
            chosen = candidate, q, nearest
            break
        if chosen is None:
            raise RuntimeError('No legal production compound fallback in exported fixture: ' + p['type'])
        c, q, nearest = chosen
        cx, cz = c['center'];p['pieces'] = [[c['id'], cx, cz, q]];p['siteAttempt'] = c['attempt']
        p['roadTarget'] = list(nearest)
        p['floorY'] = max(surface(cx + rotate(x, z, q)[0], cz + rotate(x, z, q)[1]) - 1 for x in range(-19, 20) for z in range(-18, 19))
        del p['siteCandidates']
    if roads:
        (ART / 'roads.json').write_text(json.dumps(roads, ensure_ascii=False, separators=(',', ':')) + '\n')
    doc = {'source': 'CampaignVillageLayout / CampaignBatteryLayout (javac executed)',
           'fixture': 'world seed12 / node0; gentle RoadPlanner terrain; exact production candidates and directional score helper',
           'roadParams': road_params,
           'coordinates': 'World X/Z; world Y baseline64. rootY is first air; fort anchorY is natural surface minus one. quarter0=-Z,1=+X,2=+Z,3=-X.',
           'plans': plans}
    (ART / 'layouts.json').write_text(json.dumps(doc, ensure_ascii=False, indent=2) + '\n')
    print('Production layouts, battery offsets and terrain-scored headings exported:', len(plans), 'plans')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--roads', type=Path, default=ART/'roads.json')
    build(parser.parse_args().roads)
