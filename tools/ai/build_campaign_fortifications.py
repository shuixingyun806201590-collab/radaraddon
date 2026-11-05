#!/usr/bin/env python3
"""Export reviewable block templates from the exact production fortification geometry.
Runtime uses CampaignBatteryLayout.fortificationCells and the same two-block palette;
these JSONs are audit/preview copies, not a separately authored layout algorithm.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/CampaignBatteryLayout.java'
OUT = ROOT / 'src/main/resources/data/radaraddon/campaign_structures'
PALETTE = ['minecraft:coarse_dirt', 'minecraft:light_gray_concrete']
SPECS = [('fort_launcher', 7, 6, False), ('fort_coastal', 3, 6, False),
         ('fort_sensor', 4, 8, True), ('fort_ciws', 3, 6, True)]
JAVA = '''import com.yourname.radaraddon.campaign.CampaignBatteryLayout;
public class FortExport {
 public static void main(String[] args){
  int extent=Integer.parseInt(args[0]),pad=Integer.parseInt(args[1]);boolean sensor=Boolean.parseBoolean(args[2]);
  for(int[] b:CampaignBatteryLayout.fortificationCells(extent,pad,sensor))
   System.out.println(b[0]+","+b[1]+","+b[2]+","+b[3]);
 }
}'''


def java_tools():
    home = os.environ.get('JAVA_HOME')
    javac = str(Path(home) / 'bin/javac') if home else shutil.which('javac')
    java = str(Path(home) / 'bin/java') if home else shutil.which('java')
    if not javac or not java:
        raise SystemExit('需要JDK17，设置JAVA_HOME或将javac/java加入PATH。')
    return javac, java


def build():
    javac, java = java_tools()
    rows = []
    with tempfile.TemporaryDirectory(prefix='campaign-fortification-export-') as folder:
        path = Path(folder)
        (path / 'FortExport.java').write_text(JAVA)
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', folder, str(SOURCE), str(path / 'FortExport.java')], check=True)
        for id, extent, pad, sensor in SPECS:
            text = subprocess.check_output([java, '-cp', folder, 'FortExport', str(extent), str(pad), str(sensor).lower()], text=True)
            cells = [list(map(int, line.split(','))) for line in text.splitlines()]
            radius = max(max(abs(b[0]), abs(b[2])) for b in cells)
            height = max(b[1] for b in cells) + 1
            assert len({tuple(b[:3]) for b in cells}) == len(cells)
            assert all(b[2] >= 0 and max(abs(b[0]), abs(b[2])) >= extent + 4 for b in cells)
            doc = {'schema': 1, 'type': 'fortification', 'title': '传感器低侧垒' if sensor else '发射阵位低护墙',
                   'source': 'CampaignBatteryLayout.fortificationCells (javac executed)',
                   'size': [radius * 2 + 1, height, radius * 2 + 1], 'anchor': [radius, 0, radius],
                   'entrance': [radius, 0, 0], 'palette': PALETTE,
                   'blocks': [[x + radius, y, z + radius, material] for x, y, z, material in cells],
                   'extent': extent, 'padRadius': pad, 'sensor': sensor,
                   'placement': {'floor': 'natural terrain surface minus one', 'front': '-Z half-plane empty',
                                 'rearServiceGap': 3, 'maxGroundDrop': 3,
                                 'maxGroundAboveWeaponFloor': 0, 'skipProtectedOrRoadColumns': True,
                                 'noAirWrites': True}}
            (OUT / (id + '.json')).write_text(json.dumps(doc, ensure_ascii=False, separators=(',', ':')) + '\n')
            rows.append({'id': id, 'size': doc['size'], 'anchor': doc['anchor'], 'blocks': len(cells),
                         'extent': extent, 'padRadius': pad, 'sensor': sensor})
    target = ROOT / 'art/campaign_nodes/fortifications.json'
    target.write_text(json.dumps({'schema': 1, 'source': str(SOURCE.relative_to(ROOT)), 'palette': PALETTE, 'entries': rows}, ensure_ascii=False, indent=2) + '\n')
    print('Exported', len(rows), 'fortification resources from real production Java:', ', '.join(r['id'] for r in rows))


if __name__ == '__main__':
    build()
